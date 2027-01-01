package com.pings.app.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Real Android BLE multi-hop transport (adapted from Ping's BLE mesh architecture):
 * - Advertises Pings Service UUID (tiny legacy payload so it fits every Android radio).
 * - Scans for nearby Pings peers and connects via GATT to exchange chunked RecordCodec frames.
 * - Exposes a GATT Server so nearby peers can push frames to us without central-only limits.
 * - Gracefully reports unavailable on emulators or phones without BLE/permissions.
 */
class BleMeshTransport(
    private val context: Context
) : MeshTransport {

    override val name: String = "BLE"
    @Volatile override var isActive: Boolean = false
        private set
    @Volatile override var statusDetail: String = "Standby"
        private set

    override var onFrameReceived: ((ByteArray, String, Int?) -> Unit)? = null
    override var onPeerSeen: ((String, String, String, Int?) -> Unit)? = null
    override var onStatusChanged: (() -> Unit)? = null

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private var gattServer: BluetoothGattServer? = null
    private var serverChar: BluetoothGattCharacteristic? = null
    private val connectedCentrals = ConcurrentHashMap.newKeySet<BluetoothDevice>()
    private val clientConnections = ConcurrentHashMap<String, BluetoothGatt>()
    private val clientChars = ConcurrentHashMap<String, BluetoothGattCharacteristic>()
    private val clientMtus = ConcurrentHashMap<String, Int>()
    private val lastConnectAttempt = ConcurrentHashMap<String, Long>()
    private val chunkBuffers = ConcurrentHashMap<String, ChunkAssembly>()
    private val txSeq = AtomicInteger(1)

    private var advertiseCallback: AdvertiseCallback? = null
    private var scanCallback: ScanCallback? = null

    private data class ChunkAssembly(
        val totalChunks: Int,
        val chunks: Array<ByteArray?> = arrayOfNulls(totalChunks),
        var received: Int = 0,
        val createdAt: Long = System.currentTimeMillis()
    )

    private fun hasBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    override fun start() {
        if (isActive) return
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
            Log.w(TAG, "BLE skipped: no FEATURE_BLUETOOTH_LE")
            updateStatus(false, "No BLE hardware")
            return
        }
        val bt = adapter
        if (bt == null || !bt.isEnabled) {
            Log.w(TAG, "BLE skipped: adapter=$bt enabled=${bt?.isEnabled}")
            updateStatus(false, "Bluetooth off")
            return
        }
        if (!hasBlePermissions()) {
            Log.w(TAG, "BLE skipped: missing runtime permissions")
            updateStatus(false, "Grant BLE perms")
            return
        }

        try {
            runCatching { startGattServer() }.onFailure { Log.w(TAG, "GATT server error: ${it.message}") }
            runCatching { startAdvertising(bt) }.onFailure { Log.w(TAG, "BLE advertise error: ${it.message}") }
            runCatching { startScanning(bt) }.onFailure { Log.w(TAG, "BLE scan error: ${it.message}") }
            Log.i(TAG, "BLE mesh started successfully")
            updateStatus(true, "Scanning + Advertising")
        } catch (e: Exception) {
            Log.w(TAG, "BLE start failed: ${e.message}", e)
            updateStatus(false, "BLE error: ${e.message?.take(24)}")
        }
    }

    @SuppressLint("MissingPermission")
    override fun stop() {
        val bt = adapter
        try {
            advertiseCallback?.let { bt?.bluetoothLeAdvertiser?.stopAdvertising(it) }
        } catch (_: Exception) { }
        try {
            scanCallback?.let { bt?.bluetoothLeScanner?.stopScan(it) }
        } catch (_: Exception) { }
        clientConnections.values.forEach { gatt ->
            try { gatt.close() } catch (_: Exception) { }
        }
        clientConnections.clear()
        clientChars.clear()
        clientMtus.clear()
        connectedCentrals.clear()
        try { gattServer?.close() } catch (_: Exception) { }
        gattServer = null
        serverChar = null
        advertiseCallback = null
        scanCallback = null
        updateStatus(false, "Paused")
    }

    @SuppressLint("MissingPermission")
    override fun broadcastFrame(frame: ByteArray) {
        if (!isActive || !hasBlePermissions()) return
        val msgId = txSeq.getAndIncrement() and 0xFF

        // Push to connected GATT clients (we act as peripheral/server)
        val sChar = serverChar
        val server = gattServer
        if (server != null && sChar != null && connectedCentrals.isNotEmpty()) {
            val chunks = chunkFrame(frame, msgId, maxPayload = 16)
            connectedCentrals.forEach { device ->
                chunks.forEach { chunk ->
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            server.notifyCharacteristicChanged(device, sChar, false, chunk)
                        } else {
                            @Suppress("DEPRECATION")
                            sChar.value = chunk
                            @Suppress("DEPRECATION")
                            server.notifyCharacteristicChanged(device, sChar, false)
                        }
                    } catch (_: Exception) { }
                }
            }
        }

        // Write to connected peripheral peers (we act as central/client)
        clientConnections.forEach { (addr, gatt) ->
            val char = clientChars[addr] ?: return@forEach
            val mtu = (clientMtus[addr] ?: 23)
            val maxPayload = (mtu - 7).coerceIn(16, 200)
            val chunks = chunkFrame(frame, msgId, maxPayload)
            chunks.forEach { chunk ->
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeCharacteristic(char, chunk, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
                    } else {
                        @Suppress("DEPRECATION")
                        char.value = chunk
                        @Suppress("DEPRECATION")
                        char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                        @Suppress("DEPRECATION")
                        gatt.writeCharacteristic(char)
                    }
                    Thread.sleep(15)
                } catch (_: Exception) { }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGattServer() {
        val manager = bluetoothManager ?: return
        val server = manager.openGattServer(context, object : BluetoothGattServerCallback() {
            override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    connectedCentrals.add(device)
                    updateStatus(true, "${connectedCentrals.size + clientConnections.size} BLE peer(s)")
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    connectedCentrals.remove(device)
                    updateStatus(true, activeSummary())
                }
            }

            override fun onCharacteristicWriteRequest(
                device: BluetoothDevice,
                requestId: Int,
                characteristic: BluetoothGattCharacteristic,
                preparedWrite: Boolean,
                responseNeeded: Boolean,
                offset: Int,
                value: ByteArray?
            ) {
                if (responseNeeded) {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
                }
                if (characteristic.uuid == CHAR_UUID && value != null) {
                    handleIncomingChunk(device.address, value, null)
                }
            }
        }) ?: return

        val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val char = BluetoothGattCharacteristic(
            CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or
                BluetoothGattCharacteristic.PROPERTY_NOTIFY or
                BluetoothGattCharacteristic.PROPERTY_READ,
            BluetoothGattCharacteristic.PERMISSION_WRITE or BluetoothGattCharacteristic.PERMISSION_READ
        )
        service.addCharacteristic(char)
        server.addService(service)
        gattServer = server
        serverChar = char
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertising(bt: BluetoothAdapter) {
        val advertiser = bt.bluetoothLeAdvertiser ?: return
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setConnectable(true)
            .setTimeout(0)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()
        val cb = object : AdvertiseCallback() {
            override fun onStartFailure(errorCode: Int) {
                Log.w(TAG, "BLE advertise failed: $errorCode")
            }
        }
        advertiseCallback = cb
        advertiser.startAdvertising(settings, data, cb)
    }

    @SuppressLint("MissingPermission")
    private fun startScanning(bt: BluetoothAdapter) {
        val scanner = bt.bluetoothLeScanner ?: return
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE_UUID)).build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device ?: return
                val addr = device.address ?: return
                if (clientConnections.containsKey(addr)) return
                val now = System.currentTimeMillis()
                val last = lastConnectAttempt[addr] ?: 0L
                if (now - last < 10_000L) return
                lastConnectAttempt[addr] = now
                connectToPeer(device, result.rssi)
            }
        }
        scanCallback = cb
        scanner.startScan(listOf(filter), settings, cb)
    }

    @SuppressLint("MissingPermission")
    private fun connectToPeer(device: BluetoothDevice, rssi: Int) {
        val addr = device.address
        device.connectGatt(context, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    clientConnections[addr] = gatt
                    gatt.requestMtu(247)
                    updateStatus(true, activeSummary())
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    clientConnections.remove(addr)
                    clientChars.remove(addr)
                    clientMtus.remove(addr)
                    gatt.close()
                    updateStatus(true, activeSummary())
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    clientMtus[addr] = mtu
                }
                gatt.discoverServices()
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) return
                val char = gatt.getService(SERVICE_UUID)?.getCharacteristic(CHAR_UUID) ?: return
                clientChars[addr] = char
                gatt.setCharacteristicNotification(char, true)
                onPeerSeen?.invoke(addr.takeLast(8).replace(":", ""), "BLE-${addr.takeLast(5)}", name, rssi)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray
            ) {
                if (characteristic.uuid == CHAR_UUID) {
                    handleIncomingChunk(addr, value, rssi)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                if (characteristic.uuid == CHAR_UUID) {
                    @Suppress("DEPRECATION")
                    val v = characteristic.value ?: return
                    handleIncomingChunk(addr, v, rssi)
                }
            }
        }, BluetoothDevice.TRANSPORT_LE)
    }

    private fun chunkFrame(frame: ByteArray, msgId: Int, maxPayload: Int): List<ByteArray> {
        val total = ((frame.size + maxPayload - 1) / maxPayload).coerceIn(1, 255)
        val out = ArrayList<ByteArray>(total)
        for (i in 0 until total) {
            val start = i * maxPayload
            val end = (start + maxPayload).coerceAtMost(frame.size)
            val sliceLen = end - start
            val packet = ByteArray(3 + sliceLen)
            packet[0] = msgId.toByte()
            packet[1] = i.toByte()
            packet[2] = total.toByte()
            System.arraycopy(frame, start, packet, 3, sliceLen)
            out.add(packet)
        }
        return out
    }

    private fun handleIncomingChunk(peerKey: String, data: ByteArray, rssi: Int?) {
        if (data.size < 4) return
        val msgId = data[0].toInt() and 0xFF
        val idx = data[1].toInt() and 0xFF
        val total = data[2].toInt() and 0xFF
        if (total <= 0 || idx >= total) return

        val key = "$peerKey:$msgId"
        val now = System.currentTimeMillis()
        chunkBuffers.entries.removeIf { now - it.value.createdAt > 15_000L }

        val assembly = chunkBuffers.getOrPut(key) { ChunkAssembly(total) }
        if (assembly.totalChunks != total) {
            chunkBuffers.remove(key)
            return
        }
        if (assembly.chunks[idx] == null) {
            assembly.chunks[idx] = data.copyOfRange(3, data.size)
            assembly.received++
        }
        if (assembly.received == total) {
            chunkBuffers.remove(key)
            val fullSize = assembly.chunks.sumOf { it?.size ?: 0 }
            val merged = ByteArray(fullSize)
            var offset = 0
            assembly.chunks.forEach { part ->
                if (part != null) {
                    System.arraycopy(part, 0, merged, offset, part.size)
                    offset += part.size
                }
            }
            onFrameReceived?.invoke(merged, name, rssi)
        }
    }

    private fun activeSummary(): String {
        val count = connectedCentrals.size + clientConnections.size
        return if (count > 0) "$count BLE peer(s)" else "Scanning + Advertising"
    }

    private fun updateStatus(active: Boolean, detail: String) {
        isActive = active
        statusDetail = detail
        onStatusChanged?.invoke()
    }

    companion object {
        private const val TAG = "BleMeshTransport"
        val SERVICE_UUID: UUID = UUID.fromString("70696e67-7325-4000-8000-000000000025")
        val CHAR_UUID: UUID = UUID.fromString("70696e67-7325-4000-8000-000000000026")
    }
}
