package com.example.data.sensor

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import java.util.ArrayDeque
import kotlin.math.sqrt

data class DeviceEnvironmentSnapshot(
    val isCharging: Int? = null,
    val batteryTempC: Float? = null,
    val screenOn: Int? = null,
    val accelStd: Float? = null,
)

/**
 * 端末の充電状態・バッテリー温度・画面点灯状態・直近2秒間の加速度ノルム標準偏差を
 * 権限不要の標準Android APIから安全に取得するモニター。
 */
class DeviceEnvironmentMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val lock = Any()
    private val accelWindow = ArrayDeque<Pair<Long, Float>>()
    private var started = false

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.sensor.type != Sensor.TYPE_ACCELEROMETER || event.values.size < 3) return
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]
            val magnitude = sqrt(x * x + y * y + z * z)
            if (!magnitude.isFinite()) return

            val nowMs = SystemClock.elapsedRealtime()
            synchronized(lock) {
                accelWindow.addLast(nowMs to magnitude)
                pruneWindowLocked(nowMs)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start() {
        if (started) return
        started = true
        val sensor = accelerometer ?: return
        runCatching {
            sensorManager?.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching {
            sensorManager?.unregisterListener(sensorListener)
        }
        synchronized(lock) {
            accelWindow.clear()
        }
    }

    fun snapshot(): DeviceEnvironmentSnapshot {
        val batteryIntent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val isCharging = batteryIntent?.let { intent ->
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL ||
                plugged != 0
            if (charging) 1 else 0
        }

        val batteryTempC = batteryIntent?.let { intent ->
            val rawTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            if (rawTenths > -500 && rawTenths != Int.MIN_VALUE) rawTenths / 10f else null
        }

        val screenOn = runCatching {
            powerManager?.let { if (it.isInteractive) 1 else 0 }
        }.getOrNull()

        val nowMs = SystemClock.elapsedRealtime()
        val accelSamples = synchronized(lock) {
            pruneWindowLocked(nowMs)
            accelWindow.map { it.second }
        }
        val accelStd = computeStdDev(accelSamples)

        return DeviceEnvironmentSnapshot(
            isCharging = isCharging,
            batteryTempC = batteryTempC,
            screenOn = screenOn,
            accelStd = accelStd,
        )
    }

    private fun pruneWindowLocked(nowMs: Long) {
        val cutoff = nowMs - ACCEL_WINDOW_MS
        while (accelWindow.isNotEmpty() && accelWindow.first().first < cutoff) {
            accelWindow.removeFirst()
        }
        while (accelWindow.size > MAX_ACCEL_SAMPLES) {
            accelWindow.removeFirst()
        }
    }

    companion object {
        private const val ACCEL_WINDOW_MS = 2_000L
        private const val MAX_ACCEL_SAMPLES = 200

        /**
         * 加速度ノルム列の標準偏差（母標準偏差）を算出する純粋関数。
         * サンプルが2件未満の場合は null を返す。
         */
        fun computeStdDev(values: List<Float>): Float? {
            if (values.size < 2) return null
            var sum = 0.0
            for (v in values) {
                if (!v.isFinite()) return null
                sum += v
            }
            val mean = sum / values.size
            var sqSum = 0.0
            for (v in values) {
                val diff = v - mean
                sqSum += diff * diff
            }
            val std = sqrt(sqSum / values.size).toFloat()
            return if (std.isFinite()) std else null
        }
    }
}
