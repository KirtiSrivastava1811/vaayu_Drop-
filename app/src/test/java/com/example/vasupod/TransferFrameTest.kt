package com.example.vasupod

import com.example.vasupod.network.TransferFrame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TransferFrameTest {
    @Test
    fun writesBrowserCompatibleHeader() {
        val frame = TransferFrame.encodeChunk(3, 64, byteArrayOf(5, 6))

        assertArrayEquals(
            byteArrayOf(1, 0, 0, 0, 0, 0, 0, 3, 0, 0, 0, 64, 0, 0, 0, 2, 5, 6),
            frame
        )
        val decoded = TransferFrame.decode(frame)
        assertEquals(3, decoded.file)
        assertEquals(64, decoded.index)
        assertArrayEquals(byteArrayOf(5, 6), decoded.payload)
    }

    @Test
    fun computesResumeBoundaryForShortFinalBlock() {
        val size = TransferFrame.BLOCK.toLong() + 5
        assertEquals(2, TransferFrame.blockCount(size))
        assertEquals(TransferFrame.BLOCK, TransferFrame.blockSize(size, 0))
        assertEquals(5, TransferFrame.blockSize(size, 1))
        assertEquals(0, TransferFrame.blockCount(0))
    }
}
