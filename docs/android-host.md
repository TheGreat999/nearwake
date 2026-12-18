# Android host (`android/host`, package `dev.thegreat.nearwake`)

## Components
| Class | Role |
|---|---|
| `Arm` | Registers the hardware-filtered `PendingIntent` scan (`SCAN_MODE_LOW_POWER`, filter `NW 11`). Schedules a 6-hourly `RearmJob`. |
| `WakeReceiver` | Started by the Bluetooth stack on a match. Verifies (spec §4), runs the action, encodes the response, sends it — inside `goAsync()`. |
| `Proto` | Wire format: `parseRequest`, `encodeResponse`. Pure, unit-tested. |
| `Keys` | Per-sender keys and last counters in app-private `SharedPreferences`. |
| `Actions` | Action registry; built-in PING. Add yours here ([extending.md](extending.md)). |
| `Responder` | Sends one response as a new legacy advertising set with a 6 s duration that the stack enforces. |
| `ShellReceiver` | adb-only admin commands (guarded by `android.permission.DUMP`). |
| `BootReceiver`, `RearmJob` | Re-arm after boot, app update, and periodically. |

## Lifecycle
```
install → provision key (ShellReceiver "key") → Arm.arm()
idle: no process; Bluetooth controller filters adverts
match → WakeReceiver (cold start) → verify → action → Responder → goAsync finished → process may be frozen
boot / app update / every 6 h → Arm.arm() again
```

## Admin commands (adb)
Always pipe through `adb shell` stdin so arguments (keys) are not written to adbd's log:
```bash
echo "am broadcast -n dev.thegreat.nearwake/.ShellReceiver --es cmd status" | adb shell
adb logcat -d -s NearWake
```
| cmd | Extras | Effect |
|---|---|---|
| `key` | `--ei sender N --es key <64 hex>` | store key, reset counter, arm |
| `forget` | `--ei sender N` | remove a sender |
| `arm` | — | re-register the wake scan |
| `status` | — | log the sender ids that have keys (never the keys) |

## Permissions
| Permission | Why |
|---|---|
| `BLUETOOTH_SCAN` (`neverForLocation`) | wake scan |
| `BLUETOOTH_ADVERTISE` | responses |
| `READ_PHONE_STATE` (optional) | PING network type; without it the type reads 0 |
| `RECEIVE_BOOT_COMPLETED` | re-arm after boot |

No foreground service, battery-optimisation exemption, location or special access is needed for the built-in
behaviour (verified, see [platform-findings.md](platform-findings.md)).

## Limits to design around
- **Force stop** (Settings → Force stop) cancels the scan until the app runs again (re-arm with `arm`).
- **Bluetooth off** = no wake. The periodic job re-arms once it is back on.
- Actions run in a `BroadcastReceiver`: keep them to a few seconds; no activities from the background.
  Long work → start a foreground service, which on Android 12+ from the background needs an exemption
  (battery "Unrestricted" or a CompanionDeviceManager association).
