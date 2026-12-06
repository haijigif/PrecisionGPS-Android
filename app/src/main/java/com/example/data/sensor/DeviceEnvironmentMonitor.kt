package com.example.data.sensor

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationManager
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.LocationSettingsStatusCodes
import com.google.android.gms.location.Priority
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

data class DeviceEnvironmentSnapshot(
    val isCharging: Int? = null,
    val batteryTempC: Float? = null,
    val screenOn: Int? = null,
    val accelStd: Float? = null,
    val googleLocationAccuracyOn: Int? = null
)

/**
 * 端末の充電状態・バッテリー温度・画面点灯状態・直近2秒間の加速度ノルム標準偏差・
 * および「Google 位置情報の精度」推定オン/オフ状態を安全に取得するモニター。
 */
class DeviceEnvironmentMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val lock = Any()
    private val accelWindow = ArrayDeque<Pair<Long, Float>>()
    private var started = false

    @Volatile
    private var cachedLocationAccuracyOn: Int? = null

    @Volatile
    private var lastLocationAccuracyPollMs: Long = 0L
    private val locationAccuracyCheckInFlight = AtomicBoolean(false)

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
        refreshLocationAccuracyAsync(force = true)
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

    fun refreshLocationAccuracyAsync(force: Boolean = false, onResult: ((Int?) -> Unit)? = null) {
        val nowMs = SystemClock.elapsedRealtime()
        if (!force && (nowMs - lastLocationAccuracyPollMs) < LOCATION_ACCURACY_POLL_MS) {
            onResult?.invoke(cachedLocationAccuracyOn)
            return
        }
        if (!locationAccuracyCheckInFlight.compareAndSet(false, true)) {
            onResult?.invoke(cachedLocationAccuracyOn)
            return
        }
        lastLocationAccuracyPollMs = nowMs

        queryGoogleLocationAccuracyAsync(appContext, locationManager) { detected ->
            cachedLocationAccuracyOn = detected
            locationAccuracyCheckInFlight.set(false)
            onResult?.invoke(detected)
        }
    }

    fun snapshot(): DeviceEnvironmentSnapshot {
        // Periodically refresh Location Accuracy without blocking the calling thread
        refreshLocationAccuracyAsync(force = false)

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
        val locationAccuracyOn = cachedLocationAccuracyOn ?: queryNetworkProviderFallback(locationManager)

        return DeviceEnvironmentSnapshot(
            isCharging = isCharging,
            batteryTempC = batteryTempC,
            screenOn = screenOn,
            accelStd = accelStd,
            googleLocationAccuracyOn = locationAccuracyOn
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
        private const val LOCATION_ACCURACY_POLL_MS = 5_000L

        /**
         * Google Play Services の SettingsClient と NETWORK_PROVIDER から
         * 「Google 位置情報の精度」が有効か (1=ON, 0=OFF, null=不明) を非同期判定する。
         */
        fun queryGoogleLocationAccuracyAsync(
            context: Context,
            locationManager: LocationManager? = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager,
            onResult: (Int?) -> Unit
        ) {
            runCatching {
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L).build()
                val settingsRequest = LocationSettingsRequest.Builder()
                    .addLocationRequest(request)
                    .setAlwaysShow(false)
                    .build()
                val client = LocationServices.getSettingsClient(context.applicationContext)
                client.checkLocationSettings(settingsRequest)
                    .addOnSuccessListener { response ->
                        val states = response.locationSettingsStates
                        val detected = when {
                            states != null -> if (states.isNetworkLocationUsable) 1 else 0
                            else -> queryNetworkProviderFallback(locationManager)
                        }
                        onResult(detected)
                    }
                    .addOnFailureListener { ex ->
                        val gpsOn = runCatching {
                            locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
                        }.getOrDefault(false)
                        val apiEx = ex as? ApiException
                        val detected = if (
                            apiEx?.statusCode == LocationSettingsStatusCodes.RESOLUTION_REQUIRED && gpsOn
                        ) {
                            // GPS is enabled yet HIGH_ACCURACY requires user resolution -> Location Accuracy is OFF
                            0
                        } else {
                            queryNetworkProviderFallback(locationManager)
                        }
                        onResult(detected)
                    }
            }.onFailure {
                onResult(queryNetworkProviderFallback(locationManager))
            }
        }

        fun queryNetworkProviderFallback(locationManager: LocationManager?): Int? {
            if (locationManager == null) return null
            return runCatching {
                if (locationManager.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                    if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) 1 else 0
                } else {
                    null
                }
            }.getOrNull()
        }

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
