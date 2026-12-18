# Platform findings

Measured behaviour the design depends on. Re-check these when targeting new Android versions or hardware.

Test setup (December 2026): Motorola edge 70 fusion (Snapdragon 7s Gen 3, Android 17), Samsung Galaxy Tab S9 FE+
(Exynos 1380, Android 17), Lenovo LOQ laptop (Realtek RTL8852BE Bluetooth 5.2, Arch Linux, BlueZ 5.88).

## Android host
| Finding | Result |
|---|---|
| Hardware scan filtering available | yes (`filtering_support: 1`, 64 filter slots) |
| `PendingIntent` scan cold-starts a killed app | yes |
| Wake latency, screen on | ~0.3–4 s |
| Wake latency, screen off | ~0.5–9 s (screen-off scan duty cycle; most runs under 5 s) |
| Forced deep Doze (`deviceidle force-idle`) | wake still delivered |
| Answering from `goAsync()` without a foreground service or battery exemption | works; stack-enforced advert duration ends the response |
| Starting a foreground service from the wake without an exemption | **refused** on Android 17 (`BFGS denied`); allowed with battery "Unrestricted" |
| Force stop | cancels the scan until the app is started / re-armed |
| Updating data of a running advertising set | BlueZ did not report the change → send each response as a new set |

## Senders
| Finding | Result |
|---|---|
| BlueZ advertising via D-Bus as a normal user | works, no root |
| `MinInterval`/`MaxInterval` (100 ms) | accepted without `--experimental`; default interval ≈ 1.28 s |
| Laptop advertising address | random, changes per advertisement registration |
| Android tablet as sender | works (`AdvertisingSet`, legacy, 100 ms); Bluetooth must be fully ON — in "BLE scanning only" mode apps cannot advertise |

## Not yet measured
- Battery cost of the idle scan over a day (use Battery Historian).
- Behaviour across reboots over long periods, and with Bluetooth toggled often.
- Other phone vendors (aggressive battery managers may delay or drop wakes).
