#!/usr/bin/env python3
"""NearWake Linux client and reference encoder/decoder (spec/nearwake-v1.md).

Usage:
  nearwake.py keygen    [--id N]               create the sender key in the keyring (if missing)
  nearwake.py provision [--id N]               copy the key to the Android host over adb
  nearwake.py ping      [--id N]               ask the host for its status
  nearwake.py send ACTION [--arg A] [--id N]   run any action (0-255) on the host

Keys live only in the desktop keyring (secret-tool, service "nearwake", item "key-<id>").
adb picks the device from $ANDROID_SERIAL when several are connected.
"""
import argparse
import hashlib
import hmac
import secrets
import struct
import subprocess
import sys
import time

MAGIC = b"NW"
VERSION = 1
KIND_REQUEST, KIND_RESPONSE = 1, 2
COMPANY_ID = 0xFFFF
ACTION_PING = 0x00
STATUS = {0: "ACCEPTED", 1: "OK", 2: "FAILED", 3: "UNSUPPORTED"}
NET = {0: "none", 2: "2G", 3: "3G", 4: "4G", 5: "5G"}
HOST_PACKAGE = "dev.thegreat.nearwake"
TIMEOUT_S = 15


# ---- protocol (pure functions, covered by test_vectors.py) -------------------------------------------------

def _tag(key, data):
    return hmac.new(key, data, hashlib.sha256).digest()[:8]


def encode_request(key, sender, action, arg, counter):
    head = MAGIC + bytes([(VERSION << 4) | KIND_REQUEST, sender, action, arg]) + struct.pack(">I", counter)
    return head + _tag(key, head)


def encode_response(key, sender, action, status, counter, data):
    head = (MAGIC + bytes([(VERSION << 4) | KIND_RESPONSE, sender, action, status])
            + struct.pack(">I", counter) + bytes(data))
    return head + _tag(key, head)


def decode_response(key, payload, sender, action, counter):
    """Returns (status, data) if payload is an authentic response to this request, else None."""
    if len(payload) != 22 or payload[:3] != MAGIC + bytes([(VERSION << 4) | KIND_RESPONSE]):
        return None
    if payload[3] != sender or payload[4] != action or struct.unpack(">I", payload[6:10])[0] != counter:
        return None
    if not hmac.compare_digest(_tag(key, payload[:14]), payload[14:22]):
        return None
    return payload[5], bytes(payload[10:14])


def describe_ping(data):
    flags = data[2]
    return (f"battery {data[0]}%{' (charging)' if flags & 1 else ''}, "
            f"network {NET.get(data[1] >> 4, '?')} signal {data[1] & 0xF}/4, "
            f"screen {'on' if flags & 2 else 'off'}")


# ---- keys and provisioning --------------------------------------------------------------------------------

def key_get(sender):
    r = subprocess.run(["secret-tool", "lookup", "service", "nearwake", "item", f"key-{sender}"],
                       capture_output=True, text=True)
    return bytes.fromhex(r.stdout.strip()) if r.stdout.strip() else None


def keygen(sender):
    if key_get(sender):
        print(f"key-{sender} already exists")
        return
    subprocess.run(["secret-tool", "store", "--label", f"NearWake sender {sender}", "service", "nearwake",
                    "item", f"key-{sender}"], input=secrets.token_hex(32), text=True, check=True)
    print(f"created key-{sender} in the keyring")


def provision(sender):
    key = key_get(sender)
    if key is None:
        sys.exit(f"no key-{sender}; run: nearwake.py keygen --id {sender}")
    # Sent through `adb shell` stdin so the key never appears in adbd's command-line log.
    cmd = (f"am broadcast -n {HOST_PACKAGE}/.ShellReceiver --es cmd key --ei sender {sender} "
           f"--es key {key.hex()}\nexit\n")
    r = subprocess.run(["adb", "shell"], input=cmd, capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit(f"adb failed: {r.stderr.strip()}")
    print(f"key-{sender} sent to the host; confirm with: adb logcat -d -s NearWake")


# ---- BLE request / response over BlueZ D-Bus ---------------------------------------------------------------

def request(sender, action, arg):
    import dbus
    import dbus.service
    from dbus.mainloop.glib import DBusGMainLoop
    from gi.repository import GLib

    key = key_get(sender)
    if key is None:
        sys.exit(f"no key-{sender}; run: nearwake.py keygen --id {sender}")
    counter = int(time.time())
    payload = encode_request(key, sender, action, arg, counter)

    DBusGMainLoop(set_as_default=True)
    bus = dbus.SystemBus()
    path = "/dev/thegreat/nearwake/adv0"

    class Advert(dbus.service.Object):
        @dbus.service.method("org.freedesktop.DBus.Properties", in_signature="s", out_signature="a{sv}")
        def GetAll(self, iface):
            return {"Type": "broadcast",
                    "ManufacturerData": dbus.Dictionary(
                        {dbus.UInt16(COMPANY_ID): dbus.Array(payload, signature="y")}, signature="qv"),
                    "MinInterval": dbus.UInt32(100), "MaxInterval": dbus.UInt32(100)}

        @dbus.service.method("org.bluez.LEAdvertisement1")
        def Release(self):
            pass

    hci = bus.get_object("org.bluez", "/org/bluez/hci0")
    adv_mgr = dbus.Interface(hci, "org.bluez.LEAdvertisingManager1")
    adapter = dbus.Interface(hci, "org.bluez.Adapter1")
    Advert(bus, path)
    loop = GLib.MainLoop()
    t0 = time.monotonic()
    result = {}

    def on_data(manufacturer_data):
        raw = manufacturer_data.get(dbus.UInt16(COMPANY_ID)) if manufacturer_data else None
        decoded = decode_response(key, bytes(raw), sender, action, counter) if raw is not None else None
        if decoded is None:
            return
        status, data = decoded
        result.update(status=status, data=data)
        detail = describe_ping(data) if action == ACTION_PING and status == 1 else f"data {data.hex()}"
        print(f"[{time.monotonic() - t0:5.2f}s] {STATUS.get(status, status)}: {detail}")
        if status != 0:  # anything but ACCEPTED is final
            loop.quit()

    # Event-driven: BlueZ signals new devices and property changes; nothing is polled.
    bus.add_signal_receiver(lambda p, ifaces: on_data(ifaces.get("org.bluez.Device1", {}).get("ManufacturerData")),
                            "InterfacesAdded", "org.freedesktop.DBus.ObjectManager", "org.bluez")
    bus.add_signal_receiver(lambda iface, changed, inv: on_data(changed.get("ManufacturerData"))
                            if iface == "org.bluez.Device1" else None,
                            "PropertiesChanged", "org.freedesktop.DBus.Properties", "org.bluez")
    adapter.SetDiscoveryFilter({"Transport": "le", "DuplicateData": dbus.Boolean(True)})
    adapter.StartDiscovery()
    adv_mgr.RegisterAdvertisement(path, {}, reply_handler=lambda: None,
                                  error_handler=lambda e: (print("advertising failed:", e), loop.quit()))
    GLib.timeout_add_seconds(TIMEOUT_S, lambda: (print("no response (host out of range, Bluetooth off, "
                                                       "or key not provisioned)"), loop.quit()))
    loop.run()
    for stop in (lambda: adv_mgr.UnregisterAdvertisement(path), adapter.StopDiscovery):
        try:
            stop()
        except dbus.exceptions.DBusException:
            pass
    return result


def main():
    ap = argparse.ArgumentParser(description="NearWake Linux client")
    ap.add_argument("command", choices=["keygen", "provision", "ping", "send"])
    ap.add_argument("action", nargs="?", type=lambda s: int(s, 0), help="action number for 'send' (0-255)")
    ap.add_argument("--arg", type=lambda s: int(s, 0), default=0, help="action argument (0-255)")
    ap.add_argument("--id", type=int, default=1, help="this sender's id (1-254), default 1")
    a = ap.parse_args()
    if not 1 <= a.id <= 254:
        ap.error("--id must be 1..254")
    if a.command == "keygen":
        keygen(a.id)
    elif a.command == "provision":
        provision(a.id)
    else:
        action = ACTION_PING if a.command == "ping" else a.action
        if action is None or not 0 <= action <= 255 or not 0 <= a.arg <= 255:
            ap.error("send needs an ACTION 0-255 and --arg 0-255")
        res = request(a.id, action, a.arg)
        sys.exit(0 if res.get("status") == 1 else 1)


if __name__ == "__main__":
    main()
