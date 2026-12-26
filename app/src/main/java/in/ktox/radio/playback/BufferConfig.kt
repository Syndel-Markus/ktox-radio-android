package `in`.ktox.radio.playback

import kotlin.math.max

/**
 * Maps the single user-facing "buffer" setting to ExoPlayer DefaultLoadControl durations.
 *
 * DefaultLoadControl asserts: bufferForPlaybackMs >= 0, bufferForPlaybackAfterRebufferMs >= 0,
 * minBufferMs >= bufferForPlaybackMs, minBufferMs >= bufferForPlaybackAfterRebufferMs, maxBufferMs >= minBufferMs.
 */
object BufferConfig {
    const val DEFAULT_MS = 5_000
    const val MIN_MS = 1_000
    const val MAX_MS = 60_000
    val PRESETS_MS = listOf(2_000, 5_000, 10_000, 20_000, 30_000)

    data class Params(
        val minBufferMs: Int,
        val maxBufferMs: Int,
        val bufferForPlaybackMs: Int,
        val bufferForPlaybackAfterRebufferMs: Int,
    )

    fun clamp(ms: Int): Int = ms.coerceIn(MIN_MS, MAX_MS)

    fun paramsFor(userBufferMs: Int): Params {
        val b = clamp(userBufferMs)
        val minBuffer = max(b * 2, 15_000)
        val maxBuffer = max(b * 4, 30_000)
        return Params(
            minBufferMs = minBuffer,
            maxBufferMs = max(maxBuffer, minBuffer),
            bufferForPlaybackMs = b,
            bufferForPlaybackAfterRebufferMs = b,
        )
    }

    fun isValid(p: Params): Boolean =
        p.bufferForPlaybackMs >= 0 &&
            p.bufferForPlaybackAfterRebufferMs >= 0 &&
            p.minBufferMs >= p.bufferForPlaybackMs &&
            p.minBufferMs >= p.bufferForPlaybackAfterRebufferMs &&
            p.maxBufferMs >= p.minBufferMs

    fun label(ms: Int): String = if (ms % 1000 == 0) "${ms / 1000} s" else String.format(java.util.Locale.US, "%.1f s", ms / 1000.0)
}
