package com.example.vasupod

import com.example.vasupod.network.TransferFrame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TransferFrameInvariantTest {
    @Test
    fun roundTripPreservesPayloadAndMetadata() {
        val payload = ByteArray(1024) { (it % 251).toByte() }
        val frame = TransferFrame.encodeChunk(file = 2, index = 17, payload = payload)

        val decoded = TransferFrame.decode(frame)

        assertEquals(2, decoded.file)
        assertEquals(17, decoded.index)
        assertArrayEquals(payload, decoded.payload)
    }

    @Test
    fun blockSizingHandlesEmptyAndPartialFiles() {
        val size = TransferFrame.BLOCK.toLong() + 5

        assertEquals(0, TransferFrame.blockCount(0))
        assertEquals(2, TransferFrame.blockCount(size))
        assertEquals(TransferFrame.BLOCK, TransferFrame.blockSize(size, 0))
        assertEquals(5, TransferFrame.blockSize(size, 1))
    }

    @Test
    fun rangeLimitIsAWholeNumberOfChunks() {
        assertEquals(16 * TransferFrame.CHUNK, TransferFrame.RANGE_MAX)
    }
}
