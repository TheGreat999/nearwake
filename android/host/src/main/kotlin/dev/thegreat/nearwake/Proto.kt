package dev.thegreat.nearwake

import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** NearWake v1 wire format (spec/nearwake-v1.md). Pure functions; covered by ProtoTest. */
object Proto {
    const val COMPANY_ID = 0xFFFF
    const val VERSION = 1
    const val KIND_REQUEST = 1
    const val KIND_RESPONSE = 2
    const val REQUEST_LEN = 18
    const val RESPONSE_LEN = 22
    const val TAG_LEN = 8

    const val STATUS_ACCEPTED = 0
    const val STATUS_OK = 1
    const val STATUS_FAILED = 2
    const val STATUS_UNSUPPORTED = 3

    /** Hardware scan filter: magic "NW" + version 1 + kind request (spec §8). */
    val WAKE_FILTER = byteArrayOf('N'.code.toByte(), 'W'.code.toByte(), ((VERSION shl 4) or KIND_REQUEST).toByte())
    val WAKE_FILTER_MASK = byteArrayOf(0xff.toByte(), 0xff.toByte(), 0xff.toByte())

    data class Request(val sender: Int, val action: Int, val arg: Int, val counter: Long)

    /** Looks up a sender's key to verify the tag; null if the sender is unknown. */
    fun interface KeyLookup {
        fun key(sender: Int): ByteArray?
    }

    fun tag(key: ByteArray, data: ByteArray, len: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        mac.update(data, 0, len)
        return mac.doFinal().copyOf(TAG_LEN)
    }

    /** Steps 1–2 of spec §4 host rules. Returns null for anything that is not an authentic v1 request. */
    fun parseRequest(d: ByteArray?, keys: KeyLookup): Request? {
        if (d == null || d.size != REQUEST_LEN || d[0] != 'N'.code.toByte() || d[1] != 'W'.code.toByte() ||
            (d[2].toInt() and 0xff) != ((VERSION shl 4) or KIND_REQUEST)
        ) return null
        val sender = d[3].toInt() and 0xff
        val key = keys.key(sender) ?: return null
        if (!MessageDigest.isEqual(tag(key, d, 10), d.copyOfRange(10, 18))) return null
        val counter = ByteBuffer.wrap(d, 6, 4).int.toLong() and 0xffffffffL
        return Request(sender, d[4].toInt() and 0xff, d[5].toInt() and 0xff, counter)
    }

    fun encodeResponse(key: ByteArray, r: Request, status: Int, data: ByteArray): ByteArray {
        require(data.size == 4) { "response data must be 4 bytes" }
        val out = ByteBuffer.allocate(RESPONSE_LEN)
            .put('N'.code.toByte()).put('W'.code.toByte()).put(((VERSION shl 4) or KIND_RESPONSE).toByte())
            .put(r.sender.toByte()).put(r.action.toByte()).put(status.toByte())
            .putInt(r.counter.toInt()).put(data)
            .array()
        tag(key, out, 14).copyInto(out, 14)
        return out
    }
}
