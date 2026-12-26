package `in`.ktox.radio.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BufferConfigTest {

    @Test fun defaultIsFiveSeconds() {
        assertEquals(5_000, BufferConfig.DEFAULT_MS)
        val p = BufferConfig.paramsFor(BufferConfig.DEFAULT_MS)
        assertEquals(5_000, p.bufferForPlaybackMs)
        assertEquals(5_000, p.bufferForPlaybackAfterRebufferMs)
        assertEquals(15_000, p.minBufferMs)
        assertEquals(30_000, p.maxBufferMs)
    }

    @Test fun presetsAre2to30Seconds() {
        assertEquals(listOf(2_000, 5_000, 10_000, 20_000, 30_000), BufferConfig.PRESETS_MS)
    }

    /** Mirrors every Assertions.checkArgument in DefaultLoadControl.Builder.setBufferDurationsMs. */
    @Test fun invariantsHoldForEverySetting() {
        val values = (BufferConfig.PRESETS_MS + (1..60).map { it * 1000 } + listOf(-5, 0, 999, 61_000, Int.MAX_VALUE / 8))
        for (ms in values) {
            val p = BufferConfig.paramsFor(ms)
            assertTrue("bufferForPlaybackMs >= 0 for $ms", p.bufferForPlaybackMs >= 0)
            assertTrue("bufferForPlaybackAfterRebufferMs >= 0 for $ms", p.bufferForPlaybackAfterRebufferMs >= 0)
            assertTrue("minBufferMs >= bufferForPlaybackMs for $ms", p.minBufferMs >= p.bufferForPlaybackMs)
            assertTrue("minBufferMs >= bufferForPlaybackAfterRebufferMs for $ms", p.minBufferMs >= p.bufferForPlaybackAfterRebufferMs)
            assertTrue("maxBufferMs >= minBufferMs for $ms", p.maxBufferMs >= p.minBufferMs)
            assertTrue(BufferConfig.isValid(p))
        }
    }

    @Test fun expectedValuesForPresets() {
        val expected = mapOf(
            2_000 to listOf(15_000, 30_000),
            5_000 to listOf(15_000, 30_000),
            10_000 to listOf(20_000, 40_000),
            20_000 to listOf(40_000, 80_000),
            30_000 to listOf(60_000, 120_000),
        )
        for ((ms, mm) in expected) {
            val p = BufferConfig.paramsFor(ms)
            assertEquals(ms, p.bufferForPlaybackMs)
            assertEquals(mm[0], p.minBufferMs)
            assertEquals(mm[1], p.maxBufferMs)
        }
    }

    @Test fun clampsOutOfRange() {
        assertEquals(1_000, BufferConfig.clamp(0))
        assertEquals(60_000, BufferConfig.clamp(600_000))
    }

    @Test fun reconnectBackoff() {
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 15_000L, 15_000L, 15_000L),
            (1..6).map { ReconnectPolicy.delayMsForAttempt(it) })
        assertEquals(15_000L, ReconnectPolicy.delayMsForAttempt(1000))
    }

    @Test fun formatText() {
        assertEquals("MP3  ·  44.1 kHz  ·  128 kbps  ·  Stereo", AudioFormatText.line("MP3", 44100, 128_000, 2))
        assertEquals("48 kHz", AudioFormatText.sampleRate(48000))
        assertEquals("AAC", AudioFormatText.codecName("audio/mp4a-latm"))
        assertEquals("MP3", AudioFormatText.codecName("audio/mpeg"))
    }
}
