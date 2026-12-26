package `in`.ktox.radio.playback

/** Exponential backoff: 2 s, 4 s, 8 s, then 15 s for every later attempt. */
object ReconnectPolicy {
    const val BASE_MS = 2_000L
    const val MAX_MS = 15_000L

    fun delayMsForAttempt(attempt: Int): Long {
        if (attempt <= 1) return BASE_MS
        val shift = (attempt - 1).coerceAtMost(10)
        return (BASE_MS shl shift).coerceAtMost(MAX_MS)
    }
}
