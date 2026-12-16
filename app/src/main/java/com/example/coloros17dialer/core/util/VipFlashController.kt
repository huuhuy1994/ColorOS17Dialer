package com.example.coloros17dialer.core.util

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Smart VIP Camera LED Flash Controller.
 * Gently pulses the rear LED flash ONLY when a saved Contact / Verified Utility calls while
 * the device is in Silent or Vibrate mode — never flashes for Spam or Telemarketing calls!
 */
class VipFlashController(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var torchOn = false
    private var cameraId: String? = null
    private var pulseCount = 0

    private val toggleRunnable = object : Runnable {
        override fun run() {
            if (!running || pulseCount >= 24) {
                stop()
                return
            }
            torchOn = !torchOn
            setTorch(torchOn)
            pulseCount++
            handler.postDelayed(this, if (torchOn) 180L else 520L)
        }
    }

    fun startIfSilentMode() {
        if (running) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) return

        cameraId = findRearFlashCameraId() ?: return
        running = true
        torchOn = false
        pulseCount = 0
        handler.post(toggleRunnable)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(toggleRunnable)
        if (torchOn) {
            torchOn = false
            setTorch(false)
        }
    }

    private fun findRearFlashCameraId(): String? {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun setTorch(enabled: Boolean) {
        val id = cameraId ?: return
        try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            cm?.setTorchMode(id, enabled)
        } catch (_: Throwable) {
        }
    }
}
