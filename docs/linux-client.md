# Linux client (`clients/linux/nearwake.py`)

Single file, standard library + `dbus-python` + `PyGObject`. Talks to BlueZ over D-Bus; needs no root.

## Commands
| Command | Does |
|---|---|
| `keygen [--id N]` | create a random 32-byte key for sender N in the keyring (no-op if present) |
| `provision [--id N]` | push that key to the phone over adb (`ANDROID_SERIAL` selects the device) |
| `ping [--id N]` | action 0x00, prints battery / network / signal / screen |
| `send ACTION [--arg A] [--id N]` | any action 0–255 with argument 0–255 |

Exit status: 0 if the final response is OK, 1 otherwise (FAILED, UNSUPPORTED, timeout).

## How a request runs
1. Key from the keyring: `secret-tool lookup service nearwake item key-<id>`.
2. Counter = current Unix time (so: max one request per second per sender).
3. Registers a BlueZ `LEAdvertisement1` (`broadcast`, manufacturer data `0xFFFF`, 100 ms interval).
4. Starts LE discovery and waits for D-Bus signals (`InterfacesAdded`, `PropertiesChanged`) carrying an
   authentic response — event-driven, no polling. Stops at the first final status or after 15 s.

## Using it as a library
The protocol functions are pure and importable:
```python
import nearwake as nw
payload = nw.encode_request(key, sender=1, action=0x80, arg=0, counter=1797600000)
status, data = nw.decode_response(key, raw, sender=1, action=0x80, counter=1797600000) or (None, None)
```

## Keys
Stored only in the desktop keyring (KWallet / GNOME Keyring through libsecret). Remove one with
`secret-tool clear service nearwake item key-<id>` and on the phone with the `forget` command.

## Notes
- BlueZ accepted `MinInterval`/`MaxInterval` without `--experimental` (BlueZ 5.88); its default interval
  is ~1.28 s, which makes wake-ups slower.
- Each run advertises from a new random address; hosts must not rely on the sender's address.
