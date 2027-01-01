package com.pings.app.transport

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap

/**
 * Zero-Play-Services local Wi-Fi / Hotspot UDP transport (adapted from iTantra's UdpTransport.kt).
 * Works great across phones on the same hotspot/router or when Wi-Fi Aware hardware is unavailable.
 */
class UdpMeshTransport(
    private val listenPort: Int = DEFAULT_PORT
) : MeshTransport {

    override val name: String = "UDP"
    @Volatile override var isActive: Boolean = false
        private set
    @Volatile override var statusDetail: String = "Standby"
        private set

    override var onFrameReceived: ((ByteArray, String, Int?) -> Unit)? = null
    override var onPeerSeen: ((String, String, String, Int?) -> Unit)? = null
    override var onStatusChanged: (() -> Unit)? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: DatagramSocket? = null
    private var listenJob: Job? = null
    private val learnedPeers = ConcurrentHashMap<String, InetSocketAddress>()
    private val localIps = ConcurrentHashMap.newKeySet<String>()

    override fun start() {
        if (isActive || listenJob?.isActive == true) return
        listenJob = scope.launch {
            refreshLocalIps()
            try {
                val sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(listenPort))
                }
                socket = sock
                this@UdpMeshTransport.isActive = true
                statusDetail = "Port $listenPort"
                Log.i(TAG, "UDP listening on port $listenPort")
                onStatusChanged?.invoke()

                val buf = ByteArray(4096)
                while (this@UdpMeshTransport.isActive && !sock.isClosed) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        sock.receive(packet)
                        val senderIp = packet.address?.hostAddress ?: continue
                        if (localIps.contains(senderIp)) continue
                        learnedPeers[senderIp] = InetSocketAddress(packet.address, packet.port)
                        val payload = packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
                        onFrameReceived?.invoke(payload, name, null)
                    } catch (_: Exception) {
                        if (!this@UdpMeshTransport.isActive) break
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "UDP start failed: ${e.message}", e)
                this@UdpMeshTransport.isActive = false
                statusDetail = "UDP err: ${e.javaClass.simpleName}"
                onStatusChanged?.invoke()
            }
        }
    }

    override fun stop() {
        isActive = false
        listenJob?.cancel()
        listenJob = null
        try { socket?.close() } catch (_: Exception) { }
        socket = null
        statusDetail = "Paused"
        onStatusChanged?.invoke()
    }

    override fun broadcastFrame(frame: ByteArray) {
        val sock = socket ?: return
        if (!isActive || sock.isClosed || frame.size > 4000) return
        scope.launch {
            val targets = LinkedHashSet<InetSocketAddress>()
            targets.add(InetSocketAddress(InetAddress.getByName("255.255.255.255"), listenPort))
            computeSubnetBroadcasts().forEach { targets.add(InetSocketAddress(it, listenPort)) }
            learnedPeers.values.forEach { targets.add(it) }

            targets.forEach { target ->
                try {
                    val pkt = DatagramPacket(frame, frame.size, target)
                    sock.send(pkt)
                } catch (_: Exception) { }
            }
        }
    }

    private fun refreshLocalIps() {
        localIps.clear()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return
            for (iface in ifaces) {
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        addr.hostAddress?.let { localIps.add(it) }
                    }
                }
            }
        } catch (_: Exception) { }
    }

    private fun computeSubnetBroadcasts(): List<InetAddress> {
        val out = mutableListOf<InetAddress>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return out
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (ia in iface.interfaceAddresses) {
                    val bcast = ia.broadcast ?: continue
                    if (bcast is Inet4Address) out.add(bcast)
                }
            }
        } catch (_: Exception) { }
        return out
    }

    companion object {
        private const val TAG = "UdpMeshTransport"
        const val DEFAULT_PORT = 47821
    }
}
