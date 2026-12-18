package dev.thegreat.nearwake

import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Delivered by the Bluetooth stack when the hardware filter matches (the app may have been dead).
 * Implements the host rules of spec §4 and answers through [Responder], all inside goAsync().
 */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val err = intent.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE, -1)
        if (err != -1) {
            Log.w(Arm.TAG, "scan error $err, re-arming")
            Arm.arm(c)
            return
        }
        val results = intent.getParcelableArrayListExtra(
            BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, ScanResult::class.java) ?: return

        val keys = Keys(c)
        val responses = mutableListOf<ByteArray>()
        for (r in results) {
            val d = r.scanRecord?.getManufacturerSpecificData(Proto.COMPANY_ID)
            val req = Proto.parseRequest(d, keys) ?: continue                // forged or not ours
            if (!keys.acceptCounter(req.sender, req.counter)) continue      // replay or duplicate
            val action = Actions.REGISTRY[req.action]
            val res = try {
                action?.run(c, req.arg) ?: Actions.Result(Proto.STATUS_UNSUPPORTED, ByteArray(4))
            } catch (e: RuntimeException) {
                Log.e(Arm.TAG, "action ${req.action} crashed", e)
                Actions.Result.failed(255)
            }
            Log.i(Arm.TAG, "sender ${req.sender} action ${req.action} -> status ${res.status}")
            val key = keys.key(req.sender) ?: continue
            responses += Proto.encodeResponse(key, req, res.status, res.data)
        }
        if (responses.isEmpty()) return

        // Keep the process alive only until the stack has taken over the response adverts.
        val pending = goAsync()
        val finished = AtomicBoolean()
        val finish = { if (finished.compareAndSet(false, true)) pending.finish() }
        Handler(Looper.getMainLooper()).postDelayed(finish, MAX_ASYNC_MS)
        val left = AtomicInteger(responses.size)
        responses.forEach { Responder.send(c, it) { if (left.decrementAndGet() == 0) finish() } }
    }

    private companion object {
        const val MAX_ASYNC_MS = 8_000L
    }
}
