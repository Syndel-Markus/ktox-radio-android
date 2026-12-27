package `in`.ktox.radio.playback

import androidx.media3.common.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import androidx.media3.common.Player
import org.junit.Test

class CleanMetadataPlayerTest {
    @Test fun cleansIcyTitleForLockScreen() {
        val raw = MediaMetadata.Builder().setTitle("&#27744;&#38972;&#24195; - Revelation").setArtist("KTOX Live").build()
        val clean = CleanMetadataPlayer.cleanMetadata(raw)
        assertEquals("池頼広 - Revelation", clean.title.toString())
        assertEquals("KTOX Live", clean.artist.toString())
    }

    @Test fun untouchedMetadataIsReturnedAsIs() {
        val raw = MediaMetadata.Builder().setTitle("Bob Seger - Turn the Page").setArtist("KTOX Live").build()
        assertSame(raw, CleanMetadataPlayer.cleanMetadata(raw))
    }

    /** Guards against Kotlin `by` delegation silently dropping Java default methods of Player.Listener. */
    @Test fun cleaningListenerForwardsEveryPlayerListenerCallback() {
        val cls = Class.forName("in.ktox.radio.playback.CleanMetadataPlayer\$CleaningListener")
        val declared = cls.declaredMethods.map { it.name to it.parameterTypes.toList() }.toSet()
        val missing = Player.Listener::class.java.methods
            .filter { it.declaringClass == Player.Listener::class.java }
            .map { it.name to it.parameterTypes.toList() }
            .filter { it !in declared }
        assertTrue("Not forwarded: $missing", missing.isEmpty())
    }
}
