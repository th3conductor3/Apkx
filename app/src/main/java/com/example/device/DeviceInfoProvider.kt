package com.example.device

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.DisplayMetrics
import android.view.WindowManager
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

@JsonSerializable // Just for reference
data class DeviceDiagnostics(
    val brand: String,
    val model: String,
    val manufacturer: String,
    val board: String,
    val hardware: String,
    val androidVersion: String,
    val sdkInt: Int,
    val batteryPct: Int,
    val isCharging: Boolean,
    val totalStorageGb: Double,
    val freeStorageGb: Double,
    val usedStorageGb: Double,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val screenDensityDpi: Int,
    val locationLat: Double?,
    val locationLon: Double?,
    val cpuAbis: String
)

class DeviceInfoProvider(private val context: Context) {

    private val _locationFlow = MutableStateFlow<Pair<Double, Double>?>(null)
    val locationFlow: StateFlow<Pair<Double, Double>?> = _locationFlow.asStateFlow()

    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

    fun getDiagnostics(): DeviceDiagnostics {
        val totalStorage = getTotalInternalStorageBytes()
        val freeStorage = getAvailableInternalStorageBytes()
        val usedStorage = totalStorage - freeStorage

        val displayMetrics = DisplayMetrics()
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager.defaultDisplay.getRealMetrics(displayMetrics)

        val batteryStatus: Intent? = context.registerReceiver(
            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val level: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale) else -1

        val status: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL

        val location = _locationFlow.value

        return DeviceDiagnostics(
            brand = Build.BRAND,
            model = Build.MODEL,
            manufacturer = Build.MANUFACTURER,
            board = Build.BOARD,
            hardware = Build.HARDWARE,
            androidVersion = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            batteryPct = batteryPct,
            isCharging = isCharging,
            totalStorageGb = bytesToGb(totalStorage),
            freeStorageGb = bytesToGb(freeStorage),
            usedStorageGb = bytesToGb(usedStorage),
            screenWidthPx = displayMetrics.widthPixels,
            screenHeightPx = displayMetrics.heightPixels,
            screenDensityDpi = displayMetrics.densityDpi,
            locationLat = location?.first,
            locationLon = location?.second,
            cpuAbis = Build.SUPPORTED_ABIS.joinToString(", ")
        )
    }

    @SuppressLint("MissingPermission")
    fun requestCurrentLocation() {
        try {
            fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
                if (location != null) {
                    _locationFlow.value = Pair(location.latitude, location.longitude)
                } else {
                    // Try getting from location manager as fallback
                    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                    val providerOutput = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) 
                        ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                    if (providerOutput != null) {
                        _locationFlow.value = Pair(providerOutput.latitude, providerOutput.longitude)
                    }
                }
            }
        } catch (e: SecurityException) {
            // Permission not granted yet
        } catch (e: Exception) {
            // Log or ignore
        }
    }

    private fun getTotalInternalStorageBytes(): Long {
        val path = Environment.getDataDirectory()
        val stat = StatFs(path.path)
        val blockSize = stat.blockSizeLong
        val totalBlocks = stat.blockCountLong
        return totalBlocks * blockSize
    }

    private fun getAvailableInternalStorageBytes(): Long {
        val path = Environment.getDataDirectory()
        val stat = StatFs(path.path)
        val blockSize = stat.blockSizeLong
        val availableBlocks = stat.availableBlocksLong
        return availableBlocks * blockSize
    }

    private fun bytesToGb(bytes: Long): Double {
        val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        return Math.round(gb * 100.0) / 100.0
    }
}

annotation class JsonSerializable
