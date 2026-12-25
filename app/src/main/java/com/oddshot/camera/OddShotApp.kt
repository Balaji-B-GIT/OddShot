package com.oddshot.camera

import android.app.Application
import com.oddshot.camera.data.MediaRepository
import com.oddshot.camera.data.SettingsRepository
import com.oddshot.camera.engine.Camera2Controller
import com.oddshot.camera.engine.HapticsEngine
import com.oddshot.camera.engine.SoundEngine
import com.oddshot.camera.engine.TiltSensorEngine

class OddShotApp : Application() {
    lateinit var settings: SettingsRepository
        private set
    lateinit var mediaRepository: MediaRepository
        private set
    lateinit var soundEngine: SoundEngine
        private set
    lateinit var hapticsEngine: HapticsEngine
        private set
    lateinit var tiltSensor: TiltSensorEngine
        private set
    lateinit var cameraController: Camera2Controller
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(this)
        mediaRepository = MediaRepository(this, settings)
        soundEngine = SoundEngine(this)
        hapticsEngine = HapticsEngine(this)
        tiltSensor = TiltSensorEngine(this)
        cameraController = Camera2Controller(this, mediaRepository)

        val prefs = settings.preferences.value
        soundEngine.enabled = prefs.soundEnabled
        hapticsEngine.enabled = prefs.hapticsEnabled
        cameraController.setMirrorFront(prefs.mirrorFrontCamera)
    }

    override fun onTerminate() {
        super.onTerminate()
        soundEngine.release()
        tiltSensor.stop()
        cameraController.stopThread()
    }
}
