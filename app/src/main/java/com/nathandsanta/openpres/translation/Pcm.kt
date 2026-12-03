package com.nathandsanta.openpres.translation

/** The sound's format, from a Content-Type like "audio/L16; rate=24000; channels=1". */
data class PcmFormat(val rate: Int, val channels: Int) {
    /** Bytes per frame: 16-bit samples, one per channel. */
    val frameBytes: Int get() = 2 * channels

    companion object {
        fun parse(contentType: String?): PcmFormat? {
            val type = contentType?.trim() ?: return null
            if (!type.startsWith("audio/L16", ignoreCase = true)) return null
            fun param(name: String) = Regex("""$name=(\d+)""").find(type)?.groupValues?.get(1)?.toIntOrNull()
            val rate = param("rate") ?: return null
            val channels = param("channels") ?: 1
            if (rate !in 8_000..96_000 || channels !in 1..2) return null
            return PcmFormat(rate, channels)
        }
    }
}

/**
 * The sound between the network and the player, kept close to live. The player takes what fits
 * in its buffer without waiting, so the network is always read straight away; what it can't take
 * yet waits here. When more than `slackMs` waits here on top of a full player (the Wi-Fi stalled,
 * then delivered a burst), all but the newest `keepMs` is skipped rather than heard late.
 *
 * Android starts playing only once the player's buffer is full (its start threshold is the
 * buffer's capacity), so the player is always filled first: nothing waits here before that.
 */
class Pending(private val format: PcmFormat, slackMs: Int = 400, keepMs: Int = 100) {
    private val slackBytes = bytesOf(slackMs)
    private val keepBytes = bytesOf(keepMs)
    private var data = ByteArray(0)
    private var size = 0

    /** Bytes the player hasn't taken yet. */
    val waiting: Int get() = size

    /** Bytes skipped so far to stay close to live. */
    var skipped = 0L
        private set

    private fun bytesOf(ms: Int) = (format.rate.toLong() * ms / 1000).toInt() * format.frameBytes

    /** What arrived from the network (any length: a frame split between reads waits for the rest). */
    fun add(bytes: ByteArray, length: Int) {
        if (size + length > data.size) data = data.copyOf(maxOf(size + length, data.size * 2))
        System.arraycopy(bytes, 0, data, size, length)
        size += length
    }

    /**
     * Gives the player the whole frames it takes now. `write(bytes, offset, length)` returns how
     * many bytes it took (0 while its buffer is full) or a negative error, which is returned;
     * otherwise 0.
     */
    fun feed(write: (ByteArray, Int, Int) -> Int): Int {
        val whole = size - size % format.frameBytes
        if (whole > 0) {
            val taken = write(data, 0, whole)
            if (taken < 0) return taken
            remove(taken)
        }
        if (size > slackBytes) {
            val drop = (size - keepBytes).let { it - it % format.frameBytes }
            remove(drop)
            skipped += drop
        }
        return 0
    }

    private fun remove(count: Int) {
        System.arraycopy(data, count, data, 0, size - count)
        size -= count
    }
}
