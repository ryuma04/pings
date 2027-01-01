package com.pings.app.core

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import java.util.UUID

/**
 * Persistent node identity and lightweight device telemetry helpers (zero Play Services).
 */
class NodeIdentity(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("pings_node", Context.MODE_PRIVATE)

    val nodeId: String by lazy {
        prefs.getString(KEY_NODE_ID, null) ?: generateNodeId().also {
            prefs.edit().putString(KEY_NODE_ID, it).apply()
        }
    }

    var label: String
        get() = prefs.getString(KEY_LABEL, null) ?: "Node-${nodeId.take(4)}"
        set(value) {
            val cleaned = value.trim().take(24).ifEmpty { "Node-${nodeId.take(4)}" }
            prefs.edit().putString(KEY_LABEL, cleaned).apply()
        }

    var syncEndpoint: String
        get() = prefs.getString(KEY_SYNC_ENDPOINT, DEFAULT_SYNC_ENDPOINT) ?: DEFAULT_SYNC_ENDPOINT
        set(value) {
            prefs.edit().putString(KEY_SYNC_ENDPOINT, value.trim().ifEmpty { DEFAULT_SYNC_ENDPOINT }).apply()
        }

    var autoSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SYNC, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_SYNC, value).apply()
        }

    var lastSyncAt: Long
        get() = prefs.getLong(KEY_LAST_SYNC_AT, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_SYNC_AT, value).apply()
        }

    var lastPullSince: Long
        get() = prefs.getLong(KEY_LAST_PULL_SINCE, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_PULL_SINCE, value).apply()
        }

    fun getBatteryPct(): Int {
        return try {
            val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) (level * 100) / scale else -1
        } catch (_: Exception) {
            -1
        }
    }

    @SuppressLint("MissingPermission")
    fun getLastKnownLocation(): Location? {
        val hasFine = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null

        return try {
            val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = lm.getProviders(true)
            providers.mapNotNull { p ->
                try {
                    lm.getLastKnownLocation(p)
                } catch (_: Exception) {
                    null
                }
            }.maxByOrNull { it.time }
        } catch (_: Exception) {
            null
        }
    }

    private fun generateNodeId(): String {
        return UUID.randomUUID().toString().replace("-", "").take(8).uppercase()
    }

    companion object {
        private const val KEY_NODE_ID = "node_id"
        private const val KEY_LABEL = "node_label"
        private const val KEY_SYNC_ENDPOINT = "sync_endpoint"
        private const val KEY_AUTO_SYNC = "auto_sync"
        private const val KEY_LAST_SYNC_AT = "last_sync_at"
        private const val KEY_LAST_PULL_SINCE = "last_pull_since"

        // 10.0.2.2 reaches the host laptop from the Android emulator; replace with LAN IP on physical phones.
        const val DEFAULT_SYNC_ENDPOINT = "http://10.0.2.2:8080"
    }
}
