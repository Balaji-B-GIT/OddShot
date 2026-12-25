package com.oddshot.camera.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.oddshot.camera.R
import com.oddshot.camera.model.ShutterSoundType

class SoundEngine(context: Context) {
    private val soundPool: SoundPool
    private val sounds = mutableMapOf<SoundKey, Int>()
    @Volatile var enabled: Boolean = true

    enum class SoundKey {
        SHUTTER_MECHANICAL,
        SHUTTER_DISPOSABLE,
        SHUTTER_POLAROID,
        DIAL_TICK,
        FOCUS_TICK,
        FILM_WIND,
        TOGGLE_CLICK,
        MORPH_WHOOSH,
        VIDEO_BEEP
    }

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(attrs)
            .build()

        sounds[SoundKey.SHUTTER_MECHANICAL] = soundPool.load(context, R.raw.shutter_mechanical, 1)
        sounds[SoundKey.SHUTTER_DISPOSABLE] = soundPool.load(context, R.raw.shutter_disposable, 1)
        sounds[SoundKey.SHUTTER_POLAROID] = soundPool.load(context, R.raw.shutter_polaroid, 1)
        sounds[SoundKey.DIAL_TICK] = soundPool.load(context, R.raw.dial_tick, 1)
        sounds[SoundKey.FOCUS_TICK] = soundPool.load(context, R.raw.focus_tick, 1)
        sounds[SoundKey.FILM_WIND] = soundPool.load(context, R.raw.film_wind, 1)
        sounds[SoundKey.TOGGLE_CLICK] = soundPool.load(context, R.raw.toggle_click, 1)
        sounds[SoundKey.MORPH_WHOOSH] = soundPool.load(context, R.raw.morph_whoosh, 1)
        sounds[SoundKey.VIDEO_BEEP] = soundPool.load(context, R.raw.video_beep, 1)
    }

    fun play(key: SoundKey, volume: Float = 0.85f, rate: Float = 1.0f) {
        if (!enabled) return
        val id = sounds[key] ?: return
        if (id != 0) {
            soundPool.play(id, volume, volume, 1, 0, rate.coerceIn(0.6f, 1.8f))
        }
    }

    fun playShutter(type: ShutterSoundType) {
        when (type) {
            ShutterSoundType.MECHANICAL -> play(SoundKey.SHUTTER_MECHANICAL, 0.95f)
            ShutterSoundType.DISPOSABLE -> play(SoundKey.SHUTTER_DISPOSABLE, 0.92f)
            ShutterSoundType.POLAROID -> play(SoundKey.SHUTTER_POLAROID, 0.92f)
            ShutterSoundType.VIDEO_BEEP -> play(SoundKey.VIDEO_BEEP, 0.72f)
        }
    }

    fun release() {
        soundPool.release()
    }
}
