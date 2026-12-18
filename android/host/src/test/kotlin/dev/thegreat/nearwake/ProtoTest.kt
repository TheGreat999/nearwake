package dev.thegreat.nearwake

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Checks Proto against spec/test-vectors.json (the same vectors the Python client uses). */
class ProtoTest {
    private val v = File("../../spec/test-vectors.json").readText() // Gradle runs tests in the module dir

    private fun field(vector: String, name: String): String =
        Regex("\"$vector\"\\s*:\\s*\\{[^}]*?\"$name\"\\s*:\\s*\"?([0-9a-f]+)\"?").find(v)?.groupValues?.get(1)
            ?: throw AssertionError("$vector.$name missing")

    private val key = Keys.fromHex(Regex("\"key\"\\s*:\\s*\"([0-9a-f]+)\"").find(v)!!.groupValues[1])
    private val lookup = Proto.KeyLookup { s -> if (s == 1 || s == 2) key else null }

    @Test
    fun parsesRequestVectors() {
        for (name in listOf("request_ping", "request_app_action")) {
            val r = Proto.parseRequest(Keys.fromHex(field(name, "hex")), lookup)
            assertNotNull(name, r)
            assertEquals(name, field(name, "sender").toInt(), r!!.sender)
            assertEquals(name, field(name, "action").toInt(), r.action)
            assertEquals(name, field(name, "arg").toInt(), r.arg)
            assertEquals(name, field(name, "counter").toLong(), r.counter)
        }
    }

    @Test
    fun encodesResponseVectors() {
        for (name in listOf("response_ping_ok", "response_unsupported")) {
            val r = Proto.Request(field(name, "sender").toInt(), field(name, "action").toInt(), 0,
                field(name, "counter").toLong())
            val got = Proto.encodeResponse(key, r, field(name, "status").toInt(), Keys.fromHex(field(name, "data")))
            assertArrayEquals(name, Keys.fromHex(field(name, "hex")), got)
        }
    }

    @Test
    fun rejectsForgedOrUnknown() {
        val d = Keys.fromHex(field("request_ping", "hex"))
        assertNull("wrong key", Proto.parseRequest(d) { ByteArray(32) })
        assertNull("unknown sender", Proto.parseRequest(d) { null })
        d[5] = (d[5].toInt() xor 1).toByte()
        assertNull("tampered arg", Proto.parseRequest(d, lookup))
    }
}
