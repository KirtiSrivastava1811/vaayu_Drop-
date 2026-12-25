package com.example.vasupod.network

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.DataInputStream
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

internal data class FileProgress(
    val name: String,
    val bytes: Long,
    val total: Long,
    val bytesPerSecond: Long,
    val canCancel: Boolean = true
)

internal class FileTransfer(
    context: Context,
    private val onStatus: (String) -> Unit,
    private val onOffer: (String?) -> Unit,
    private val onProgress: (FileProgress?) -> Unit,
    private val onSaved: (String, Uri) -> Unit,
    private val onPreview: (String?) -> Unit
) {
    private val resolver = context.contentResolver
    private val storage = context.noBackupFilesDir
    private val pendingOffers = context.getSharedPreferences("pending_offers", Context.MODE_PRIVATE)
    private var remoteId: String? = null
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    @Volatile private var link: WebRtcPeerLink? = null
    private var pump: Job? = null
    @Volatile private var outgoing: Outgoing? = null
    private var incoming: Incoming? = null
    private var nextNumber = 1
    private val pending = ArrayDeque<Uri>()
    private var measuredAt = 0L
    private var measuredFrom = 0L
    private val cancelledIncoming = mutableSetOf<String>()

    private data class Outgoing(val uri: Uri, val name: String, val size: Long, val id: String, val key: String) {
        @Volatile var acknowledged = 0
        @Volatile var completed = false
    }

    private data class Incoming(val id: String, val name: String, val size: Long) {
        val hashes = mutableListOf<String>()
        var checkpoint: ReceiveCheckpoint? = null
        val staged: File? get() = checkpoint?.data
        var destination: Uri? = null
        var previewRequested = false
        var verifiedForPreview = false
        var number: Int? = null
        var block: ByteArray? = null
        var offset = 0
        var expectedHash = ""
        @Volatile var completed = false
        @Volatile var saving = false
    }

    fun attach(peer: WebRtcPeerLink, peerId: String, sending: Boolean, initiator: Boolean) {
        remoteId = peerId
        link = peer
        if (initiator) send(JSONObject().put("t", "role").put("sends", sending))
        if (sending) offerNext()
    }

    fun queue(files: List<Uri>) {
        pending.addAll(files)
        if (outgoing == null) offerNext()
    }

    private fun offerNext() {
        if (link == null) return
        while (outgoing == null && pending.isNotEmpty()) {
            try {
                outgoing = describe(pending.removeFirst())
            } catch (e: Exception) {
                onStatus(e.message ?: "Could not open the selected file")
            }
        }
        val item = outgoing ?: return
        send(JSONObject().put("t", "offer").put("id", item.id)
            .put("name", item.name).put("size", item.size).put("lm", 0))
        beginProgress(item.name, item.acknowledged, item.size)
        onStatus("Waiting for the receiver to accept " + item.name)
    }

    private fun advance() {
        pump?.cancel()
        pump = null
        outgoing?.let { pendingOffers.edit().remove(it.key).apply() }
        outgoing = null
        onProgress(null)
        offerNext()
    }


    private fun describe(uri: Uri): Outgoing {
        val metadata = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null, null, null)?.use {
            if (it.moveToFirst()) (it.getString(0) ?: "File") to
                (if (it.isNull(1)) -1L else it.getLong(1)) else null
        }
        val size = metadata?.second?.takeIf { it >= 0 } ?: resolver.openAssetFileDescriptor(uri, "r")
            ?.use { it.length } ?: -1
        require(size in 0..MAX_SIZE) { "The file provider must supply a supported file size" }
        val name = metadata?.first ?: "File"
        val key = hash("$remoteId|$uri|$name|$size".toByteArray())
        val identifier = pendingOffers.getString(key, null) ?: java.util.UUID.randomUUID().toString().also {
            check(pendingOffers.edit().putString(key, it).commit()) { "Could not save the resume identifier" }
        }
        return Outgoing(uri, name, size, identifier, key)
    }

    fun detach() {
        link = null
        pump?.cancel()
        pump = null
        incoming?.apply { number = null; block = null; offset = 0 }
    }

    fun close() {
        detach()
        scope.cancel()
    }

    fun chooseDestination(uri: Uri?) {
        val item = incoming ?: return
        if (uri == null || item.completed || item.saving) return
        item.destination = uri
        if (item.verifiedForPreview) {
            onOffer(null)
            onPreview(null)
            save(item)
            return
        }
        val checkpoint = requireNotNull(item.checkpoint)
        checkpoint.write(item.size, item.hashes)
        if (!checkpoint.data.exists()) check(checkpoint.data.createNewFile())
        beginProgress(item.name, item.hashes.size, item.size)
        accept(item)
        onOffer(null)
    }

    fun previewText() {
        val item = incoming ?: return
        if (!item.name.endsWith(".txt", ignoreCase = true) || item.size > 256 * 1024) {
            onPreview("Preview is available for text files up to 256 KB.")
            return
        }
        if (item.destination != null || item.previewRequested) return
        val checkpoint = requireNotNull(item.checkpoint)
        checkpoint.write(item.size, item.hashes)
        if (!checkpoint.data.exists()) check(checkpoint.data.createNewFile())
        item.previewRequested = true
        onOffer(null)
        beginProgress(item.name, item.hashes.size, item.size)
        accept(item)
    }

    fun decline() = stopIncoming("declined")

    fun cancelCurrent() {
        outgoing?.let { item ->
            pump?.cancel()
            send(JSONObject().put("t", "stop").put("id", item.id).put("why", "cancelled"))
            onStatus("Cancelled " + item.name)
            advance()
            return
        }
        stopIncoming("cancelled")
    }

    private fun stopIncoming(reason: String) {
        val item = incoming ?: return
        if (item.completed || item.saving) return
        if (cancelledIncoming.size >= 128) cancelledIncoming.remove(cancelledIncoming.first())
        cancelledIncoming.add(item.id)
        send(JSONObject().put("t", "stop").put("id", item.id).put("why", reason))
        item.checkpoint?.remove()
        incoming = null
        onOffer(null)
        onPreview(null)
        onProgress(null)
        onStatus(if (reason == "declined") "Declined " + item.name else "Cancelled " + item.name)
    }

    fun control(message: JSONObject, sending: Boolean) {
        val id = message.optString("id")
        when (message.optString("t")) {
            "offer" -> if (!sending) offer(message)
            "accept" -> outgoing?.takeIf { it.id == id && pump?.isActive != true && !it.completed }?.let {
                val peer = link ?: return
                val from = message.getInt("from")
                val prefix = message.getString("prefix")
                val number = nextNumber++
                it.acknowledged = from.coerceIn(0, TransferFrame.blockCount(it.size))
                beginProgress(it.name, it.acknowledged, it.size)
                pump = scope.launch { transmit(peer, it, number, from, prefix) }
            }
            "ack" -> outgoing?.takeIf { it.id == id }?.let {
                val n = message.getInt("n")
                if (n in it.acknowledged..TransferFrame.blockCount(it.size)) {
                    it.acknowledged = n
                    reportProgress(it.name, n, it.size)
                }
            }
            "complete" -> outgoing?.takeIf { it.id == id }?.let {
                it.completed = true
                onStatus("Sent " + it.name)
                advance()
            }
            "stop" -> {
                if (outgoing?.id == id) {
                    onStatus("Transfer stopped by the other device")
                    advance()
                }
                incoming?.takeIf { it.id == id && !it.completed && !it.saving }?.let {
                    it.checkpoint?.remove()
                    onPreview(null)
                    incoming = null
                    onOffer(null)
                    onProgress(null)
                    onStatus("Transfer stopped by the other device")
                }
            }
            "start" -> incoming?.takeIf { it.id == id && (it.destination != null || it.previewRequested) && !it.completed }?.let {
                val from = message.getInt("from")
                require(from in 0..it.hashes.size)
                if (it.hashes.size > from) {
                    while (it.hashes.size > from) it.hashes.removeAt(it.hashes.lastIndex)
                    requireNotNull(it.checkpoint).write(it.size, it.hashes)
                }
                it.number = message.getInt("num")
                it.block = null
                it.offset = 0
                beginProgress(it.name, from, it.size)
                onStatus("Receiving " + it.name)
            }
            "block" -> incoming?.takeIf { it.number == message.optInt("num", -1) }?.let {
                require(it.block == null && message.getInt("i") == it.hashes.size)
                it.block = ByteArray(TransferFrame.blockSize(it.size, it.hashes.size))
                it.expectedHash = message.getString("hash")
                it.offset = 0
            }
            "end" -> incoming?.takeIf { it.number == message.optInt("num", -1) }?.let {
                require(it.hashes.size == TransferFrame.blockCount(it.size) &&
                    root(it.hashes) == message.getString("root")) { "File integrity check failed" }
                if (it.previewRequested && it.destination == null) {
                    it.verifiedForPreview = true
                    it.number = null
                    onProgress(null)
                    onPreview(requireNotNull(it.staged).readText().take(4000))
                    onOffer(it.name)
                } else save(it)
            }
        }
    }

    private fun offer(message: JSONObject) {
        val id = message.getString("id")
        val size = message.getLong("size")
        require(id.length in 1..128 && size in 0..MAX_SIZE)
        if (id in cancelledIncoming) {
            send(JSONObject().put("t", "stop").put("id", id).put("why", "cancelled"))
            return
        }
        val previous = incoming
        if (previous?.id == id && previous.size == size) {
            if (previous.completed) send(JSONObject().put("t", "complete").put("id", id))
            else if (previous.saving) return
            else if (previous.verifiedForPreview) onOffer(previous.name)
            else if (previous.destination != null || previous.previewRequested) accept(previous)
            else onOffer(previous.name)
            return
        }
        if (previous != null && !previous.completed) {
            send(JSONObject().put("t", "stop").put("id", id).put("why", "declined"))
            return
        }
        val name = message.getString("name").replace(Regex("[/\\\\\\p{Cntrl}]"), "_").take(200)
            .ifBlank { "Received file" }
        val checkpoint = ReceiveCheckpoint(storage, requireNotNull(remoteId), id)
        val restored = checkpoint.restore(size)
        incoming = Incoming(id, name, size).apply {
            this.checkpoint = checkpoint
            hashes.addAll(restored)
        }
        if (restored.isNotEmpty()) onStatus("Partial file found. Choose where to save to resume.")
        onOffer(name)
    }

    private fun accept(item: Incoming) {
        if (link == null) return
        send(JSONObject().put("t", "accept").put("id", item.id)
            .put("from", item.hashes.size).put("prefix", root(item.hashes)))
    }

    fun chunk(bytes: ByteArray) {
        val item = incoming ?: return
        val chunk = TransferFrame.decode(bytes)
        if (chunk.file != item.number) return
        val block = item.block ?: error("Unexpected file data")
        val index = item.hashes.size * TransferFrame.CHUNKS_PER_BLOCK + item.offset / TransferFrame.CHUNK
        require(chunk.file == item.number && chunk.index == index &&
            chunk.payload.size == minOf(block.size - item.offset, TransferFrame.CHUNK))
        chunk.payload.copyInto(block, item.offset)
        item.offset += chunk.payload.size
        if (item.offset != block.size) return
        val digest = hash(block)
        require(digest == item.expectedHash) { "File integrity check failed" }
        RandomAccessFile(requireNotNull(item.staged), "rw").use {
            it.seek(item.hashes.size.toLong() * TransferFrame.BLOCK)
            it.write(block)
            it.fd.sync()
        }
        item.hashes.add(digest)
        requireNotNull(item.checkpoint).write(item.size, item.hashes)
        item.block = null
        send(JSONObject().put("t", "ack").put("id", item.id).put("n", item.hashes.size))
        reportProgress(item.name, item.hashes.size, item.size)
    }

    private fun save(item: Incoming) {
        item.number = null
        item.saving = true
        onProgress(FileProgress(item.name, item.size, item.size, 0, canCancel = false))
        onStatus("Saving " + item.name)
        scope.launch {
            try {
                val destination = requireNotNull(item.destination)
                requireNotNull(resolver.openOutputStream(destination, "wt")).use { output ->
                    requireNotNull(item.staged).inputStream().use { it.copyTo(output) }
                }
                item.completed = true
                item.checkpoint?.remove()
                send(JSONObject().put("t", "complete").put("id", item.id))
                onProgress(null)
                onStatus("Saved " + item.name)
                onSaved(item.name, destination)
            } catch (e: Exception) {
                onProgress(null)
                onStatus(e.message ?: "Could not save the file")
                onOffer(item.name)
            } finally {
                item.saving = false
            }
        }
    }

    private suspend fun transmit(
        peer: WebRtcPeerLink, item: Outgoing, number: Int, requested: Int, prefix: String
    ) {
        try {
            val count = TransferFrame.blockCount(item.size)
            val hashes = mutableListOf<String>()
            var from = requested.takeIf { it in 0..count } ?: 0
            fun open() = DataInputStream(requireNotNull(resolver.openInputStream(item.uri)))
            var input = open()
            try {
                for (i in 0 until from) {
                    val block = ByteArray(TransferFrame.blockSize(item.size, i))
                    input.readFully(block)
                    hashes.add(hash(block))
                }
                if (from > 0 && root(hashes) != prefix) {
                    from = 0
                    hashes.clear()
                    input.close()
                    input = open()
                }
                item.acknowledged = from
                check(link === peer)
                check(peer.sendText(JSONObject().put("t", "start").put("id", item.id)
                    .put("num", number).put("from", from).toString()))
                for (i in from until count) {
                    val block = ByteArray(TransferFrame.blockSize(item.size, i))
                    input.readFully(block)
                    val digest = hash(block)
                    hashes.add(digest)
                    check(peer.sendText(JSONObject().put("t", "block").put("num", number)
                        .put("i", i).put("hash", digest).toString()))
                    for (offset in block.indices step TransferFrame.CHUNK) {
                        withTimeout(30_000) {
                            while (peer.bufferedAmount > 512 * 1024) delay(10)
                        }
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        check(link === peer && outgoing === item)
                        val bytes = block.copyOfRange(offset, minOf(offset + TransferFrame.CHUNK, block.size))
                        check(peer.send(TransferFrame.encodeChunk(number,
                            i * TransferFrame.CHUNKS_PER_BLOCK + offset / TransferFrame.CHUNK, bytes)))
                    }
                    withTimeout(60_000) {
                        while (item.acknowledged <= i) delay(20)
                    }
                }
                check(peer.sendText(JSONObject().put("t", "end").put("num", number)
                    .put("root", root(hashes)).toString()))
            } finally {
                input.close()
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            if (link === peer) onStatus("Transfer timed out")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (link === peer) {
                send(JSONObject().put("t", "stop").put("id", item.id).put("why", "failed"))
                onStatus(e.message ?: "Could not send the file")
            }
        }
    }

    private fun send(message: JSONObject) { link?.sendText(message.toString()) }
    private fun beginProgress(name: String, blocks: Int, size: Long) {
        measuredAt = android.os.SystemClock.elapsedRealtime()
        measuredFrom = minOf(size, blocks.toLong() * TransferFrame.BLOCK)
        onProgress(FileProgress(name, measuredFrom, size, 0))
    }

    private fun reportProgress(name: String, blocks: Int, size: Long) {
        val bytes = minOf(size, blocks.toLong() * TransferFrame.BLOCK)
        val elapsed = android.os.SystemClock.elapsedRealtime() - measuredAt
        val rate = if (elapsed >= 1000) ((bytes - measuredFrom).coerceAtLeast(0) * 1000) / elapsed else 0
        onProgress(FileProgress(name, bytes, size, rate))
    }

    private companion object {
        const val MAX_SIZE = Int.MAX_VALUE.toLong() * TransferFrame.CHUNK
        fun hash(bytes: ByteArray): String = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(bytes),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        fun root(hashes: List<String>) = hash(hashes.joinToString("|").toByteArray())
    }
}
