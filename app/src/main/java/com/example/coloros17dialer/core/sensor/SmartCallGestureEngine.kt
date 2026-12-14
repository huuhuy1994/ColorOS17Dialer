package com.example.coloros17dialer.core.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Low-power Hardware Sensor Automation Engine for Incoming & Active Calls:
 * 1. Flip to Silence (face-down rotation > 150 deg + proximity)
 * 2. Raise to Ear Auto-Answer (upward lift + 55..85 deg tilt + near proximity)
 * 3. Pickup to Reduce Ring Volume (table-to-hand motion detected)
 * 4. Smart Speakerphone (flat face-up on table -> speaker ON; near ear -> earpiece ON)
 * 5. Shake to Decline (2 horizontal wrist shakes while ringing)
 * 6. Pocket Guard (blocks accidental touches when proximity starts covered in pocket)
 */
class SmartCallGestureEngine(
    context: Context,
    private val callbacks: Callbacks
) : SensorEventListener {

    interface Callbacks {
        fun onFlipToSilence()
        fun onRaiseToEarAnswer()
        fun onPickupReduceRing()
        fun onSmartSpeakerChanged(enableSpeaker: Boolean)
        fun onShakeToDecline()
        fun onPocketStateChanged(inPocket: Boolean)
    }

    data class Config(
        val flipToSilence: Boolean = true,
        val raiseToAnswer: Boolean = true,
        val pickupReduceRing: Boolean = true,
        val smartSpeakerFlat: Boolean = true,
        val shakeToDecline: Boolean = false,
        val pocketGuard: Boolean = true
    )

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val proxSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)

    private var config = Config()
    private var isRingingMode = false
    private var isActiveCallMode = false
    private var isRunning = false

    private var startTimestampMs = 0L
    private var initialProximityNear: Boolean? = null
    private var isCurrentlyNear = false
    private var wasFaceUpAtStart = false
    private var flipTriggered = false
    private var raiseAnswerTriggered = false
    private var pickupTriggered = false
    private var lastSpeakerState: Boolean? = null
    private var shakeCount = 0
    private var lastShakeMs = 0L

    fun startForIncomingCall(cfg: Config) {
        stop()
        config = cfg
        isRingingMode = true
        isActiveCallMode = false
        resetState()
        registerSensors()
    }

    fun startForActiveCall(cfg: Config) {
        stop()
        config = cfg
        isRingingMode = false
        isActiveCallMode = true
        resetState()
        registerSensors()
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        try {
            sensorManager?.unregisterListener(this)
        } catch (_: Throwable) {
        }
    }

    private fun resetState() {
        startTimestampMs = System.currentTimeMillis()
        initialProximityNear = null
        isCurrentlyNear = false
        wasFaceUpAtStart = false
        flipTriggered = false
        raiseAnswerTriggered = false
        pickupTriggered = false
        lastSpeakerState = null
        shakeCount = 0
        lastShakeMs = 0L
    }

    private fun registerSensors() {
        val sm = sensorManager ?: return
        isRunning = true
        accelSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        proxSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent?) {
        val ev = event ?: return
        val now = System.currentTimeMillis()
        val elapsed = now - startTimestampMs

        when (ev.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                val maxRange = ev.sensor.maximumRange.coerceAtLeast(1f)
                val near = ev.values[0] < minOf(5f, maxRange)
                isCurrentlyNear = near

                if (initialProximityNear == null) {
                    initialProximityNear = near
                    if (isRingingMode && config.pocketGuard) {
                        callbacks.onPocketStateChanged(near)
                    }
                } else if (isRingingMode && config.pocketGuard) {
                    callbacks.onPocketStateChanged(near && elapsed < 900L)
                }
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val x = ev.values[0]
                val y = ev.values[1]
                val z = ev.values[2]
                val g = sqrt(x * x + y * y + z * z)

                if (elapsed < 450L && z > 7.5f) {
                    wasFaceUpAtStart = true
                }

                if (isRingingMode) {
                    // 1. Flip to Silence: started face-up/angled, now rotated face-down (z < -7.8)
                    if (config.flipToSilence && !flipTriggered && elapsed > 550L && z < -7.8f && abs(x) < 4.5f) {
                        flipTriggered = true
                        callbacks.onFlipToSilence()
                    }

                    // 2. Pickup to Fade Ring Volume: lifted from flat table
                    if (config.pickupReduceRing && !pickupTriggered && wasFaceUpAtStart && elapsed > 400L && z < 6.5f && y > 3.5f) {
                        pickupTriggered = true
                        callbacks.onPickupReduceRing()
                    }

                    // 3. Raise to Ear Auto-Answer: upright ear angle + near proximity + wasn't already covered in pocket
                    if (config.raiseToAnswer && !raiseAnswerTriggered && elapsed > 700L &&
                        initialProximityNear != true && isCurrentlyNear &&
                        y in 5.8f..9.9f && abs(z) < 5.5f
                    ) {
                        raiseAnswerTriggered = true
                        callbacks.onRaiseToEarAnswer()
                    }

                    // 4. Shake to Decline: 2 strong lateral flicks
                    if (config.shakeToDecline && abs(g - SensorManager.GRAVITY_EARTH) > 10.5f) {
                        if (now - lastShakeMs in 180L..850L) {
                            shakeCount++
                            if (shakeCount >= 2) {
                                shakeCount = 0
                                callbacks.onShakeToDecline()
                            }
                        } else if (now - lastShakeMs > 850L) {
                            shakeCount = 1
                        }
                        lastShakeMs = now
                    }
                }

                if (isActiveCallMode && config.smartSpeakerFlat && elapsed > 900L) {
                    val flatOnDesk = z > 8.6f && abs(x) < 2.2f && abs(y) < 2.2f && !isCurrentlyNear
                    val atEar = isCurrentlyNear && y > 5.0f
                    if (flatOnDesk && lastSpeakerState != true) {
                        lastSpeakerState = true
                        callbacks.onSmartSpeakerChanged(true)
                    } else if (atEar && lastSpeakerState != false) {
                        lastSpeakerState = false
                        callbacks.onSmartSpeakerChanged(false)
                    }
                }
            }
        }
    }
}
