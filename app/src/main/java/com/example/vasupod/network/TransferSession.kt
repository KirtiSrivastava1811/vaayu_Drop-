package com.example.vasupod.network

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.PeerConnection

internal data class NearbyPeer(val id: String, val name: String)
internal data class PairingRequest(val id: String, val peer: NearbyPeer)
internal data class TransferNote(val text: String, val sent: Boolean)
internal data class SavedTransfer(val name: String, val uri: Uri)

internal data class SessionUi(
    val signaling: SignalingState = SignalingState.DISCONNECTED,
    val displayName: String = "",
    val status: String = "Choose how to pair",
    val code: String = "",
    val ttl: Long = 0,
    val qr: String = "",
    val nearby: Boolean = false,
    val peers: List<NearbyPeer> = emptyList(),
    val request: PairingRequest? = null,
    val comparison: String? = null,
    val offer: String? = null,
    val paired: Boolean = false,
    val previewText: String? = null,
    val shop: PrintShop? = null,
    val shopToken: Int? = null,
    val additionalDevices: List<NearbyPeer> = emptyList(),
    val receiverTransfers: Map<String, ReceiverTransfer> = emptyMap(),
    val progress: FileProgress? = null,
    val device: NearbyPeer? = null,
    val remembered: List<NearbyPeer> = emptyList(),
    val route: String? = null,
    val saved: List<SavedTransfer> = emptyList(),
    val notes: List<TransferNote> = emptyList()
)

internal data class PrintShop(val slug: String, val name: String, val recovery: String, val link: String)

internal data class ReceiverTransfer(val status: String, val progress: FileProgress?)

internal class TransferSession(context: Context, private val onUi: (SessionUi) -> Unit) {
    private val app = context.applicationContext
    private val worker = HandlerThread("VasuPod transfer").apply { start() }
    private val work = Handler(worker.looper)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var closed = false
    private val devicePreferences = app.getSharedPreferences("remembered_devices", Context.MODE_PRIVATE)
    private var ui = SessionUi(remembered = rememberedDevices())
    private val shopPreferences = app.getSharedPreferences("print_shop", Context.MODE_PRIVATE)
    private var counter = false
    private var shopCustomer: String? = null
    private lateinit var socket: SignalingSocket
    private var direction: Boolean? = null
    private var sources: List<Uri> = emptyList()
    private var expected: NearbyPeer? = null
    private var offeredSecret: String? = null
    private var requestSecret: String? = null
    private var expectedSecret: String? = null
    private var expectingIncoming = false
    private var verified: NearbyPeer? = null
    private var sessionId: String? = null
    private var link: WebRtcPeerLink? = null
    private var verification: PeerVerification? = null
    private var ready = false
    private var retries = 0
    private var generation = 0
    private data class ConnectedSender(val peer: NearbyPeer, val link: WebRtcPeerLink, val transfer: FileTransfer)

    private val additional = mutableMapOf<String, ConnectedSender>()
    private val early = ArrayDeque<JSONObject>()
    private var transfer = newTransfer()

    init {
        post {
            socket = SignalingSocket(app, callback = object : SignalingSocket.Callback {
                override fun onStateChanged(state: SignalingState) = post {
                    update { copy(signaling = state, peers = if (state == SignalingState.CONNECTED) peers else emptyList()) }
                }

                override fun onTextMessage(message: String) = Unit

                override fun onAuthenticated() = post {
                    publishVisibility()
                }
            })
            update { copy(displayName = socket.displayName) }
            val slug = shopPreferences.getString("slug", null)
            if (slug != null) {
                val name = shopPreferences.getString("name", slug) ?: slug
                val recovery = shopPreferences.getString("recovery", "").orEmpty()
                update { copy(shop = PrintShop(slug, name, recovery, shopLink(slug))) }
            } else update { copy() }
            socket.connect()
            socket.listen("shop-moved") { event -> post {
                if (event.optString("slug") == ui.shop?.slug) {
                    shopPreferences.edit().clear().apply()
                    reset()
                    update { copy(shop = null, status = "Counter moved to another device") }
                }
            } }
            socket.listen("request") { event -> post { onRequest(event) } }
            socket.listen("session") { event -> post { onSession(event) } }
            socket.listen("signal") { event -> post { onSignal(event) } }
            socket.listen("declined") { event -> post {
                if (!expectingIncoming && expected?.id == event.optString("id")) {
                    expected = null
                    update { copy(status = "Pairing request declined") }
                }
            } }
            socket.listenNearby { peers -> post {
                update { copy(peers = if (nearby) (0 until peers.length()).mapNotNull {
                    peers.optJSONObject(it)?.let(::readPeer)
                } else emptyList()) }
            } }
        }
    }

    fun rename(value: String) = post {
        socket.rename(value)
        update { copy(displayName = socket.displayName) }
    }

    fun enter(sending: Boolean?, printCounter: Boolean = false) = post {
        if (direction != sending || counter != printCounter) {
            reset()
            direction = sending
            counter = printCounter
            sources = emptyList()
            update { copy(status = "Choose how to pair", nearby = false, peers = emptyList(), code = "", ttl = 0) }
            publishVisibility()
            if (sending == true && ui.signaling == SignalingState.CONNECTED) issueCode()
        }
    }

    fun finishPrintJob() = post {
        if (counter) reset()
    }

    fun claimShop(name: String, slug: String, recovery: String) = post {
        if (!counter) return@post
        if (name.isBlank() || !slug.matches(Regex("[a-z0-9-]{3,40}"))) {
            update { copy(status = "Enter a shop name and a lowercase page name") }
            return@post
        }
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val random = java.security.SecureRandom()
        val code = recovery.trim().uppercase().ifEmpty {
            val raw = (1..10).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
            raw.take(4) + "-" + raw.substring(4, 8) + "-" + raw.takeLast(2)
        }
        val payload = JSONObject().put("slug", slug).put("name", name.trim())
        if (recovery.isBlank()) {
            val hash = java.security.MessageDigest.getInstance("SHA-256")
                .digest("vayudrop-shop-v1|$code".toByteArray()).joinToString("") { "%02x".format(it) }
            payload.put("recHash", hash)
        } else payload.put("recovery", code)
        if (!socket.emit("shop:claim", payload) { response -> post {
            val claimed = response?.optString("slug").orEmpty()
            if (claimed != slug) {
                val error = response?.optString("error").orEmpty()
                update { copy(status = "Could not register counter" + if (error.isBlank()) "" else " ($error)") }
            } else {
                val title = response?.optString("name", name) ?: name
                shopPreferences.edit().putString("slug", slug).putString("name", title)
                    .putString("recovery", code).apply()
                update { copy(shop = PrintShop(slug, title, code, shopLink(slug)), status = "Counter ready") }
            }
        } }) update { copy(status = "Signaling is offline") }
    }

    private fun shopLink(slug: String) =
        "https://www.vaayudrop.online/d/$slug#k=" + socket.identity.deviceId

    fun selectFiles(files: List<Uri>) = post {
        if (direction != true || files == sources) return@post
        val added = if (files.take(sources.size) == sources) files.drop(sources.size) else files
        sources = files
        transfer.queue(added)
        additional.values.forEach { it.transfer.queue(added) }
        if (!ready && ui.code.isEmpty() && ui.request == null && expected == null) issueCode()
    }

    fun addReceiver() = post {
        val id = sessionId ?: return@post
        val connection = link ?: return@post
        val peer = verified ?: return@post
        if (direction != true || !ready || additional.size >= 3) return@post
        additional[id] = ConnectedSender(peer, connection, transfer)
        sessionId = null
        link = null
        verification = null
        ready = false
        verified = null
        transfer = newTransfer()
        update {
            copy(paired = false, device = null, route = null, progress = null,
                additionalDevices = additional.values.map { it.peer },
                receiverTransfers = receiverTransfers + (peer.id to ReceiverTransfer(status, progress)),
                status = "Pair another receiver")
        }
        issueCode()
    }

    fun regenerate() = post { if (direction == true && sessionId == null && ui.request == null && expected == null) issueCode() }

    fun nearby(enabled: Boolean) = post {
        if (direction == null) return@post
        update { copy(nearby = enabled, peers = emptyList()) }
        publishVisibility()
    }

    fun callNearby(peer: NearbyPeer) = post {
        if (direction != null) call(peer, "nearby")
    }

    fun scan(value: String) {
        if (value.matches(Regex("[0-9]{6}"))) {
            join(value)
            return
        }
        val uri = Uri.parse(value)
        val match = Regex("p=([0-9]{6})\\.([A-Za-z0-9_-]{43})\\.([A-Za-z0-9_-]{22})")
            .matchEntire(uri.fragment.orEmpty())
        if (uri.scheme == "https" && match != null) {
            val (code, host, secret) = match.destructured
            join(code, host, secret)
        } else post { update { copy(status = "QR code is not a VayuDrop pairing code") } }
    }

    fun join(code: String, qrHost: String? = null, secret: String? = null) = post {
        if (direction != false || !code.matches(Regex("[0-9]{6}")) || sessionId != null) return@post
        update { copy(status = "Looking up pairing code") }
        val attempt = ++generation
        if (!socket.emit("code:join", JSONObject().put("code", code)) { result -> post resultHandler@{
            if (attempt != generation) return@resultHandler
            val host = result?.optJSONObject("host")?.let(::readPeer)
            if (host == null) {
                val message = if (result?.optString("error") == "rate-limited")
                    "Too many attempts. Try again later." else "Code is invalid or expired"
                update { copy(status = message) }
            } else if (qrHost != null && host.id != qrHost) {
                update { copy(status = "The QR code refers to a different device") }
            } else {
                expected = host
                expectedSecret = secret
                expectingIncoming = false
                update { copy(status = "Waiting for " + host.name) }
            }
        } }) update { copy(status = "Signaling is offline") }
    }

    fun respond(accept: Boolean) = post {
        val request = ui.request ?: return@post
        update { copy(request = null) }
        answer(request, accept, requestSecret)
        requestSecret = null
    }

    fun confirm(accept: Boolean) = post {
        if (ui.comparison == null) return@post
        update { copy(comparison = null, status = "Waiting for the other device to confirm") }
        if (accept) verification?.confirm() else {
            drop()
            update { copy(status = "Verification cancelled") }
        }
    }

    fun destination(uri: Uri?) = post { transfer.chooseDestination(uri) }
    fun declineFile() = post { transfer.decline() }
    fun previewText() = post { transfer.previewText() }
    fun cancelCurrentFile() = post { transfer.cancelCurrent() }

    fun cancelReceiverFile(peerId: String) = post {
        additional.values.firstOrNull { it.peer.id == peerId }?.transfer?.cancelCurrent()
    }

    fun rememberDevice() = post {
        val peer = verified?.takeIf { ready } ?: return@post
        devicePreferences.edit().putString(peer.id, peer.name).apply()
        update { copy(remembered = rememberedDevices()) }
    }

    fun forgetDevice(id: String) = post {
        devicePreferences.edit().remove(id).apply()
        update { copy(remembered = rememberedDevices()) }
    }

    fun connectRemembered(id: String) = post {
        val device = ui.remembered.firstOrNull { it.id == id } ?: return@post
        if (direction != null && !ready && ui.request == null) call(device, "known")
    }

    private fun rememberedDevices(): List<NearbyPeer> = devicePreferences.all.mapNotNull { (id, name) ->
        (name as? String)?.let { NearbyPeer(id, it) }
    }.sortedBy { it.name.lowercase() }

    fun sendNote(value: String) = post {
        val note = value.trim()
        if (note.isEmpty() || note.length > 4000) return@post
        val message = JSONObject().put("t", "text").put("text", note).toString()
        val recipients = additional.values.map { it.link } + listOfNotNull(link.takeIf { ready })
        if (recipients.map { it.sendText(message) }.any { it }) {
            appendNote(note, sent = true)
        } else {
            update { copy(status = "Could not send the note") }
        }
    }

    private fun appendNote(note: String, sent: Boolean) {
        update { copy(notes = (notes + TransferNote(note, sent)).takeLast(20)) }
    }

    fun close() {
        closed = true
        work.removeCallbacksAndMessages(null)
        work.post {
            drop()
            closeAdditional()
            transfer.close()
            if (::socket.isInitialized) socket.disconnect()
            worker.quitSafely()
        }
    }

    private fun onRequest(event: JSONObject) {
        val peer = event.optJSONObject("from")?.let(::readPeer) ?: return
        val id = event.optString("id").takeIf { it.isNotEmpty() } ?: return
        val via = event.optString("via")
        val request = PairingRequest(id, peer)
        if ((via == "shop") != counter || (counter && ui.shop == null) ||
            direction == null || sessionId != null || ui.request != null ||
            additional.values.any { it.peer.id == peer.id }) {
            answer(request, false)
        } else if (via == "known" && peer.id == verified?.id) {
            val duplicateDial = expected?.id == peer.id && !expectingIncoming
            answer(request, !duplicateDial || socket.identity.deviceId > peer.id)
        } else {
            if (via == "shop") {
                shopCustomer = peer.id
                update { copy(shopToken = event.optInt("token").takeIf { it > 0 }) }
            }
            requestSecret = if (via == "code") offeredSecret else null
            if (via == "code") {
                offeredSecret = null
                update { copy(code = "", ttl = 0, qr = "") }
            }
            update { copy(request = request) }
        }
    }

    private fun answer(request: PairingRequest, accept: Boolean, secret: String? = null) {
        if (accept) {
            expected = request.peer
            expectedSecret = secret
            expectingIncoming = true
        }
        if (!socket.emit("respond", JSONObject().put("id", request.id).put("accept", accept)) { result -> post {
            if (accept && sessionId == null && result?.has("error") == true && expected?.id == request.peer.id) {
                expected = null
                expectingIncoming = false
                update { copy(status = "Pairing request expired or device is offline") }
            }
        } } && accept) {
            expected = null
            expectingIncoming = false
            update { copy(status = "Signaling is offline") }
        }
    }

    private fun call(peer: NearbyPeer, via: String) {
        if (sessionId != null || expectingIncoming || additional.values.any { it.peer.id == peer.id }) return
        expected = peer
        expectedSecret = null
        update { copy(status = "Waiting for " + peer.name) }
        if (!socket.emit("call", JSONObject().put("to", peer.id).put("via", via)) { result -> post {
            if (sessionId == null && !expectingIncoming && expected?.id == peer.id && result?.has("error") == true) {
                expected = null
                update { copy(status = peer.name + " is unavailable") }
                if (via == "known") retry()
            }
        } }) {
            expected = null
            update { copy(status = "Signaling is offline") }
            if (via == "known") retry()
        }
    }

    private fun onSession(event: JSONObject) {
        val peer = event.optJSONObject("peer")?.let(::readPeer) ?: return
        if (direction == null || peer.id != expected?.id || sessionId != null) return
        val id = event.optString("id").takeIf { it.isNotEmpty() } ?: return
        val initiator = event.optBoolean("initiator")
        if (initiator == expectingIncoming) return
        if (verified != null && verified?.id != peer.id) {
            transfer.close()
            transfer = newTransfer()
            verified = null
            retries = 0
            update { copy(offer = null) }
        }
        sessionId = id
        expected = null
        expectingIncoming = false
        val secret = expectedSecret
        expectedSecret = null
        update { copy(status = "Connecting to " + peer.name, request = null) }
        socket.emit("ice", JSONObject().put("session", id)) { result -> post {
            if (sessionId == id) openLink(id, peer, initiator, secret, iceServers(result?.optJSONArray("iceServers")))
        } }
        work.postDelayed({
            if (sessionId == id && !ready) disconnected("Pairing timed out")
        }, 60_000)
    }

    private fun openLink(
        id: String, peer: NearbyPeer, initiator: Boolean, secret: String?, ice: List<PeerConnection.IceServer>
    ) {
        val connection = WebRtcPeerLink(app, initiator, ice,
            onSignal = { payload -> post {
                if (sessionId == id) socket.emit("signal", JSONObject().put("session", id).put("data", payload))
            } },
            onData = { bytes, binary -> post {
                if (sessionId != id) {
                    val sender = additional[id] ?: return@post
                    if (binary || bytes.size > 65_536) return@post
                    val message = JSONObject(bytes.toString(Charsets.UTF_8))
                    when (message.optString("t")) {
                        "bye" -> removeAdditional(id)
                        "text" -> {
                            val note = message.opt("text") as? String
                            if (!note.isNullOrBlank() && note.length <= 4000) appendNote(note, sent = false)
                        }
                        else -> sender.transfer.control(message, sending = true)
                    }
                    return@post
                }
                if (binary) {
                    check(ready)
                    transfer.chunk(bytes)
                } else {
                    require(bytes.size <= if (ready) 65_536 else 4_000)
                    val message = JSONObject(bytes.toString(Charsets.UTF_8))
                    if (!ready) verification?.receive(message)
                    else if (message.optString("t") == "bye") {
                        drop()
                        transfer.close()
                        transfer = newTransfer()
                        verified = null
                        update { copy(status = "Other device disconnected", offer = null) }
                    }
                    else if (message.optString("t") == "text") {
                        val note = message.opt("text") as? String
                        if (!note.isNullOrBlank() && note.length <= 4000) appendNote(note, sent = false)
                    } else transfer.control(message, direction == true)
                }
            } },
            onReady = { post {
                if (sessionId == id) verification?.start()
            } },
            onClosed = { error -> post {
                if (sessionId == id) disconnected(error ?: "Connection lost")
                else removeAdditional(id)
            } }
        )
        link = connection
        verification = PeerVerification(socket.identity, id, peer.id, initiator, secret, connection,
            onCompare = { code ->
                if (verified?.id == peer.id || (counter && shopCustomer == peer.id)) verification?.confirm()
                else update { copy(comparison = code, status = "Compare the verification code on both devices") }
            },
            onVerified = {
                ready = true
                verified = peer
                retries = 0
                update { copy(status = "Connected to " + peer.name, comparison = null, paired = true, device = peer) }
                connection.connectionRoute { route -> post {
                    if (sessionId == id && ready) update { copy(route = route) }
                } }
                transfer.attach(connection, peer.id, direction == true, initiator)
            }
        )
        while (early.isNotEmpty()) connection.acceptSignal(early.removeFirst())
    }

    private fun onSignal(event: JSONObject) {
        if (event.optString("session") != sessionId) return
        val data = event.optJSONObject("data") ?: return
        val connection = link
        if (connection != null) connection.acceptSignal(data)
        else if (early.size < 100) early.addLast(data)
    }

    private fun disconnected(message: String) {
        drop()
        update { copy(status = message) }
        retry()
    }

    private fun retry() {
        val peer = verified ?: return
        if (retries >= 8) {
            update { copy(status = "Could not reconnect to " + peer.name) }
            return
        }
        val attempt = ++retries
        val currentGeneration = generation
        work.postDelayed({
            if (sessionId != null || currentGeneration != generation || verified?.id != peer.id) return@postDelayed
            call(peer, "known")
            if (expected?.id == peer.id) work.postDelayed({
                if (sessionId == null && currentGeneration == generation &&
                    expected?.id == peer.id && retries == attempt) retry()
            }, 12_000)
        }, minOf(attempt * 2_000L, 10_000L))
    }

    private fun issueCode() {
        if (ui.signaling != SignalingState.CONNECTED) return
        val attempt = ++generation
        socket.createPairingCode { code, ttl -> post {
            if (direction == true && attempt == generation) {
                val secret = android.util.Base64.encodeToString(
                    ByteArray(16).also { java.security.SecureRandom().nextBytes(it) },
                    android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
                )
                offeredSecret = secret
                val qr = "https://www.vaayudrop.online/#p=$code." + socket.identity.deviceId + ".$secret"
                update { copy(code = code, ttl = ttl, qr = qr, status = "Waiting for the receiver") }
            }
        } }
    }

    private fun publishVisibility() {
        socket.emit("visible", JSONObject().put("on", ui.nearby)) { result -> post {
            if (ui.nearby && result?.has("error") == true) {
                update { copy(nearby = false, status = "Nearby discovery unavailable") }
            }
        } }
    }

    private fun drop() {
        sessionId = null
        ready = false
        verification = null
        expected = null
        expectedSecret = null
        requestSecret = null
        expectingIncoming = false
        early.clear()
        transfer.detach()
        link?.close()
        link = null
        update { copy(comparison = null, request = null, paired = false, device = null, route = null) }
    }

    private fun removeAdditional(id: String) {
        val sender = additional.remove(id) ?: return
        sender.transfer.close()
        sender.link.close()
        update {
            copy(additionalDevices = additional.values.map { it.peer },
                receiverTransfers = receiverTransfers - sender.peer.id)
        }
    }

    private fun closeAdditional() {
        additional.keys.toList().forEach { id ->
            additional[id]?.link?.sendText(JSONObject().put("t", "bye").toString())
            removeAdditional(id)
        }
    }

    private fun reset() {
        generation++
        closeAdditional()
        if (ready) link?.sendText(JSONObject().put("t", "bye").toString())
        drop()
        transfer.close()
        transfer = newTransfer()
        verified = null
        offeredSecret = null
        shopCustomer = null
        update { copy(shopToken = null) }
        retries = 0
        update { copy(offer = null, previewText = null, code = "", ttl = 0, qr = "", notes = emptyList(), progress = null) }
    }

    private fun newTransfer(): FileTransfer {
        lateinit var owner: FileTransfer
        owner = FileTransfer(app,
        onStatus = { message -> post {
            if (transfer === owner) update { copy(status = message) }
            else updateReceiver(owner) { copy(status = message) }
        } },
        onOffer = { name -> post { if (transfer === owner) update { copy(offer = name) } } },
        onProgress = { progress -> post {
            if (transfer === owner) update { copy(progress = progress) }
            else updateReceiver(owner) { copy(progress = progress) }
        } },
        onPreview = { text -> post {
            if (transfer === owner) update { copy(previewText = text) }
        } },
        onSaved = { name, uri -> post {
            update { copy(saved = (saved.filterNot { it.uri == uri } + SavedTransfer(name, uri)).takeLast(20)) }
        } }
        )
        return owner
    }

    private fun updateReceiver(owner: FileTransfer, change: ReceiverTransfer.() -> ReceiverTransfer) {
        val id = additional.values.firstOrNull { it.transfer === owner }?.peer?.id ?: return
        val state = ui.receiverTransfers[id] ?: return
        update { copy(receiverTransfers = receiverTransfers + (id to state.change())) }
    }

    private fun readPeer(data: JSONObject): NearbyPeer? =
        data.optString("id").takeIf { it.isNotEmpty() }?.let {
            NearbyPeer(it, data.optString("name").take(40).ifBlank { "Other device" })
        }

    private fun iceServers(array: JSONArray?): List<PeerConnection.IceServer> {
        if (array == null) return listOf(
            PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
        )
        return (0 until array.length()).mapNotNull { index ->
            val entry = array.optJSONObject(index) ?: return@mapNotNull null
            val values = entry.optJSONArray("urls")
            val urls = if (values == null) listOf(entry.optString("urls"))
                else (0 until values.length()).map { values.optString(it) }
            val allowed = urls.filter { it.startsWith("stun:") || it.startsWith("turn:") || it.startsWith("turns:") }
            if (allowed.isEmpty()) null else PeerConnection.IceServer.builder(allowed)
                .setUsername(entry.optString("username"))
                .setPassword(entry.optString("credential"))
                .createIceServer()
        }
    }

    private fun update(change: SessionUi.() -> SessionUi) {
        ui = ui.change()
        val snapshot = ui
        main.post { if (!closed) onUi(snapshot) }
    }

    private fun post(block: () -> Unit) {
        if (closed) return
        work.post task@{
            if (closed) return@task
            try {
                block()
            } catch (e: Exception) {
                disconnected(e.message ?: "Transfer failed")
            }
        }
    }
}
