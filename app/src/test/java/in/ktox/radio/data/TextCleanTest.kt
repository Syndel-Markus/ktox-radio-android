package `in`.ktox.radio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextCleanTest {

    @Test fun decimalEntitiesFromPhoneScreenshot() {
        assertEquals("池頼広 - Revelation", TextClean.decodeEntities("&#27744;&#38972;&#24195; - Revelation"))
    }

    @Test fun hexEntities() {
        assertEquals("池", TextClean.decodeEntities("&#x6C60;"))
        assertEquals("池", TextClean.decodeEntities("&#X6C60;"))
        assertEquals("Café", TextClean.decodeEntities("Caf&#xe9;"))
    }

    @Test fun supplementaryPlaneUsesSurrogatePairs() {
        assertEquals("\uD83E\uDD18 Metal", TextClean.decodeEntities("&#129304; Metal"))
        assertEquals("\uD83E\uDD18", TextClean.decodeEntities("&#x1F918;"))
    }

    @Test fun namedEntities() {
        assertEquals("Ciara & Ludacris", TextClean.decodeEntities("Ciara &amp; Ludacris"))
        assertEquals("\"Ride\" (Remix)", TextClean.decodeEntities("&quot;Ride&quot; (Remix)"))
        assertEquals("Don't Stop", TextClean.decodeEntities("Don&apos;t Stop"))
        assertEquals("<a> \u2013 \u2014 \u2026", TextClean.decodeEntities("&lt;a&gt; &ndash; &mdash; &hellip;"))
        assertEquals("Beyoncé", TextClean.decodeEntities("Beyonc&eacute;"))
    }

    @Test fun malformedAndUnknownEntitiesAreLeftIntact() {
        val cases = listOf(
            "AT&T", "Rock & Roll", "&amp", "&#;", "&#x;", "&#xZZ;", "&bogus;", "&#0;", "&#55357;", "&#xD800;",
            "&#1114112;", "&#99999999999;", "& amp;", "&#12a;",
        )
        for (c in cases) assertEquals(c, TextClean.decodeEntities(c))
        assertEquals("池 &bogus; & more", TextClean.decodeEntities("&#27744; &bogus; &amp; more"))
    }

    @Test fun singlePassDoesNotDoubleDecode() {
        assertEquals("&#27744;", TextClean.decodeEntities("&amp;#27744;"))
    }

    @Test fun repairsUtf8ReadAsLatin1() {
        // "Ǧ" (U+01E6, UTF-8 C7 A6) mis-read as ISO-8859-1 shows up as "Ç¦".
        assertEquals("AlǦ - Risk", TextClean.repairMojibake("Al\u00C7\u00A6 - Risk"))
        assertEquals("Beyoncé", TextClean.repairMojibake("Beyonc\u00C3\u00A9"))
    }

    @Test fun genuineLatin1IsNotTouched() {
        assertEquals("Café Ñandú", TextClean.repairMojibake("Café Ñandú"))
        assertEquals("plain ascii", TextClean.repairMojibake("plain ascii"))
    }

    @Test fun controlCharactersRemoved() {
        assertEquals("LIVE ou] - Risk", TextClean.stripControls("LIVE\u0000 ou]\u0085\u0093 -  Risk\n"))
    }

    @Test fun fullPipelineOnSdrStyleNoise() {
        // Entities from status-json + Latin-1 mojibake + C1 controls, as seen on the /sdr mount.
        // "ysâ" + two C1 boxes in the screenshot = UTF-8 E2 80 99 (right single quote) mis-read as Latin-1.
        assertEquals("AlǦ ys\u2019 - Risk (94.7 MHz WFM Stereo)",
            TextClean.clean("Al&#199;&#166; ys\u00E2\u0080\u0099 - Risk (94.7 MHz WFM Stereo)"))
        // Mojibake that is not valid UTF-8 is left alone, but control characters are still removed.
        assertEquals("AlÇ¦ ys - Risk", TextClean.clean("Al\u00C7\u00A6 ys\u0080 - Risk"))
        assertNull(TextClean.clean("  \u0001 "))
        assertNull(TextClean.clean(null))
    }

    @Test fun parserCleansDisplayFieldsButNotUrls() {
        val json = """{"icestats":{"source":{"listenurl":"http://ktox.in:8000/stream","server_type":"audio/mpeg","stream_start":"x",
            "title":"&#27744;&#38972;&#24195; - Revelation","server_name":"KTOX &amp; Friends","genre":"Goth&#x2F;EDM",
            "server_description":"DJ Syn&apos;s &quot;Broadcast&quot;"}}}"""
        val m = IcecastParser.parse(json).mounts.single()
        assertEquals("池頼広 - Revelation", m.title)
        assertEquals("KTOX & Friends", m.serverName)
        assertEquals("Goth/EDM", m.genre)
        assertEquals("DJ Syn's \"Broadcast\"", m.description)
        val d = DirectoryBuilder.build(IcecastParser.parse(json))
        assertEquals("池頼広 - Revelation", d.ktoxLive.nowPlaying)
        assertEquals(Stations.URL_FALLBACK, d.ktoxLive.url)
    }
}
