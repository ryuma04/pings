package com.pings.app.transport

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.aware.AttachCallback
import android.net.wifi.aware.DiscoverySessionCallback
import android.net.wifi.aware.PeerHandle
import android.net.wifi.aware.PublishConfig
import android.net.wifi.aware.PublishDiscoverySession
import android.net.wifi.aware.SubscribeConfig
import android.net.wifi.aware.SubscribeDiscoverySession
import android.net.wifi.aware.WifiAwareManager
import android.net.wifi.aware.WifiAwareSession
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Capability-gated Wi-Fi Aware (NAN) transport inspired by Ping's WifiAwareSupport & WifiAwareMeshService.
 * Enables direct phone-to-phone Wi-Fi discovery & messaging without a router on supported Android 10+ devices,
 * and gracefully reports unsupported on older/budget devices or emulators.
 */
class WifiAwareTransport(
    private val context: Context
) : MeshTransport {

    override val name: String = "WIFI_AWARE"
    val isSupported: Boolean by lazy {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_AWARE)
    }

    @Volatile override var isActive: Boolean = false
        private set
    @Volatile override var statusDetail: String = if (isSupported) "Standby" else "Not supported on device"
        private set

    override var onFrameReceived: ((ByteArray, String, Int?) -> Unit)? = null
    override var onPeerSeen: ((String, String, String, Int?) -> Unit)? = null
    override var onStatusChanged: (() -> Unit)? = null

    private var session: WifiAwareSession? = null
    private var publishSession: PublishDiscoverySession? = null
    private var subscribeSession: SubscribeDiscoverySession? = null
    private val peers = ConcurrentHashMap<Int, PeerHandle>()
    private val msgIdGen = AtomicInteger(1)

    private fun hasPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    override fun start() {
        if (isActive) return
        if (!isSupported) {
            updateStatus(false, "Not supported on device")
            return
        }
        val manager = context.getSystemService(WifiAwareManager::class.java)
        if (manager == null || !manager.isAvailable) {
            updateStatus(false, "Wi-Fi Aware unavailable")
            return
        }
        if (!hasPermissions()) {
            updateStatus(false, "Grant Nearby Wi-Fi perm")
            return
        }

        try {
            manager.attach(object : AttachCallback() {
                override fun onAttached(wifiAwareSession: WifiAwareSession) {
                    session = wifiAwareSession
                    startDiscovery(wifiAwareSession)
                    updateStatus(true, "NAN active")
                }

                override fun onAttachFailed() {
                    updateStatus(false, "NAN attach failed")
                }
            }, null)
        } catch (e: Exception) {
            Log.w(TAG, "Wi-Fi Aware start failed: ${e.message}")
            updateStatus(false, "NAN error")
        }
    }

    @SuppressLint("MissingPermission")
    private fun startDiscovery(wifiAwareSession: WifiAwareSession) {
        val pubConfig = PublishConfig.Builder().setServiceName(SERVICE_NAME).build()
        wifiAwareSession.publish(pubConfig, object : DiscoverySessionCallback() {
            override fun onPublishStarted(session: PublishDiscoverySession) {
                publishSession = session
            }

            override fun onMessageReceived(peerHandle: PeerHandle, message: ByteArray) {
                peers[peerHandle.hashCode()] = peerHandle
                onFrameReceived?.invoke(message, name, null)
            }
        }, null)

        val subConfig = SubscribeConfig.Builder().setServiceName(SERVICE_NAME).build()
        wifiAwareSession.subscribe(subConfig, object : DiscoverySessionCallback() {
            override fun onSubscribeStarted(session: SubscribeDiscoverySession) {
                subscribeSession = session
            }

            override fun onServiceDiscovered(
                peerHandle: PeerHandle,
                serviceSpecificInfo: ByteArray?,
                matchFilter: MutableList<ByteArray>?
            ) {
                peers[peerHandle.hashCode()] = peerHandle
                onPeerSeen?.invoke(peerHandle.hashCode().toString().takeLast(6), "NAN-Peer", name, null)
                updateStatus(true, "${peers.size} NAN peer(s)")
            }

            override fun onMessageReceived(peerHandle: PeerHandle, message: ByteArray) {
                peers[peerHandle.hashCode()] = peerHandle
                onFrameReceived?.invoke(message, name, null)
            }
        }, null)
    }

    override fun stop() {
        try { publishSession?.close() } catch (_: Exception) { }
        try { subscribeSession?.close() } catch (_: Exception) { }
        try { session?.close() } catch (_: Exception) { }
        publishSession = null
        subscribeSession = null
        session = null
        peers.clear()
        updateStatus(false, if (isSupported) "Paused" else "Not supported on device")
    }

    override fun broadcastFrame(frame: ByteArray) {
        // Wi-Fi Aware message payloads are capped at ~255 bytes on many chipsets.
        if (!isActive || frame.size > 240) return
        val pub = publishSession
        val sub = subscribeSession
        peers.values.forEach { peer ->
            val id = msgIdGen.getAndIncrement()
            try {
                when {
                    sub != null -> sub.sendMessage(peer, id, frame)
                    pub != null -> pub.sendMessage(peer, id, frame)
                }
            } catch (_: Exception) { }
        }
    }

    private fun updateStatus(active: Boolean, detail: String) {
        isActive = active
        statusDetail = detail
        onStatusChanged?.invoke()
    }

    companion object {
        private const val TAG = "WifiAwareTransport"
        private const val SERVICE_NAME = "pings_ps25_v1"
    }
}
