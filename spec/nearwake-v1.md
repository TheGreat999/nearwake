# NearWake Protocol, version 1

Status: draft, implemented by `android/host` and `clients/linux`.
The key words MUST, MUST NOT, SHOULD and MAY are used as in RFC 2119.

## 1. Purpose

NearWake lets a trusted nearby device (a **sender**: laptop, tablet, microcontroller) ask a sleeping phone
(the **host**) to perform an **action**, and get a signed answer back. It runs over Bluetooth Low Energy (BLE)
advertisements only:

- no connection, pairing dialog, shared network or internet is needed;
- the host runs **no process while idle**: its Bluetooth controller filters adverts in hardware and wakes the
  host app only for NearWake requests;
- every request and response is authenticated with a per-sender key and protected against replay.

## 2. Transport

- Every message is one **legacy, non-connectable, non-scannable** BLE advertisement.
- The message is carried in the advertising data as **Manufacturer Specific Data** (AD type `0xFF`) with
  company identifier **`0xFFFF`** (the Bluetooth SIG value reserved for testing), little-endian on air as usual.
- The *payload* below is the manufacturer data that follows the company identifier.
- Multi-byte integers in the payload are **big-endian**.
- The legacy advert limit (31 bytes) leaves 27 bytes for the payload; both messages fit.

## 3. Common header

| Offset | Size | Field | Value |
|---|---|---|---|
| 0 | 2 | magic | `0x4E 0x57` (ASCII `NW`) |
| 2 | 1 | version / kind | high nibble = version (`1`), low nibble = kind (`1` request, `2` response) |
| 3 | 1 | sender id | `1`–`254` (`0` and `255` reserved) |
| 4 | 1 | action | see §6 |

## 4. Request (sender → host), 18 bytes

| Offset | Size | Field |
|---|---|---|
| 0 | 5 | header, kind = `1` |
| 5 | 1 | arg — action argument (`0` if unused) |
| 6 | 4 | counter — uint32 |
| 10 | 8 | tag = first 8 bytes of HMAC-SHA256(K_sender, payload bytes 0–9) |

Sender rules:
- The counter MUST be strictly greater than any counter this sender used before with this key.
  Senders SHOULD use the current Unix time in seconds, which needs no stored state
  (consequence: at most one request per second per sender).
- The sender SHOULD advertise every 100 ms until it receives a final response (§5) or 15 s pass.

Host rules — the host MUST, in this order:
1. drop the advert unless magic, version and kind match;
2. drop it unless it has a key for `sender id` and the tag verifies (constant-time comparison);
3. drop it unless `counter` is greater than the last counter it accepted from this sender, then store
   `counter` as the new last counter (persistently);
4. run the action and send a response.

A dropped request MUST NOT produce any response. Duplicate copies of an accepted request (the sender repeats its
advert) are dropped by rule 3.

## 5. Response (host → sender), 22 bytes

| Offset | Size | Field |
|---|---|---|
| 0 | 5 | header, kind = `2`; sender id and action copied from the request |
| 5 | 1 | status (below) |
| 6 | 4 | counter — copied from the request |
| 10 | 4 | data — action-defined, zero if unused |
| 14 | 8 | tag = first 8 bytes of HMAC-SHA256(K_sender, payload bytes 0–13) |

| Status | Name | Final? | Meaning |
|---|---|---|---|
| 0 | ACCEPTED | no | request authenticated, action still running; another response follows |
| 1 | OK | yes | action succeeded |
| 2 | FAILED | yes | action failed; `data` MAY hold an action-defined error code |
| 3 | UNSUPPORTED | yes | the host does not implement this action |

- The host SHOULD advertise each response for about 6 s at a 100 ms interval.
- Each response SHOULD be sent as a **new advertising set** (new random address) rather than by changing the data
  of a running set: some scanners (BlueZ) did not report in-place data changes in testing.
- The sender MUST verify the tag, sender id, action and counter before trusting a response.

## 6. Actions

| Range | Use |
|---|---|
| `0x00` | PING (mandatory) |
| `0x01`–`0x7F` | reserved for future standard actions |
| `0x80`–`0xFF` | application-defined |

### 6.1 PING (`0x00`)
Host status. `arg` is ignored. Response status OK, `data`:

| Byte | Meaning |
|---|---|
| 0 | battery percent (0–100) |
| 1 | high nibble: mobile network type (0 none/unknown, 2 = 2G, 3 = 3G, 4 = 4G, 5 = 5G); low nibble: signal level 0–4 |
| 2 | flags: bit 0 charging, bit 1 screen interactive |
| 3 | reserved, 0 |

## 7. Keys

- Each sender has its own 32-byte random key `K_sender`, shared only with the host. Hosts MUST NOT share one key
  between senders (so a sender can be revoked alone).
- Keys are provisioned out of band (for example over adb). Neither keys nor tags may be logged.
- Rotating a key MUST reset the host's stored counter for that sender.

## 8. Host wake filter

Hosts SHOULD register a hardware-offloaded scan filter on manufacturer data `0xFFFF` with prefix
`4E 57 11` and mask `FF FF FF`, so the controller wakes the host only for version-1 requests (not for responses
from other hosts).

## 9. Test vectors

`test-vectors.json` in this directory. Every implementation MUST reproduce them byte for byte.
