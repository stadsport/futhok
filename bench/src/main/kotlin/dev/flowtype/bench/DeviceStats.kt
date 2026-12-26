package dev.flowtype.bench

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import org.json.JSONObject
import java.io.File

object DeviceStats {
    /** Peak resident memory of this process, in MB. Each run starts in a fresh process. */
    fun peakRssMb(): Double = statusKb("VmHWM") / 1024.0

    fun currentRssMb(): Double = statusKb("VmRSS") / 1024.0

    /** GPU and other graphics memory attributed to this process, in MB. */
    fun graphicsMb(): Double {
        val info = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        return (info.getMemoryStat("summary.graphics")?.toDoubleOrNull() ?: 0.0) / 1024.0
    }

    fun thermal(context: Context): JSONObject {
        val power = context.getSystemService(PowerManager::class.java)
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return JSONObject()
            .put("status", power.currentThermalStatus)
            .put("headroom10s", power.getThermalHeadroom(10).toDouble())
            .put("batteryC", (battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0)
            .put("batteryPct", battery?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100) })
            .put("charging", (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0)
    }

    fun device(): JSONObject = JSONObject()
        .put("model", Build.MODEL)
        .put("soc", Build.SOC_MODEL)
        .put("android", Build.VERSION.RELEASE)
        .put("sdk", Build.VERSION.SDK_INT)

    private fun statusKb(field: String): Long =
        File("/proc/self/status").readLines().first { it.startsWith("$field:") }
            .split(Regex("\\s+"))[1].toLong()
}
