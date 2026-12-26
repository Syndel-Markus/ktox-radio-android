package `in`.ktox.radio.playback

import android.content.Context
import android.content.SharedPreferences

object BufferSettings {
    const val PREFS = "ktox_radio_prefs"
    const val KEY_BUFFER_MS = "buffer_ms"

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(context: Context): Int = BufferConfig.clamp(prefs(context).getInt(KEY_BUFFER_MS, BufferConfig.DEFAULT_MS))

    fun set(context: Context, ms: Int) {
        prefs(context).edit().putInt(KEY_BUFFER_MS, BufferConfig.clamp(ms)).apply()
    }
}
