package dev.thegreat.nearwake

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Boot and app updates drop PendingIntent scans; register again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) = Arm.arm(c)
}
