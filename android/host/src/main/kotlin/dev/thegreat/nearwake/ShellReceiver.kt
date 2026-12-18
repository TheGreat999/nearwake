package dev.thegreat.nearwake

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Admin commands, accepted from adb only (the receiver requires android.permission.DUMP).
 * Send secrets through `adb shell` stdin so they never appear in adbd's command-line log:
 *   echo "am broadcast -n dev.thegreat.nearwake/.ShellReceiver --es cmd key --ei sender 1 --es key <hex>" | adb shell
 * Commands: key (sender, key) | forget (sender) | arm | status
 */
class ShellReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val cmd = intent.getStringExtra("cmd")
        val keys = Keys(c)
        val sender = intent.getIntExtra("sender", 0)
        try {
            when (cmd) {
                "key" -> {
                    keys.setKey(sender, intent.getStringExtra("key"))
                    Log.i(Arm.TAG, "key stored for sender $sender")
                    Arm.arm(c)
                }
                "forget" -> {
                    keys.forget(sender)
                    Log.i(Arm.TAG, "sender $sender removed")
                }
                "arm" -> Arm.arm(c)
                "status" -> Log.i(Arm.TAG, "senders with keys: [${keys.senders()}]")
                else -> Log.w(Arm.TAG, "unknown cmd '$cmd'")
            }
        } catch (e: IllegalArgumentException) {
            Log.e(Arm.TAG, "cmd $cmd rejected: ${e.message}")
        }
    }
}
