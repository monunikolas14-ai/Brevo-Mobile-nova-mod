package com.enrp.game.gui.endless

import android.content.Context
import com.enrp.game.core.Samp

/** BREVO MOBILE RP: bridge to the native settings (multiplayer/java_systems/NovaSettings.cpp). */
object NovaNative {
    // GTA mobile setting ids (eMobileSettings)
    const val MS_DRAW_DISTANCE = 2
    const val MS_SHADOWS = 5

    // interface flags
    const val FLAG_FPS_COUNTER = 0
    const val FLAG_HP_TEXT = 1
    const val FLAG_HIDE_TEXTS = 2
    const val FLAG_3D_IN_CAR = 3
    const val FLAG_DAMAGE = 4

    @JvmStatic external fun getFps(): Int
    @JvmStatic external fun setFps(fps: Int)
    /** what: 0 value, 1 min, 2 max */
    @JvmStatic external fun getMs(id: Int, what: Int): Int
    @JvmStatic external fun setMs(id: Int, value: Int)
    @JvmStatic external fun setSfxVolume(percent: Int)
    @JvmStatic external fun setMusicVolume(percent: Int)
    @JvmStatic external fun getFlag(which: Int): Boolean
    @JvmStatic external fun setFlag(which: Int, b: Boolean)

    private val prefs get() = Samp.activity.getSharedPreferences("nova_settings", Context.MODE_PRIVATE)

    fun saved(key: String, def: Int): Int = try { prefs.getInt(key, def) } catch (e: Exception) { def }
    fun save(key: String, v: Int) { try { prefs.edit().putInt(key, v).apply() } catch (e: Exception) { } }

    /** draw distance in percent (0..100) mapped onto the game's own range */
    fun applyDrawDistance(percent: Int) {
        try {
            val min = getMs(MS_DRAW_DISTANCE, 1); val max = getMs(MS_DRAW_DISTANCE, 2)
            if (max > min) setMs(MS_DRAW_DISTANCE, min + (max - min) * percent / 100)
        } catch (e: Throwable) { }
    }

    fun applyShadows(on: Boolean) { try { setMs(MS_SHADOWS, if (on) 2 else 0) } catch (e: Throwable) { } }

    /** re-apply what the player chose last time (called when the HUD starts) */
    fun applySaved() {
        try {
            val dd = saved("draw", -1); if (dd >= 0) applyDrawDistance(dd)
            val sh = saved("shadows", -1); if (sh >= 0) applyShadows(sh == 1)
            val sfx = saved("sfx", -1); if (sfx >= 0) setSfxVolume(sfx)
            val mus = saved("music", -1); if (mus >= 0) setMusicVolume(mus)
        } catch (e: Throwable) { }
    }
}
