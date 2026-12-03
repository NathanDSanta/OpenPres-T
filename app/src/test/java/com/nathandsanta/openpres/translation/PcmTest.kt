package com.nathandsanta.openpres.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmTest {
    @Test
    fun formatFromTheContentType() {
        assertEquals(PcmFormat(24_000, 1), PcmFormat.parse("audio/L16; rate=24000; channels=1"))
        assertEquals(PcmFormat(48_000, 2), PcmFormat.parse("audio/L16; rate=48000; channels=2"))
        assertEquals(2, PcmFormat(24_000, 1).frameBytes)
        assertNull(PcmFormat.parse("application/json"))
        assertNull(PcmFormat.parse("audio/L16; channels=1"))
        assertNull(PcmFormat.parse(null))
    }

    /** Android's player: takes what fits in its buffer and starts once the buffer is full. */
    private class FakePlayer(val capacity: Int) {
        var buffered = 0
        var started = false

        fun write(length: Int): Int {
            val taken = minOf(length, capacity - buffered)
            buffered += taken
            if (buffered == capacity) started = true
            return taken
        }

        fun play(bytes: Int) {
            if (started) buffered -= minOf(bytes, buffered)
        }
    }

    @Test
    fun thePlayerFillsUpStartsAndStaysCloseToLive() {
        val chunk = ByteArray(2400) // 50 ms of 24 kHz mono, as the server sends it
        val player = FakePlayer(capacity = 24_000) // 0.5 s, like the app's
        val pending = Pending(PcmFormat(24_000, 1))
        fun arrive() {
            pending.add(chunk, chunk.size)
            assertEquals(0, pending.feed { _, _, length -> player.write(length) })
        }
        // In real time: the player fills up (nothing is held back before), starts, and plays on.
        repeat(120) {
            arrive()
            player.play(2400)
        }
        assertTrue(player.started)
        assertEquals(0L, pending.skipped)
        assertEquals(0, pending.waiting)
        // The Wi-Fi stalls for 2 s (the player runs dry), then everything comes at once: the
        // player fills up again and at most 400 ms more waits; the rest is skipped.
        repeat(40) { player.play(2400) }
        repeat(40) { arrive() }
        assertEquals(24_000, player.buffered)
        assertTrue(pending.waiting <= 19_200)
        assertTrue(pending.skipped > 0)
    }

    @Test
    fun framesSplitBetweenReadsWaitForTheirOtherHalf() {
        val pending = Pending(PcmFormat(24_000, 1))
        val given = mutableListOf<Int>()
        pending.add(ByteArray(5), 5)
        pending.feed { _, _, length -> given.add(length); length }
        assertEquals(listOf(4), given)
        assertEquals(1, pending.waiting)
        pending.add(ByteArray(3), 3)
        pending.feed { _, _, length -> given.add(length); length }
        assertEquals(listOf(4, 4), given)
        assertEquals(0, pending.waiting)
        // A player error is passed on.
        pending.add(ByteArray(2), 2)
        assertEquals(-6, pending.feed { _, _, _ -> -6 })
    }
}
