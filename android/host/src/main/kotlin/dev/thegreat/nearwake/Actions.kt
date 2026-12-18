package dev.thegreat.nearwake

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.telephony.TelephonyManager

/**
 * Action registry (spec §6). To add an action: write a function matching [Action] and register it in
 * [REGISTRY] under an id in 0x80–0xFF (application-defined). See docs/extending.md.
 */
object Actions {
    /** Result of an action: a spec §5 status and 4 bytes of action-defined data. */
    class Result(val status: Int, val data: ByteArray) {
        companion object {
            fun ok(data: ByteArray) = Result(Proto.STATUS_OK, data)
            fun failed(code: Int) = Result(Proto.STATUS_FAILED, byteArrayOf(code.toByte(), 0, 0, 0))
        }
    }

    /**
     * Runs on the main thread inside a BroadcastReceiver (goAsync), so it must finish within a few seconds and
     * must not start activities. Longer work belongs in a foreground service (see docs/extending.md).
     */
    fun interface Action {
        fun run(c: Context, arg: Int): Result
    }

    const val PING = 0x00

    val REGISTRY: Map<Int, Action> = mapOf(
        PING to Action(::ping),
    )

    /** spec §6.1: battery, network type + signal level, flags. */
    fun ping(c: Context, @Suppress("UNUSED_PARAMETER") arg: Int): Result {
        val batt = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = batt?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val percent = c.getSystemService(BatteryManager::class.java)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val screenOn = c.getSystemService(PowerManager::class.java).isInteractive
        val flags = (if (charging) 1 else 0) or (if (screenOn) 2 else 0)
        return Result.ok(byteArrayOf(percent.toByte(), network(c).toByte(), flags.toByte(), 0))
    }

    private fun network(c: Context): Int {
        val t = c.getSystemService(TelephonyManager::class.java)
        val type = try {
            when (t.dataNetworkType) {
                TelephonyManager.NETWORK_TYPE_NR -> 5
                TelephonyManager.NETWORK_TYPE_LTE, TelephonyManager.NETWORK_TYPE_IWLAN -> 4
                TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_HSDPA,
                TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_HSPA,
                TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_TD_SCDMA -> 3
                TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE,
                TelephonyManager.NETWORK_TYPE_GSM -> 2
                else -> 0
            }
        } catch (e: SecurityException) { // READ_PHONE_STATE not granted: report "unknown"
            0
        }
        val level = t.signalStrength?.level?.coerceAtMost(4) ?: 0
        return (type shl 4) or level
    }
}
