package dev.thegreat.nearwake

import android.content.Context

/** App-private store for per-sender keys and replay counters. Values are never logged. */
class Keys(c: Context) : Proto.KeyLookup {
    private val p = c.getSharedPreferences("nearwake", Context.MODE_PRIVATE)

    override fun key(sender: Int): ByteArray? = p.getString("key$sender", null)?.let(::fromHex)

    /** Stores a key and resets that sender's counter (spec §7). */
    fun setKey(sender: Int, hex: String?) {
        require(sender in 1..254) { "sender must be 1..254" }
        require(fromHex(hex).size == 32) { "key must be 32 bytes of hex" }
        p.edit().putString("key$sender", hex).remove("ctr$sender").commit()
    }

    fun forget(sender: Int) {
        p.edit().remove("key$sender").remove("ctr$sender").commit()
    }

    /** Spec §4 host rule 3: accept only counters above the last accepted one, then persist. */
    @Synchronized
    fun acceptCounter(sender: Int, counter: Long): Boolean {
        if (counter <= p.getLong("ctr$sender", -1)) return false
        p.edit().putLong("ctr$sender", counter).commit()
        return true
    }

    fun senders(): String = p.all.keys.filter { it.startsWith("key") }.joinToString(" ") { it.removePrefix("key") }

    companion object {
        fun fromHex(s: String?): ByteArray {
            require(s != null && s.length % 2 == 0) { "bad hex" }
            return ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
        }
    }
}
