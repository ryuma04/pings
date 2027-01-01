package com.pings.app.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.pings.app.core.NodeIdentity
import com.pings.app.core.RecordCodec
import com.pings.app.data.EmergencyStore
import com.pings.app.model.SyncPullResponse
import com.pings.app.model.SyncPushRequest
import com.pings.app.model.SyncPushResponse
import com.pings.app.model.SyncState
import com.pings.app.transport.MeshHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Connectivity-return gateway ("data mule") sync engine.
 * Watches NetworkCallback, schedules WorkManager sync when online,
 * pushes unsynced local/relayed records to the REST endpoint,
 * and pulls official responder advisories back into the offline mesh.
 */
class ConnectivitySyncManager(
    context: Context,
    private val identity: NodeIdentity,
    private val store: EmergencyStore,
    private val meshHub: MeshHub
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var registered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updateOnlineFlag(true)
            if (identity.autoSyncEnabled) {
                scheduleWorkSync()
                scope.launch { syncNow() }
            }
        }

        override fun onLost(network: Network) {
            val stillOnline = checkOnlineNow()
            updateOnlineFlag(stillOnline)
        }
    }

    data class SyncOutcome(val ok: Boolean, val pushed: Int, val pulled: Int, val message: String)

    fun startWatching() {
        updateOnlineFlag(checkOnlineNow())
        if (registered || connectivityManager == null) return
        try {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(req, networkCallback)
            registered = true
        } catch (_: Exception) { }
    }

    fun stopWatching() {
        if (!registered) return
        try {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) { }
        registered = false
    }

    fun scheduleWorkSync() {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(appContext)
                .enqueueUniqueWork("pings_gateway_sync", ExistingWorkPolicy.KEEP, req)
        } catch (_: Exception) { }
    }

    suspend fun syncNow(): SyncOutcome = withContext(Dispatchers.IO) {
        val baseUrl = identity.syncEndpoint.trimEnd('/')
        if (baseUrl.isBlank()) {
            val msg = "Set sync server URL first"
            meshHub.updateCloudStatus(checkOnlineNow(), identity.lastSyncAt.takeIf { it > 0L }, msg)
            return@withContext SyncOutcome(false, 0, 0, msg)
        }

        var pushed = 0
        var pulled = 0
        try {
            // 1. PUSH unsynced records
            val pending = store.getUnsyncedRecords()
            if (pending.isNotEmpty()) {
                val payload = SyncPushRequest(
                    gatewayNodeId = identity.nodeId,
                    gatewayLabel = identity.label,
                    sentAt = System.currentTimeMillis(),
                    records = pending
                )
                val body = RecordCodec.gson.toJson(payload)
                val responseText = httpPostJson("$baseUrl/api/sync/push", body)
                val resp = RecordCodec.gson.fromJson(responseText, SyncPushResponse::class.java)
                val accepted = resp?.acceptedIds.orEmpty()
                store.markSynced(accepted)
                pushed = accepted.size
            }

            // 2. PULL official advisories & responder status updates
            val pullText = httpGet("$baseUrl/api/sync/pull?since=${identity.lastPullSince}")
            val pullResp = RecordCodec.gson.fromJson(pullText, SyncPullResponse::class.java)
            val incoming = pullResp?.records.orEmpty()
            incoming.forEach { remote ->
                val result = store.ingestRecord(
                    remote.copy(syncState = SyncState.SYNCED),
                    direction = "SYNC",
                    transport = "CLOUD"
                )
                if (result.changed) {
                    pulled++
                    // Re-broadcast responder advisories/updates into the offline mesh!
                    if (result.record.ttl > 0) {
                        meshHub.broadcastRecord(result.record)
                    }
                }
            }
            if ((pullResp?.serverTime ?: 0L) > 0L) {
                identity.lastPullSince = pullResp.serverTime
            }

            val now = System.currentTimeMillis()
            identity.lastSyncAt = now
            val msg = "Synced: +$pushed up, +$pulled down"
            meshHub.updateCloudStatus(checkOnlineNow(), now, msg)
            SyncOutcome(true, pushed, pulled, msg)
        } catch (e: Exception) {
            val msg = "Sync offline/unreachable (${e.javaClass.simpleName})"
            meshHub.updateCloudStatus(checkOnlineNow(), identity.lastSyncAt.takeIf { it > 0L }, msg)
            SyncOutcome(false, pushed, pulled, msg)
        }
    }

    fun checkOnlineNow(): Boolean {
        val cm = connectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun updateOnlineFlag(online: Boolean) {
        val lastAt = identity.lastSyncAt.takeIf { it > 0L }
        val msg = if (online) "Online — gateway ready" else "Offline — queueing locally"
        meshHub.updateCloudStatus(online, lastAt, msg)
    }

    private fun httpPostJson(urlStr: String, jsonBody: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 4000
            readTimeout = 5000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(jsonBody) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        return text
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4000
            readTimeout = 5000
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        return text
    }
}
