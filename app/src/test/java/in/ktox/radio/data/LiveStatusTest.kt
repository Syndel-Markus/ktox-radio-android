package `in`.ktox.radio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Optional check against a real status-json.xsl snapshot:
 *   curl -s http://ktox.in:8000/status-json.xsl > /tmp/ktox-status.json
 *   KTOX_LIVE_JSON=/tmp/ktox-status.json ./gradlew testDebugUnitTest
 * Skipped when KTOX_LIVE_JSON is not set (e.g. on F-Droid's offline build servers).
 */
class LiveStatusTest {
    @Test fun parsesLiveSnapshot() {
        val path = System.getenv("KTOX_LIVE_JSON")
        assumeTrue(path != null && File(path).isFile)
        val d = DirectoryBuilder.build(IcecastParser.parse(File(path!!).readText()))
        println("KTOX Live -> ${d.ktoxLiveMode} ${d.ktoxLive.url} [${d.ktoxLive.statusLabel}] ${d.ktoxLive.nowPlaying}")
        println("KTOX SDR  -> online=${d.sdr.online} [${d.sdr.statusLabel}] ${d.sdr.nowPlaying}")
        println("Others    -> ${d.others.map { it.name + " " + it.url }}")
        assertEquals(Stations.ID_KTOX_LIVE, d.ktoxLive.id)
        assertTrue(d.ktoxLive.url == Stations.URL_LIVE || d.ktoxLive.url == Stations.URL_FALLBACK)
        assertTrue(d.others.none { it.url in setOf(Stations.URL_LIVE, Stations.URL_FALLBACK, Stations.URL_SDR) })
    }
}
