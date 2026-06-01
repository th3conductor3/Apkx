package com.example.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2

class SensorTracker(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    // Target sensors
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val magneticField = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    // State flows
    private val _accelerometerData = MutableStateFlow(floatArrayOf(0f, 0f, 0f))
    val accelerometerData: StateFlow<FloatArray> = _accelerometerData.asStateFlow()

    private val _gyroscopeData = MutableStateFlow(floatArrayOf(0f, 0f, 0f))
    val gyroscopeData: StateFlow<FloatArray> = _gyroscopeData.asStateFlow()

    private val _lightIntensity = MutableStateFlow(0f)
    val lightIntensity: StateFlow<Float> = _lightIntensity.asStateFlow()

    private val _proximityDistance = MutableStateFlow(-1f)
    val proximityDistance: StateFlow<Float> = _proximityDistance.asStateFlow()

    private val _compassHeading = MutableStateFlow(0f)
    val compassHeading: StateFlow<Float> = _compassHeading.asStateFlow()

    // Internal sensor state for calculations
    private var gravityValues = FloatArray(3)
    private var geomagneticValues = FloatArray(3)
    private var hasGravity = false
    private var hasGeomagnetic = false

    // Check availability
    val availableSensors: List<String> by lazy {
        val list = mutableListOf<String>()
        if (accelerometer != null) list.add("Accelerometer")
        if (gyroscope != null) list.add("Gyroscope")
        if (lightSensor != null) list.add("Light Sensor")
        if (proximitySensor != null) list.add("Proximity Sensor")
        if (magneticField != null) list.add("Magnetometer")
        list
    }

    fun startTracking() {
        accelerometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        gyroscope?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        lightSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        proximitySensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        magneticField?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stopTracking() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return

        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                _accelerometerData.value = event.values.clone()
                gravityValues = event.values.clone()
                hasGravity = true
                updateCompass()
            }
            Sensor.TYPE_GYROSCOPE -> {
                _gyroscopeData.value = event.values.clone()
            }
            Sensor.TYPE_LIGHT -> {
                _lightIntensity.value = event.values[0]
            }
            Sensor.TYPE_PROXIMITY -> {
                _proximityDistance.value = event.values[0]
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                geomagneticValues = event.values.clone()
                hasGeomagnetic = true
                updateCompass()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Not used
    }

    private fun updateCompass() {
        if (hasGravity && hasGeomagnetic) {
            val r = FloatArray(9)
            val i = FloatArray(9)
            if (SensorManager.getRotationMatrix(r, i, gravityValues, geomagneticValues)) {
                val orientation = FloatArray(3)
                SensorManager.getOrientation(r, orientation)
                
                // azimuth is orientation[0] (measured in radians, -pi to pi, 0 is north, pi/2 is east)
                var azimuth = Math.toDegrees(orientation[0].toDouble()).toFloat()
                if (azimuth < 0) {
                    azimuth += 360f
                }
                _compassHeading.value = azimuth
            }
        }
    }
}
