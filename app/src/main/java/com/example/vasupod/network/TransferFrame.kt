package com.example.vasupod.network

import java.nio.ByteBuffer
import java.nio.ByteOrder

object TransferFrame {
    const val HEADER = 16
    const val CHUNK = 64 * 1024 - HEADER
    const val CHUNKS_PER_BLOCK = 64
    const val BLOCK = CHUNK * CHUNKS_PER_BLOCK
    const val RANGE_MAX = 16 * CHUNK

    data class Chunk(val file: Int, val index: Int, val payload: ByteArray)

    fun encodeChunk(file: Int, index: Int, payload: ByteArray, kind: Byte = 1): ByteArray {
        require(payload.isNotEmpty() && payload.size <= CHUNK)
        return ByteBuffer.allocate(HEADER + payload.size)
            .order(ByteOrder.BIG_ENDIAN)
            .put(kind)
            .put(ByteArray(3))
            .putInt(file)
            .putInt(index)
            .putInt(payload.size)
            .put(payload)
            .array()
    }

    fun decode(data: ByteArray): Chunk {
        require(data.size > HEADER && data.size <= HEADER + CHUNK)
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        val kind = buffer.get()
        require(kind == 1.toByte() || kind == 2.toByte())
        buffer.position(4)
        val file = buffer.int
        val index = buffer.int
        val length = buffer.int
        require(length == data.size - HEADER && length in 1..CHUNK)
        val payload = ByteArray(length)
        buffer.get(payload)
        return Chunk(file, index, payload)
    }

    fun blockCount(size: Long): Int =
        ((size + BLOCK - 1) / BLOCK).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    fun blockSize(size: Long, index: Int): Int {
        val remaining = size - index.toLong() * BLOCK
        require(remaining > 0)
        return minOf(BLOCK.toLong(), remaining).toInt()
    }
}
