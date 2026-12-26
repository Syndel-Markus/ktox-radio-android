package `in`.ktox.radio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IcecastParserTest {

    // Real response captured from http://ktox.in:8000/status-json.xsl on 2026-12-26.
    private val liveSample = """
        {"icestats":{"admin":"icemaster@localhost","host":"ktox.in","location":"Syn's Mothership","server_id":"Icecast 2.4.4",
        "server_start":"Fri, 18 Dec 2026 00:27:38 -0600","server_start_iso8601":"2026-12-18T00:27:38-0600",
        "source":[{"listeners":0,"listenurl":"http://ktox.in:8000/KTOX-Live","dummy":null},
        {"genre":"Radio","listener_peak":1,"listeners":0,"listenurl":"http://ktox.in:8000/sdr","server_description":"Live RTL-SDR Audio Stream",
         "server_name":"KTOX SDR","server_type":"audio/mpeg","stream_start":"Fri, 25 Dec 2026 01:01:43 -0600",
         "stream_start_iso8601":"2026-12-25T01:01:43-0600","title":"Mix 94.7 - Mix (94.7 MHz WFM Stereo)","dummy":null},
        {"audio_info":"bitrate=128Kbs;samplerate=44100;channels=2","bitrate":"128Kbs","channels":2,"genre":"Goth/EDM/Industrial/Metal",
         "listener_peak":4,"listeners":1,"listenurl":"http://ktox.in:8000/stream","samplerate":44100,
         "server_description":"KTOX Radio - DJ Syn's Broadcast Server","server_name":"KTOX-Idle","server_type":"audio/mpeg",
         "server_url":"http://ktox.in:8000/stream","stream_start":"Fri, 18 Dec 2026 00:27:47 -0600",
         "stream_start_iso8601":"2026-12-18T00:27:47-0600","title":"Kygo & Selena Gomez - It Ain't Me (Alex Nels Remix)","dummy":null}]}}
    """.trimIndent()

    @Test fun parsesArrayOfSources() {
        val r = IcecastParser.parse(liveSample)
        assertEquals("Icecast 2.4.4", r.serverId)
        assertEquals(listOf("/KTOX-Live", "/sdr", "/stream"), r.mounts.map { it.path })
        val stream = r.mounts.first { it.path == "/stream" }
        assertEquals(128, stream.bitrateKbps)
        assertEquals(44100, stream.sampleRateHz)
        assertEquals(2, stream.channels)
        assertEquals(1, stream.listeners)
        assertTrue(stream.isLive)
    }

    @Test fun offlineStubIsNotLive() {
        val live = IcecastParser.parse(liveSample).mounts.first { it.path == "/KTOX-Live" }
        assertFalse(live.isLive)
        assertNull(live.serverType)
        assertEquals(0, live.listeners)
    }

    @Test fun liveOfflineFallsBackToStreamWithSongTitle() {
        val d = DirectoryBuilder.build(IcecastParser.parse(liveSample))
        assertEquals(KtoxLiveMode.FALLBACK, d.ktoxLiveMode)
        assertEquals(Stations.URL_FALLBACK, d.ktoxLive.url)
        assertEquals("Auto-DJ (Fallback)", d.ktoxLive.statusLabel)
        assertEquals("Kygo & Selena Gomez - It Ain't Me (Alex Nels Remix)", d.ktoxLive.nowPlaying)
        assertEquals(Stations.ID_KTOX_LIVE, d.ktoxLive.id)
    }

    @Test fun sdrShowsStationTitle() {
        val d = DirectoryBuilder.build(IcecastParser.parse(liveSample))
        assertTrue(d.sdr.online)
        assertEquals(Stations.URL_SDR, d.sdr.url)
        assertEquals("Mix 94.7 - Mix (94.7 MHz WFM Stereo)", d.sdr.nowPlaying)
        assertTrue(d.others.isEmpty())
    }

    @Test fun liveMountWinsWhenOnAir() {
        val json = """{"icestats":{"source":[
            {"listenurl":"http://ktox.in:8000/KTOX-Live","server_type":"audio/mpeg","stream_start_iso8601":"2026-12-26T20:00:00-0600","title":"DJ Syn - Live Set","listeners":7},
            {"listenurl":"http://ktox.in:8000/stream","server_type":"audio/mpeg","stream_start":"x","title":"idle track"}]}}"""
        val d = DirectoryBuilder.build(IcecastParser.parse(json))
        assertEquals(KtoxLiveMode.LIVE, d.ktoxLiveMode)
        assertEquals(Stations.URL_LIVE, d.ktoxLive.url)
        assertEquals("LIVE", d.ktoxLive.statusLabel)
        assertEquals("DJ Syn - Live Set", d.ktoxLive.nowPlaying)
        assertEquals(7, d.ktoxLive.listeners)
    }

    @Test fun singleObjectSource() {
        val json = """{"icestats":{"server_id":"Icecast 2.4.4","source":
            {"listenurl":"http://ktox.in:8000/stream","server_type":"audio/mpeg","stream_start":"Fri, 18 Dec 2026","title":"Only Track","bitrate":192,"samplerate":"48000","channels":"1"}}}"""
        val r = IcecastParser.parse(json)
        assertEquals(1, r.mounts.size)
        assertEquals(192, r.mounts[0].bitrateKbps)
        assertEquals(48000, r.mounts[0].sampleRateHz)
        assertEquals(1, r.mounts[0].channels)
        val d = DirectoryBuilder.build(r)
        assertEquals(KtoxLiveMode.FALLBACK, d.ktoxLiveMode)
        assertEquals("Only Track", d.ktoxLive.nowPlaying)
        assertFalse(d.sdr.online)
        assertEquals("Offline", d.sdr.nowPlaying)
        assertEquals("Offline", d.sdr.statusLabel)
    }

    @Test fun noSourcesAtAll() {
        val d = DirectoryBuilder.build(IcecastParser.parse("""{"icestats":{"server_id":"Icecast 2.4.4"}}"""))
        assertEquals(KtoxLiveMode.OFFLINE, d.ktoxLiveMode)
        assertEquals("Offline", d.ktoxLive.statusLabel)
        assertFalse(d.sdr.online)
        assertTrue(d.others.isEmpty())
    }

    @Test fun discoversExtraMountsWithoutDuplicatingOfficialOnes() {
        val json = """{"icestats":{"source":[
            {"listenurl":"http://ktox.in:8000/KTOX-Live","listeners":0},
            {"listenurl":"http://ktox.in:8000/stream","server_type":"audio/mpeg","stream_start":"x","title":"a"},
            {"listenurl":"http://ktox.in:8000/sdr","server_type":"audio/mpeg","stream_start":"x","title":"b"},
            {"listenurl":"http://localhost:8000/darkwave.ogg","server_type":"application/ogg","stream_start":"x","server_name":"Darkwave Hour","title":"Track Z","audio_info":"ice-bitrate=96;ice-samplerate=48000;ice-channels=2"},
            {"listenurl":"http://ktox.in:8000/aux","server_name":"Aux (offline stub)","listeners":0}
        ]}}"""
        val d = DirectoryBuilder.build(IcecastParser.parse(json))
        assertEquals(1, d.others.size)
        val o = d.others[0]
        assertEquals("Darkwave Hour", o.name)
        assertEquals("http://ktox.in:8000/darkwave.ogg", o.url) // always rebuilt on the public host
        assertEquals("mount:/darkwave.ogg", o.id)
        assertEquals("Track Z", o.nowPlaying)
        assertEquals(96, o.bitrateKbps)
        assertEquals(48000, o.sampleRateHz)
    }

    @Test fun leadingIntHandlesIcecastQuirks() {
        assertEquals(128, IcecastParser.leadingInt("128Kbs"))
        assertEquals(44100, IcecastParser.leadingInt(44100))
        assertEquals(2, IcecastParser.leadingInt(" 2 "))
        assertNull(IcecastParser.leadingInt("n/a"))
        assertNull(IcecastParser.leadingInt(null))
    }

    @Test fun unknownDirectoryStillOffersOfficialStreams() {
        val d = DirectoryBuilder.unknown("timeout")
        assertEquals(KtoxLiveMode.UNKNOWN, d.ktoxLiveMode)
        assertEquals(Stations.URL_LIVE, d.ktoxLive.url)
        assertEquals(Stations.URL_SDR, d.sdr.url)
        assertEquals("timeout", d.error)
    }
}
