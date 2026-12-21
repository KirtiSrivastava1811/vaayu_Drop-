package com.example.vasupod.network

import android.content.Context
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.nio.ByteBuffer

class WebRtcPeerLink(
    context: Context,
    private val initiator: Boolean,
    private val iceServers: List<PeerConnection.IceServer>,
    private val onSignal: (JSONObject) -> Unit,
    private val onData: (ByteArray, Boolean) -> Unit,
    private val onReady: () -> Unit,
    private val onClosed: (String?) -> Unit
) {
    private val factory: PeerConnectionFactory
    private val peer: PeerConnection
    @Volatile private var channel: DataChannel? = null
    @Volatile private var closed = false
    @Volatile private var connectionState = PeerConnection.PeerConnectionState.NEW
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var opened = false
    private val pendingCandidates = mutableListOf<IceCandidate>()
    private var settingRemote = false
    private var remoteSet = false

    val bufferedAmount: Long get() = channel?.bufferedAmount() ?: 0
    val localSdp: String get() = peer.localDescription.description
    val remoteSdp: String get() = peer.remoteDescription.description

    init {
        synchronized(FACTORY_LOCK) {
            if (!initialized) {
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                        .createInitializationOptions()
                )
                initialized = true
            }
            factory = FACTORY ?: PeerConnectionFactory.builder().createPeerConnectionFactory().also { FACTORY = it }
        }

        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        peer = requireNotNull(factory.createPeerConnection(config, Observer()))
        if (initiator) {
            channel = peer.createDataChannel("vayu", DataChannel.Init().apply { ordered = true })
            channel?.registerObserver(ChannelObserver())
            createOffer()
        }
    }

    fun acceptSignal(signal: JSONObject) {
        when {
            signal.has("sdp") -> {
                val type = signal.optString("type")
                val sdp = signal.optString("sdp")
                if (type != (if (initiator) "answer" else "offer")) return
                synchronized(pendingCandidates) {
                    if (settingRemote) return
                    settingRemote = true
                }
                peer.setRemoteDescription(SdpObserverAdapter(onSet = {
                    synchronized(pendingCandidates) {
                        remoteSet = true
                        pendingCandidates.forEach { peer.addIceCandidate(it) }
                        pendingCandidates.clear()
                    }
                    if (!initiator) createAnswer()
                }, onFailure = onClosed), SessionDescription(
                    if (initiator) SessionDescription.Type.ANSWER else SessionDescription.Type.OFFER, sdp
                ))
            }
            signal.has("candidate") -> {
                val c = signal.optJSONObject("candidate") ?: signal
                val candidate = IceCandidate(
                    c.optString("sdpMid").ifEmpty { null },
                    c.optInt("sdpMLineIndex", 0),
                    c.optString("candidate")
                )
                synchronized(pendingCandidates) {
                    if (remoteSet) peer.addIceCandidate(candidate)
                    else if (pendingCandidates.size < 100) pendingCandidates.add(candidate)
                }
            }
        }
    }

    fun send(bytes: ByteArray): Boolean {
        val ch = channel ?: return false
        if (closed || ch.state() != DataChannel.State.OPEN) return false
        return ch.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), true))
    }

    fun sendText(text: String): Boolean {
        val ch = channel ?: return false
        if (closed || ch.state() != DataChannel.State.OPEN) return false
        return ch.send(DataChannel.Buffer(ByteBuffer.wrap(text.toByteArray(Charsets.UTF_8)), false))
    }

    fun connectionRoute(onRoute: (String) -> Unit) {
        if (closed) return
        peer.getStats { report ->
            val stats = report.statsMap
            val selected = stats.values.firstNotNullOfOrNull { stat ->
                if (stat.type == "transport") stat.members["selectedCandidatePairId"] as? String else null
            }?.let(stats::get) ?: stats.values.firstOrNull { stat ->
                stat.type == "candidate-pair" && stat.members["nominated"] == true &&
                    stat.members["state"] == "succeeded"
            }
            if (selected != null) {
                val ends = listOf("localCandidateId", "remoteCandidateId").mapNotNull { key ->
                    (selected.members[key] as? String)?.let(stats::get)?.members?.get("candidateType")
                }
                if (ends.size == 2 && !closed) {
                    onRoute(if ("relay" in ends) "Relayed through TURN" else "Direct connection")
                }
            }
        }
    }

    fun close() {
        closed = true
        channel?.unregisterObserver()
        channel?.close()
        peer.close()
    }

    private fun createOffer() {
        peer.createOffer(SdpObserverAdapter(
            onCreate = { description ->
                peer.setLocalDescription(SdpObserverAdapter(
                    onSet = { onSignal(JSONObject().put("type", "offer").put("sdp", description.description)) },
                    onFailure = onClosed
                ), description)
            },
            onFailure = onClosed
        ), MediaConstraints())
    }

    private fun createAnswer() {
        peer.createAnswer(SdpObserverAdapter(
            onCreate = { description ->
                peer.setLocalDescription(SdpObserverAdapter(
                    onSet = { onSignal(JSONObject().put("type", "answer").put("sdp", description.description)) },
                    onFailure = onClosed
                ), description)
            },
            onFailure = onClosed
        ), MediaConstraints())
    }

    private inner class Observer : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) {
            onSignal(JSONObject().put("candidate", JSONObject()
                .put("sdpMid", candidate.sdpMid)
                .put("sdpMLineIndex", candidate.sdpMLineIndex)
                .put("candidate", candidate.sdp)))
        }
        override fun onDataChannel(dataChannel: DataChannel) {
            if (channel == null) {
                channel = dataChannel
                val observer = ChannelObserver()
                dataChannel.registerObserver(observer)
                observer.onStateChange()
            } else dataChannel.close()
        }
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
            if (state == PeerConnection.IceConnectionState.FAILED) onClosed("ICE connection failed")
        }
        override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) = Unit
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
        override fun onAddStream(stream: org.webrtc.MediaStream) = Unit
        override fun onRemoveStream(stream: org.webrtc.MediaStream) = Unit
        override fun onRenegotiationNeeded() = Unit
        override fun onAddTrack(receiver: org.webrtc.RtpReceiver, mediaStreams: Array<out org.webrtc.MediaStream>) = Unit
        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
            connectionState = newState
            if (closed) return
            when (newState) {
                PeerConnection.PeerConnectionState.FAILED -> onClosed("Peer connection failed")
                PeerConnection.PeerConnectionState.CLOSED -> onClosed("Peer connection closed")
                PeerConnection.PeerConnectionState.DISCONNECTED -> handler.postDelayed({
                    if (!closed && connectionState == newState) onClosed("Connection lost")
                }, 6_000)
                else -> Unit
            }
        }
    }

    private inner class ChannelObserver : DataChannel.Observer {
        override fun onBufferedAmountChange(previousAmount: Long) = Unit
        override fun onStateChange() {
            val state = channel?.state()
            if (!closed && state == DataChannel.State.OPEN && !opened) {
                opened = true
                onReady()
            }
            if (!closed && state == DataChannel.State.CLOSED) onClosed("Data channel closed")
        }
        override fun onMessage(buffer: DataChannel.Buffer) {
            val bytes = ByteArray(buffer.data.remaining())
            buffer.data.get(bytes)
            onData(bytes, buffer.binary)
        }
    }

    private class SdpObserverAdapter(
        private val onCreate: ((SessionDescription) -> Unit)? = null,
        private val onSet: (() -> Unit)? = null,
        private val onFailure: (String) -> Unit = {}
    ) : SdpObserver {
        override fun onCreateSuccess(description: SessionDescription) = onCreate?.invoke(description) ?: Unit
        override fun onSetSuccess() = onSet?.invoke() ?: Unit
        override fun onCreateFailure(error: String) = onFailure(error)
        override fun onSetFailure(error: String) = onFailure(error)
    }

    companion object {
        private val FACTORY_LOCK = Any()
        private var initialized = false
        private var FACTORY: PeerConnectionFactory? = null
    }
}
