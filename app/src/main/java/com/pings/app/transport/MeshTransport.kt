package com.pings.app.transport

/**
 * Transport-agnostic link seam (inspired by iTantra's Transport.kt and Ping's MeshTransport.kt).
 * Every transport sends/receives raw compact frames encoded by RecordCodec.
 */
interface MeshTransport {
    val name: String
    val isActive: Boolean
    val statusDetail: String

    fun start()
    fun stop()
    fun broadcastFrame(frame: ByteArray)

    var onFrameReceived: ((frame: ByteArray, transportName: String, rssi: Int?) -> Unit)?
    var onPeerSeen: ((nodeId: String, label: String, transportName: String, rssi: Int?) -> Unit)?
    var onStatusChanged: (() -> Unit)?
}
