package com.example.vasupod.network

import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

internal class ReceiveCheckpoint(directory: File, peer: String, offer: String) {
    private val key = MessageDigest.getInstance("SHA-256")
        .digest("$peer:$offer".toByteArray()).joinToString("") { "%02x".format(it) }
    private val folder = File(directory, "partial-transfers")
    val data = File(folder, "$key.part")
    private val index = AtomicFile(File(folder, "$key.json"))

    fun restore(size: Long): List<String> {
        if (!data.isFile) return emptyList()
        return runCatching {
            val record = JSONObject(index.readFully().toString(Charsets.UTF_8))
            require(record.getLong("size") == size)
            val hashes = record.getJSONArray("hashes")
            val count = hashes.length()
            require(count <= TransferFrame.blockCount(size))
            require(data.length() >= minOf(size, count.toLong() * TransferFrame.BLOCK))
            (0 until count).map { i ->
                hashes.getString(i).also { require(it.matches(Regex("[A-Za-z0-9_-]{43}"))) }
            }
        }.getOrElse {
            remove()
            emptyList()
        }
    }

    fun write(size: Long, hashes: List<String>) {
        check(folder.isDirectory || folder.mkdirs())
        val bytes = JSONObject().put("size", size).put("hashes", JSONArray(hashes))
            .toString().toByteArray(Charsets.UTF_8)
        val stream = index.startWrite()
        try {
            stream.write(bytes)
            index.finishWrite(stream)
        } catch (error: Exception) {
            index.failWrite(stream)
            throw error
        }
    }

    fun remove() {
        index.delete()
        data.delete()
    }
}
