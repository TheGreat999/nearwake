# Concepts

## The three ideas

**1. The phone does not listen — its Bluetooth chip does.**
Android lets an app hand a scan *filter* to the Bluetooth stack together with a `PendingIntent`. The chip compares
every advertisement it hears with the filter in hardware. Only when one matches does Android start the app and
deliver it. Until then the app has no process, no service and no wake-ups.

**2. Messages are advertisements, not connections.**
A request is a tiny broadcast (18 bytes) that the sender repeats for a few seconds. The answer is another
broadcast (22 bytes). No pairing, no GATT connection, no network.

**3. Everything is signed.**
Each sender shares a secret key with the phone. Requests and responses carry an HMAC tag, and a counter that must
always increase, so nobody can forge a request or replay an old one.

## Words used in these docs
| Term | Meaning |
|---|---|
| **Host** | The device that sleeps and performs actions (the Android phone). |
| **Sender** | A device that asks (laptop, tablet, microcontroller). Has a **sender id** 1–254 and its own key. |
| **Action** | What the sender asks for, one byte. `0x00` PING is built in; `0x80–0xFF` are yours. |
| **Request / Response** | The two message kinds, defined byte-for-byte in [the spec](../spec/nearwake-v1.md). |
| **Counter** | Increasing number in every request (senders use Unix seconds). Blocks replays. |
| **Tag** | First 8 bytes of HMAC-SHA256 over the message, keyed with the sender's key. |
| **Arming** | Registering the hardware-filtered scan on the host. |

## One request, step by step
1. You run `nearwake.py ping` on the laptop.
2. The laptop builds the request: `NW`, version/kind, sender id, action, arg, counter, tag — and advertises it
   every 100 ms.
3. The phone's Bluetooth chip sees the `NW` + version-1-request prefix match and wakes Android.
4. Android starts the host app's `WakeReceiver` (cold start, even if the app was killed).
5. The host checks the tag with that sender's key and that the counter is new, then runs the action.
6. The host advertises the signed response for 6 s; the Bluetooth stack stops it on its own.
7. The laptop, scanning, verifies the response and prints it. Done — typically 0.5–5 s, occasionally up to ~9 s with the screen off.

## What it costs
- **Phone, idle:** a low-duty hardware scan in the Bluetooth chip; no app process. No measured battery
  number yet (see [platform findings](platform-findings.md)).
- **Phone, per request:** one short app start plus a 6 s advert.
- **Sender:** advertising for a few seconds per request.

## What it is not
- Not a data channel: responses carry 4 bytes of data. Use it to *trigger* things.
- Not a long-range system: ordinary BLE range (a room or two).
- Not a way to gain privileges: actions run with the host app's normal Android permissions.
