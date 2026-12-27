package `in`.ktox.radio.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.HttpURLConnection
import java.net.URL

/** Blocking fetch of status-json.xsl. Call from a background thread. Latest result is shared app-wide. */
object StatusRepository {
    private const val USER_AGENT = "KTOXRadio/1.0"
    private val _directory = MutableStateFlow<StationDirectory?>(null)
    val directory: StateFlow<StationDirectory?> = _directory

    fun fetchBlocking(url: String = Stations.STATUS_URL): StationDirectory {
        val dir = try {
            DirectoryBuilder.build(IcecastParser.parse(download(url)))
        } catch (e: Exception) {
            val previous = _directory.value
            // Keep the last good snapshot but mark the error; otherwise fall back to "unknown".
            previous?.copy(error = e.message ?: e.javaClass.simpleName)
                ?: DirectoryBuilder.unknown(e.message ?: e.javaClass.simpleName)
        }
        _directory.value = dir
        return dir
    }

    private fun download(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
            conn.useCaches = false
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            // Icecast serves status-json.xsl as UTF-8; decode the raw bytes explicitly (never the platform default).
            val bytes = conn.inputStream.use { it.readBytes() }
            return String(bytes, Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }
}
