<div align="center">

# NearWake

**Wake a sleeping Android phone from a nearby device, run an action on it, and get a signed answer.**<br>
Over Bluetooth Low Energy. No app running while idle. No pairing dialog. No Wi-Fi. No internet.

![Status](https://img.shields.io/badge/status-experimental-orange)
![Protocol](https://img.shields.io/badge/protocol-v1%20draft-blue)
![Android](https://img.shields.io/badge/Android-13%2B-3DDC84?logo=android&logoColor=white)
![Linux](https://img.shields.io/badge/Linux-BlueZ-FCC624?logo=linux&logoColor=black)
![Kotlin](https://img.shields.io/badge/Kotlin-host-7F52FF?logo=kotlin&logoColor=white)
![Python](https://img.shields.io/badge/Python-client-3776AB?logo=python&logoColor=white)
![License](https://img.shields.io/badge/license-Apache--2.0-green)

[Quick start](#quick-start) •
[How it works](#how-it-works) •
[Protocol](#the-protocol-at-a-glance) •
[Docs](#documentation) •
[Roadmap](#roadmap) •
[Contact](#contact)

</div>

---

```console
$ python3 clients/linux/nearwake.py ping
[ 0.52s] OK: battery 80%, network 4G signal 2/4, screen off
```
*The phone was in a pocket, screen off, and the NearWake app was not even running.*

## Features

- 💤 **Zero idle footprint.** The phone's Bluetooth chip filters adverts in hardware. Android starts the app only
  when a NearWake request arrives: no background service, no polling, no battery-optimisation exemption.
- 🔐 **Authenticated and replay-proof.** Every request and response carries an HMAC-SHA256 tag keyed per sender,
  plus a counter that must keep increasing. Forged or replayed messages are ignored.
- 📶 **No network needed.** No shared Wi-Fi, no cloud account, no internet, no Bluetooth pairing.
- 🧩 **Action model.** One byte selects what the phone does. `PING` (status) is built in; ids `0x80–0xFF` are yours.
- 📜 **Spec first.** A byte-exact [protocol spec](spec/nearwake-v1.md) with [test vectors](spec/test-vectors.json)
  that both implementations pass, so you can write a sender for any platform (ESP32, nRF52, Windows, …).
- 🧪 **Measured, not assumed.** The Android and BlueZ behaviour the design relies on is
  [documented with measurements](docs/platform-findings.md).

## Why NearWake?

| | Works without a shared network | Works without cloud / account | Authenticated | No idle cost on the phone |
|---|:---:|:---:|:---:|:---:|
| KDE Connect / Phone Link | ❌ | ✅ | ✅ | ❌ background service |
| Google cross-device services | ✅ | ❌ | ✅ | ❌ Play Services |
| Plain BLE beacons | ✅ | ✅ | ❌ spoofable | ❌ constant advertising |
| **NearWake** | ✅ | ✅ | ✅ | ✅ **hardware filter** |

### Things you can build on it
- 🔑 **Offline login approval:** `sudo` / SSH asks your phone, you tap Approve, no cloud 2FA.
- 🆘 **Panic button:** a coin-cell ESP32 button wakes the phone, which texts your location to family.
- 🔎 **Find my phone, offline:** make it ring from your laptop even with no internet.
- 🏠 **Private presence detection:** your home asks "are you here?"; the phone answers only trusted askers instead
  of broadcasting all day.
- 💻 **Auto-lock:** the laptop locks when your phone does not answer.

## Quick start

### Requirements
| Side | Needs |
|---|---|
| 📱 Phone (host) | Android 13+ (tested on 17), Bluetooth on, USB debugging for setup |
| 💻 Computer (sender) | Linux + BlueZ (tested 5.88), Python 3, `dbus-python`, `PyGObject`, `secret-tool`, `adb` |
| 🛠 Build | JDK 17+, Android SDK 37 (`ANDROID_HOME`); the Gradle wrapper fetches Gradle itself |

<details>
<summary>Install the Python dependencies</summary>

```bash
# Arch
sudo pacman -S python-dbus python-gobject libsecret android-tools
# Debian / Ubuntu
sudo apt install python3-dbus python3-gi libsecret-tools adb
```
</details>

### Build, install, try
```bash
# 1. build the host app and install it on the phone
(cd android && ./gradlew :host:assembleDebug)
adb install -r -g android/host/build/outputs/apk/debug/host-debug.apk

# 2. create this computer's key (stored in your desktop keyring) and give it to the phone
python3 clients/linux/nearwake.py keygen
python3 clients/linux/nearwake.py provision

# 3. lock the phone, put it away, and ask it something
python3 clients/linux/nearwake.py ping
```

More in [Getting started](docs/getting-started.md), including troubleshooting.

### Usage
```bash
nearwake.py keygen    [--id N]               # create the key for sender N (default 1)
nearwake.py provision [--id N]               # copy it to the phone over adb
nearwake.py ping      [--id N]               # battery, network, signal, screen state
nearwake.py send ACTION [--arg A] [--id N]   # run any action 0-255
```

## How it works

```mermaid
sequenceDiagram
    participant S as 💻 Sender (laptop)
    participant C as 📶 Phone Bluetooth chip
    participant A as 📱 NearWake app (not running)
    S->>C: signed request advert (18 bytes, every 100 ms)
    Note over C: hardware filter matches "NW" v1 request
    C->>A: Android starts the app (PendingIntent scan)
    A->>A: verify HMAC tag + counter, run action
    A-->>S: signed response advert (22 bytes, 6 s)
    Note over S: verify tag, print result
```

1. The phone registers a **hardware-filtered scan** with Android's Bluetooth stack, then has no process at all.
2. The sender **advertises** a signed request. No connection is made.
3. On a match, Android **cold-starts** the app, which checks the tag and that the counter is new.
4. The app runs the action and **advertises** a signed response; the Bluetooth stack stops it after 6 s.

Typical round trip: **0.5–5 s**, up to ~9 s when the phone's screen is off (its scan runs slower).
Read the [concepts guide](docs/concepts.md) for the plain-language walkthrough.

## The protocol at a glance

All messages are BLE manufacturer data (company `0xFFFF`), big-endian. Full rules: [spec/nearwake-v1.md](spec/nearwake-v1.md).

```
Request  (sender → host, 18 bytes)
┌──────┬──────────┬────────┬────────┬─────┬───────────┬──────────────┐
│ "NW" │ ver|kind │ sender │ action │ arg │ counter   │ HMAC tag     │
│  2   │    1     │   1    │   1    │  1  │    4      │      8       │
└──────┴──────────┴────────┴────────┴─────┴───────────┴──────────────┘

Response (host → sender, 22 bytes)
┌──────┬──────────┬────────┬────────┬────────┬───────────┬──────┬──────────────┐
│ "NW" │ ver|kind │ sender │ action │ status │ counter   │ data │ HMAC tag     │
│  2   │    1     │   1    │   1    │   1    │    4      │  4   │      8       │
└──────┴──────────┴────────┴────────┴────────┴───────────┴──────┴──────────────┘
```

| Status | Meaning |
|---|---|
| `0` ACCEPTED | authenticated, still working; another response follows |
| `1` OK | done |
| `2` FAILED | action failed; `data` may hold an error code |
| `3` UNSUPPORTED | the phone does not know this action |

## Repository layout

```
nearwake/
├── spec/                 protocol spec (normative) + test vectors
├── docs/                 guides for users and implementers
├── android/              Android host app (Kotlin, Gradle wrapper)
│   └── host/             dev.thegreat.nearwake
└── clients/linux/        Linux sender, also the reference encoder/decoder, + tests
```

## Documentation

| Guide | For |
|---|---|
| [Concepts](docs/concepts.md) | how it works, in plain words |
| [Getting started](docs/getting-started.md) | setup, usage, troubleshooting |
| [Android host](docs/android-host.md) | app components, admin commands, permissions, limits |
| [Linux client](docs/linux-client.md) | CLI, library use, key handling |
| [Security model](docs/security.md) | what is and is not protected |
| [Platform findings](docs/platform-findings.md) | measured Android / BlueZ behaviour |
| [Extending](docs/extending.md) | add an action, write a sender for another platform |
| [Spec v1](spec/nearwake-v1.md) | the byte-level protocol |

## Tests

```bash
python3 -m unittest discover -s clients/linux -p 'test_*.py'   # Python reference implementation
(cd android && ./gradlew :host:testDebugUnitTest)              # Kotlin host
```
Both suites check the same [`spec/test-vectors.json`](spec/test-vectors.json) byte for byte.

## Roadmap

- [x] Protocol v1 draft, test vectors
- [x] Android host with built-in `PING`, no background service
- [x] Linux sender (BlueZ, keyring-stored keys)
- [ ] Android sender app (Quick Settings tile)
- [ ] ESP32 sender example(please contact me if you have one)
- [ ] Example actions: ring phone, notification, approve/deny
- [ ] Measured idle battery cost
- [ ] In-app key setup (no adb needed)
- [ ] A registered Bluetooth company ID

## Status and limitations

> [!WARNING]
> NearWake is **experimental**. Protocol v1 is a draft and uses Bluetooth company ID `0xFFFF`, which the
> Bluetooth SIG reserves for testing. Expect breaking changes.

- Messages are **signed, not encrypted**: anyone nearby can see which action was requested. See [security](docs/security.md).
- Responses carry 4 bytes of data. NearWake is a trigger, not a data channel.
- Key setup currently needs `adb`.
- Tested on one phone (Motorola, Android 17) and one laptop (Realtek Bluetooth, BlueZ 5.88). Other vendors'
  battery managers may behave differently. Reports are welcome.

## Contributing

Issues and pull requests are welcome, especially senders for new platforms and test results from other phones.
Wire-format changes need a new protocol version, new test vectors, and both implementations updated together
(see [Extending](docs/extending.md#change-the-protocol)).

## Contact

Have an idea for NearWake, or building something on top of it? I'd love to hear about it and brainstorm it
together. Reach me at **[thegreat999.thegreat@gmail.com](mailto:thegreat999.thegreat@gmail.com)**.

## License

[Apache License 2.0](LICENSE)
