package dev.thegreat.nearwake

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Registers the wake scan: a PendingIntent scan owned by the Bluetooth stack, filtered in the controller
 * (spec §8), so the app needs no running process while idle.
 */
object Arm {
    const val TAG = "NearWake"
    private const val REARM_JOB_ID = 1
    private const val REARM_PERIOD_MS = 6 * 60 * 60 * 1000L

    // Mutable: the Bluetooth stack fills in the scan results.
    private fun wakeIntent(c: Context) = PendingIntent.getBroadcast(c, 1, Intent(c, WakeReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)

    fun arm(c: Context) {
        scheduleRearm(c)
        val scanner = c.getSystemService(BluetoothManager::class.java).adapter?.bluetoothLeScanner
        if (scanner == null) {
            Log.w(TAG, "Bluetooth is off; the periodic re-arm job will retry")
            return
        }
        val filter = ScanFilter.Builder()
            .setManufacturerData(Proto.COMPANY_ID, Proto.WAKE_FILTER, Proto.WAKE_FILTER_MASK).build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES) // duplicates are dropped by the counter
            .build()
        try {
            scanner.stopScan(wakeIntent(c))
            val rc = scanner.startScan(listOf(filter), settings, wakeIntent(c))
            Log.i(TAG, if (rc == 0) "armed" else "arming failed, code $rc")
        } catch (e: SecurityException) {
            Log.e(TAG, "BLUETOOTH_SCAN not granted", e)
        }
    }

    /** Safety net: scan registrations can be dropped (e.g. Bluetooth toggled off and on). */
    private fun scheduleRearm(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java)
        if (js.getPendingJob(REARM_JOB_ID) != null) return
        js.schedule(JobInfo.Builder(REARM_JOB_ID, ComponentName(c, RearmJob::class.java))
            .setPeriodic(REARM_PERIOD_MS).setPersisted(true).build())
    }
}
