# Getting started

## You need
| Side | Requirement |
|---|---|
| Phone (host) | Android 13+ (tested on 17), Bluetooth on, USB debugging for setup |
| Computer (sender) | Linux with BlueZ (tested 5.88), Python 3, `dbus-python`, `PyGObject`, `secret-tool` (libsecret), `adb` |
| Build | JDK 17+, Android SDK 37 (`ANDROID_HOME` or `android/local.properties`); the Gradle wrapper fetches Gradle 9.9.4 |

Check the Python side: `python3 -c "import dbus, gi"` and `command -v secret-tool adb`. `dbus-python` and
`PyGObject` come from your distribution (Arch: `python-dbus python-gobject`; Debian/Ubuntu:
`python3-dbus python3-gi`).

## 1. Build and install the host
```bash
(cd android && ./gradlew :host:assembleDebug)
adb install -r -g android/host/build/outputs/apk/debug/host-debug.apk
```
`-g` grants the runtime permissions (Bluetooth scan/advertise, phone state for PING's network type).
On a phone without adb, grant "Nearby devices" (and optionally "Phone") in the app's settings instead.

## 2. Create and provision a key
```bash
python3 clients/linux/nearwake.py keygen       # sender id 1, key stored in your desktop keyring
python3 clients/linux/nearwake.py provision    # copies it to the phone over adb
adb logcat -d -s NearWake                      # expect: "key stored for sender 1" and "armed"
```
More senders: give each its own id, e.g. `--id 2` for a second computer.
With several adb devices connected, set `ANDROID_SERIAL=<phone serial>` first.

## 3. Use it
```bash
python3 clients/linux/nearwake.py ping
# [ 0.52s] OK: battery 80%, network 4G signal 2/4, screen off
python3 clients/linux/nearwake.py send 0x80 --arg 5
# [ 3.63s] UNSUPPORTED: data 00000000      (until you add action 0x80, see extending.md)
```
Exit code is 0 only for status OK.

## 4. Run the tests
```bash
python3 -I -m unittest discover -s clients/linux -p 'test_*.py'
(cd android && ./gradlew :host:testDebugUnitTest)
```
Both check the same [spec/test-vectors.json](../spec/test-vectors.json).

## Troubleshooting
| Symptom | Check |
|---|---|
| `no response` | Phone Bluetooth on? `adb logcat -d -s NearWake` shows `armed`? Key provisioned for this `--id`? |
| Log shows nothing for your request | Counter rule: one request per second per sender; a re-provisioned key resets it. |
| `advertising failed` on Linux | `bluetoothctl show` → Powered: yes; another program may hold all advert slots. |
| Worked, then stopped after Bluetooth toggle/reboot | Arming is restored at boot, on app update and every 6 h; force it: `echo "am broadcast -n dev.thegreat.nearwake/.ShellReceiver --es cmd arm" \| adb shell` |
| Nothing after "Force stop" in Settings | Force stop cancels the scan until the app is started again; run the `arm` command above. |
