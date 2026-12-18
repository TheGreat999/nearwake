package dev.thegreat.nearwake

import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertisingSet
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters
import android.content.Context
import android.util.Log

/**
 * Sends one response as a new advertising set (spec §5). The Bluetooth stack ends the set by itself after
 * [RESPONSE_MS], so no app process or service has to stay alive for the response to finish.
 */
object Responder {
    const val RESPONSE_MS = 6_000

    /** Starts the advert; [done] runs once the stack has accepted (or refused) it. */
    fun send(c: Context, payload: ByteArray, done: () -> Unit) {
        val adv = c.getSystemService(BluetoothManager::class.java).adapter?.bluetoothLeAdvertiser
        if (adv == null) {
            Log.w(Arm.TAG, "no advertiser (Bluetooth off?); response not sent")
            done()
            return
        }
        val params = AdvertisingSetParameters.Builder()
            .setLegacyMode(true).setConnectable(false).setScannable(false)
            .setInterval(AdvertisingSetParameters.INTERVAL_LOW) // 100 ms
            .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH).build()
        val data = AdvertiseData.Builder().addManufacturerData(Proto.COMPANY_ID, payload).build()
        try {
            adv.startAdvertisingSet(params, data, null, null, null, RESPONSE_MS / 10, 0,
                object : AdvertisingSetCallback() {
                    override fun onAdvertisingSetStarted(set: AdvertisingSet?, txPower: Int, status: Int) {
                        if (status != ADVERTISE_SUCCESS) Log.w(Arm.TAG, "response advert failed, status $status")
                        done()
                    }
                })
        } catch (e: SecurityException) {
            Log.e(Arm.TAG, "BLUETOOTH_ADVERTISE not granted", e)
            done()
        }
    }
}
