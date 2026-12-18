# Extending NearWake

## Add an action (host)
1. Pick an id in `0x80–0xFF` (application-defined, spec §6). `0x01–0x7F` are reserved for the spec.
2. Implement it in `android/host/src/main/kotlin/dev/thegreat/nearwake/Actions.kt` and register it:
   ```kotlin
   const val RING = 0x80

   val REGISTRY: Map<Int, Action> = mapOf(
       PING to Action(::ping),
       RING to Action { c, arg ->
           // must finish within a few seconds, main thread, no activities
           // ... start a sound, post a notification, etc.
           Result.ok(ByteArray(4))                 // or Result.failed(code)
       },
   )
   ```
3. Add any permission it needs to the manifest and document the action (id, arg, data) in this file or
   a new section of the spec if it should become standard.
4. Call it: `python3 clients/linux/nearwake.py send 0x80 --arg 1`.

**Rules for actions**
- They run inside `WakeReceiver` with `goAsync()` (≈ 8 s budget here). Long or ongoing work: start a foreground
  service from the action — on Android 12+ that needs battery "Unrestricted" or a CompanionDeviceManager
  association ([platform-findings.md](platform-findings.md)).
- For long work return `STATUS_ACCEPTED` now and send the final status later with `Responder.send(...)`
  (encode with `Proto.encodeResponse`), within the sender's 15 s wait. *Not exercised yet: keep the process
  alive (foreground service) until the final response is handed to the stack.*
- Restrict sensitive actions to specific sender ids; ask the user to confirm high-impact ones
  ([security.md](security.md)).

## Write a new sender (any platform)
You need: HMAC-SHA256, the ability to send a legacy non-connectable advert with manufacturer data, and
(optionally) to scan for the response.
1. Implement `encode_request` / `decode_response` from [the spec](../spec/nearwake-v1.md) §4–5.
2. Pass [test-vectors.json](../spec/test-vectors.json) byte for byte.
3. Advertise company `0xFFFF` + the 18-byte request at 100 ms for up to 15 s; stop on a final response.
4. Use a counter that always increases (Unix seconds is simplest).

Platform notes: Android senders use `BluetoothLeAdvertiser.startAdvertisingSet` (legacy mode, interval
`INTERVAL_LOW`); microcontrollers (ESP32, nRF52) can advertise directly and need only the request side.

## Change the protocol
Wire-format changes need a new version number (spec header nibble), updated test vectors, and both
implementations updated together. Never change v1 bytes in place.
