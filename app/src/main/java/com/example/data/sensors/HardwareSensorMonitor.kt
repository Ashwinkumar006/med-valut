package com.example.data.sensors

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import com.example.domain.model.EnvironmentSector
import com.example.domain.model.SensorMode
import com.example.domain.model.VaultStation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class HardwareChannel<T>(
    val available: Boolean = false,
    val label: String = "",
    val value: T? = null
)

data class LiveTelemetryState(
    val ambientTempC: HardwareChannel<Double> = HardwareChannel(label = "Ambient Air Temp"),
    val deviceThermalC: HardwareChannel<Double> = HardwareChannel(label = "Device Thermal Probe"),
    val pressureHpa: HardwareChannel<Double> = HardwareChannel(label = "Barometric Pressure"),
    val humidityPct: HardwareChannel<Double> = HardwareChannel(label = "Relative Humidity"),
    val lightLux: HardwareChannel<Double> = HardwareChannel(label = "Vault Light Exposure"),
    val liveGForce: HardwareChannel<Double> = HardwareChannel(label = "Live Shock / Accel"),
    val peakGForce: Double = 1.0,
    val magneticUt: HardwareChannel<Double> = HardwareChannel(label = "EM / Magnetic Flux"),
    val isNetworkConnected: Boolean = false,
    val sensorMode: SensorMode = SensorMode.HARDWARE_PARTIAL,
    val activeHardwareCount: Int = 0,
    val lastUpdatedMs: Long = System.currentTimeMillis()
) {
    fun effectiveTemperatureC(): Double =
        ambientTempC.value ?: deviceThermalC.value ?: 21.0

    fun effectivePressureHpa(): Double =
        pressureHpa.value ?: 1013.25

    fun effectiveHumidityPct(): Double =
        humidityPct.value ?: 45.0

    fun effectiveLightLux(): Double =
        lightLux.value ?: 0.0

    fun effectiveMagneticUt(): Double =
        magneticUt.value ?: 45.0
}

data class TelemetryEvaluation(
    val stabilityScore: Long,
    val excursionFlag: Boolean,
    val excursionReasons: List<String>
)

class HardwareSensorMonitor(context: Context) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val ambientTempSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_AMBIENT_TEMPERATURE)
    private val pressureSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
    private val humiditySensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_RELATIVE_HUMIDITY)
    private val lightSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magneticSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val _telemetry = MutableStateFlow(
        LiveTelemetryState(
            ambientTempC = HardwareChannel(available = ambientTempSensor != null, label = "Ambient Air Temp"),
            deviceThermalC = HardwareChannel(available = true, label = "Device Thermal Probe"),
            pressureHpa = HardwareChannel(available = pressureSensor != null, label = "Barometric Pressure"),
            humidityPct = HardwareChannel(available = humiditySensor != null, label = "Relative Humidity"),
            lightLux = HardwareChannel(available = lightSensor != null, label = "Vault Light Exposure"),
            liveGForce = HardwareChannel(available = accelSensor != null, label = "Live Shock / Accel"),
            magneticUt = HardwareChannel(available = magneticSensor != null, label = "EM / Magnetic Flux"),
            isNetworkConnected = checkCurrentNetwork(),
            sensorMode = computeMode(),
            activeHardwareCount = countAvailableSensors()
        )
    )
    val telemetry: StateFlow<LiveTelemetryState> = _telemetry.asStateFlow()

    private var registered = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val tenthsC = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?: Int.MIN_VALUE
            if (tenthsC != Int.MIN_VALUE) {
                val tempC = (tenthsC / 10.0 * 10.0).roundToInt() / 10.0
                _telemetry.update {
                    it.copy(
                        deviceThermalC = it.deviceThermalC.copy(available = true, value = tempC),
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _telemetry.update { it.copy(isNetworkConnected = checkCurrentNetwork()) }
        }

        override fun onLost(network: Network) {
            _telemetry.update { it.copy(isNetworkConnected = checkCurrentNetwork()) }
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val online = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            _telemetry.update { it.copy(isNetworkConnected = online) }
        }
    }

    fun start() {
        if (registered) return
        registered = true
        listOfNotNull(
            ambientTempSensor,
            pressureSensor,
            humiditySensor,
            lightSensor,
            accelSensor,
            magneticSensor
        ).forEach { sensor ->
            sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        val batteryIntent = appContext.registerReceiver(
            batteryReceiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        batteryReceiver.onReceive(appContext, batteryIntent)
        runCatching {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        }
    }

    fun stop() {
        if (!registered) return
        registered = false
        sensorManager.unregisterListener(this)
        runCatching { appContext.unregisterReceiver(batteryReceiver) }
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
    }

    fun resetPeakGForce() {
        _telemetry.update {
            it.copy(peakGForce = it.liveGForce.value ?: 1.0)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = System.currentTimeMillis()
        when (event.sensor.type) {
            Sensor.TYPE_AMBIENT_TEMPERATURE -> {
                val c = round1(event.values[0].toDouble())
                _telemetry.update {
                    it.copy(
                        ambientTempC = it.ambientTempC.copy(available = true, value = c),
                        lastUpdatedMs = now
                    )
                }
            }
            Sensor.TYPE_PRESSURE -> {
                val hpa = round1(event.values[0].toDouble())
                _telemetry.update {
                    it.copy(
                        pressureHpa = it.pressureHpa.copy(available = true, value = hpa),
                        lastUpdatedMs = now
                    )
                }
            }
            Sensor.TYPE_RELATIVE_HUMIDITY -> {
                val pct = round1(event.values[0].toDouble().coerceIn(0.0, 100.0))
                _telemetry.update {
                    it.copy(
                        humidityPct = it.humidityPct.copy(available = true, value = pct),
                        lastUpdatedMs = now
                    )
                }
            }
            Sensor.TYPE_LIGHT -> {
                val lux = round1(event.values[0].toDouble().coerceAtLeast(0.0))
                _telemetry.update {
                    it.copy(
                        lightLux = it.lightLux.copy(available = true, value = lux),
                        lastUpdatedMs = now
                    )
                }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val g = round2(sqrt((x * x + y * y + z * z).toDouble()) / SensorManager.GRAVITY_EARTH)
                _telemetry.update {
                    it.copy(
                        liveGForce = it.liveGForce.copy(available = true, value = g),
                        peakGForce = maxOf(it.peakGForce, g),
                        lastUpdatedMs = now
                    )
                }
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val ut = round1(sqrt((x * x + y * y + z * z).toDouble()))
                _telemetry.update {
                    it.copy(
                        magneticUt = it.magneticUt.copy(available = true, value = ut),
                        lastUpdatedMs = now
                    )
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun checkCurrentNetwork(): Boolean {
        val active = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun countAvailableSensors(): Int = listOfNotNull(
        ambientTempSensor,
        pressureSensor,
        humiditySensor,
        lightSensor,
        accelSensor,
        magneticSensor
    ).size + 1 // +1 for hardware battery thermal probe

    private fun computeMode(): SensorMode {
        val envSensors = listOfNotNull(ambientTempSensor, pressureSensor, humiditySensor).size
        return if (envSensors >= 2 && accelSensor != null) {
            SensorMode.HARDWARE_LIVE
        } else {
            SensorMode.HARDWARE_PARTIAL
        }
    }

    companion object {
        fun evaluateAgainstSector(
            state: LiveTelemetryState,
            sector: EnvironmentSector,
            station: VaultStation?
        ): TelemetryEvaluation {
            val minTemp = station?.minTempC ?: sector.defaultMinTempC
            val maxTemp = station?.maxTempC ?: sector.defaultMaxTempC
            val maxHum = station?.maxHumidityPct ?: sector.defaultMaxHumidityPct
            val maxG = station?.maxGForce ?: sector.defaultMaxGForce
            val minP = station?.minPressureHpa ?: sector.defaultMinPressureHpa
            val maxP = station?.maxPressureHpa ?: sector.defaultMaxPressureHpa

            val reasons = mutableListOf<String>()
            var score = 100

            val tempVal = state.ambientTempC.value ?: state.deviceThermalC.value
            if (tempVal != null) {
                if (tempVal < minTemp || tempVal > maxTemp) {
                    reasons += "Thermal excursion: ${tempVal}°C outside [${minTemp}..${maxTemp}°C]"
                    score -= 28
                }
            }

            state.humidityPct.value?.let { hum ->
                if (hum > maxHum) {
                    reasons += "Humidity breach: ${hum}% > ${maxHum}%"
                    score -= 20
                }
            }

            state.pressureHpa.value?.let { pres ->
                if (pres < minP || pres > maxP) {
                    reasons += "Pressure anomaly: $pres hPa outside [${minP}..${maxP}]"
                    score -= 22
                }
            }

            if (state.peakGForce > maxG) {
                reasons += "G-Force impact: ${state.peakGForce}G > ${maxG}G limit"
                score -= 25
            }

            state.lightLux.value?.let { lux ->
                if (lux > 1500.0) {
                    reasons += "High UV/Light exposure (${lux.toInt()} lx) inside storage bay"
                    score -= 10
                }
            }

            state.magneticUt.value?.let { ut ->
                if (sector == EnvironmentSector.NUCLEAR && ut > 180.0) {
                    reasons += "Elevated EM/magnetic flux ($ut µT)"
                    score -= 12
                }
            }

            return TelemetryEvaluation(
                stabilityScore = score.coerceIn(0, 100).toLong(),
                excursionFlag = reasons.isNotEmpty(),
                excursionReasons = reasons
            )
        }

        private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
        private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    }
}
