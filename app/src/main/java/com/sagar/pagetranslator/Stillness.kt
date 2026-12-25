package com.sagar.pagetranslator

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlin.math.sqrt

/**
 * Decides when to shoot after a tap: the tap itself shakes the glasses, so wait [MIN_WAIT_MS], then
 * for the head to be still for [HOLD_MS], but never longer than [MAX_WAIT_MS].
 */
class StillnessGate {
    private var movedAt = 0L

    /** [turnRate] in rad/s, [sinceTap] in ms. */
    fun onMotion(turnRate: Float, sinceTap: Long) {
        if (turnRate > STILL_RAD_PER_S) movedAt = sinceTap
    }

    fun ready(sinceTap: Long): Boolean =
        sinceTap >= MAX_WAIT_MS || (sinceTap >= MIN_WAIT_MS && sinceTap - movedAt >= HOLD_MS)

    companion object {
        const val MIN_WAIT_MS = 1000L
        const val MAX_WAIT_MS = 3000L
        const val HOLD_MS = 400L
        /** Estimate, to be tuned on the glasses: about 5 px of blur in a 12 MP photo at 1/30 s. */
        const val STILL_RAD_PER_S = 0.05f
    }
}

/** Waits for a still head and returns how long that took and the last turn rate, for the page record. */
suspend fun awaitStill(context: Context): String {
    val sensors = context.getSystemService(SensorManager::class.java)
    val gyro = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    val gate = StillnessGate()
    val tap = SystemClock.elapsedRealtime()
    fun sinceTap() = SystemClock.elapsedRealtime() - tap
    var rate = 0f
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val (x, y, z) = event.values
            rate = sqrt(x * x + y * y + z * z)
            gate.onMotion(rate, sinceTap())
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    if (gyro != null) sensors.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME)
    try {
        while (!gate.ready(sinceTap())) delay(20)
    } finally {
        sensors.unregisterListener(listener)
    }
    return if (gyro == null) "waited ${sinceTap()} ms, no gyroscope" else "waited ${sinceTap()} ms, turning at $rate rad/s"
}
