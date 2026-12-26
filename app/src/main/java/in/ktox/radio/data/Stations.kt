package `in`.ktox.radio.data

object Stations {
    const val BASE_URL = "http://ktox.in:8000"
    const val STATUS_URL = "$BASE_URL/status-json.xsl"

    const val PATH_LIVE = "/KTOX-Live"
    const val PATH_FALLBACK = "/stream"
    const val PATH_SDR = "/sdr"

    const val URL_LIVE = BASE_URL + PATH_LIVE
    const val URL_FALLBACK = BASE_URL + PATH_FALLBACK
    const val URL_SDR = BASE_URL + PATH_SDR

    const val ID_KTOX_LIVE = "ktox-live"
    const val ID_KTOX_SDR = "ktox-sdr"
    const val ID_MOUNT_PREFIX = "mount:"

    const val NAME_KTOX_LIVE = "KTOX Live"
    const val NAME_KTOX_SDR = "KTOX SDR"

    const val LABEL_LIVE = "LIVE"
    const val LABEL_FALLBACK = "Auto-DJ (Fallback)"
    const val LABEL_OFFLINE = "Offline"
    const val LABEL_UNKNOWN = "Status unknown"

    val OFFICIAL_PATHS = setOf(PATH_LIVE, PATH_FALLBACK, PATH_SDR).map { it.lowercase() }.toSet()

    fun mountUrl(path: String): String = BASE_URL + (if (path.startsWith("/")) path else "/$path")
}
