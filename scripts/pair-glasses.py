#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.10"
# dependencies = ["qrcode"]
# ///
"""Pair and connect adb with the glasses over Wi-Fi, without racing against their screen timeout.

Usage: scripts/pair-glasses.py <glasses ip>
Shows a QR code for "Pair device with QR code", and also accepts the 6-digit code of "Pair device with
pairing code". The ports change every time, so it finds them by scanning the glasses.
"""
import concurrent.futures
import re
import secrets
import select
import socket
import subprocess
import sys
import time
from pathlib import Path

import qrcode

LOCAL_ADB = Path(__file__).parent.parent / ".tools/sdk/platform-tools/adb"
ADB = str(LOCAL_ADB) if LOCAL_ADB.exists() else "adb"

if len(sys.argv) != 2:
    sys.exit(__doc__)
ip = sys.argv[1]
secret = secrets.token_hex(5)


def adb(*args: str) -> str:
    try:
        r = subprocess.run([ADB, *args], check=False, capture_output=True, text=True, timeout=12)
        return (r.stdout + r.stderr).strip()
    except subprocess.TimeoutExpired:
        return "timed out"


def is_open(port: int) -> int | None:
    with socket.socket() as s:
        s.settimeout(0.8)
        return port if s.connect_ex((ip, port)) == 0 else None


def open_ports() -> list[int]:
    with concurrent.futures.ThreadPoolExecutor(500) as pool:
        return [p for p in pool.map(is_open, range(30000, 50000)) if p]


def connected() -> bool:
    for port in open_ports():
        adb("connect", f"{ip}:{port}")
        if re.search(rf"^{re.escape(ip)}:{port}\s+device\b", adb("devices"), re.MULTILINE):
            print(f"\nCONNECTED: {ip}:{port}")
            return True
        adb("disconnect", f"{ip}:{port}")
    return False


code = qrcode.QRCode(border=2)
code.add_data(f"WIFI:T:ADB;S:studio-{secrets.token_hex(4)};P:{secret};;")
code.print_ascii(invert=True)
print("On the glasses: Wireless debugging > Pair device with QR code, then look at this code.")
print("Or: Pair device with pairing code, type the 6 digits here and press Enter.")

deadline = time.time() + 900
while time.time() < deadline:
    password = secret
    if select.select([sys.stdin], [], [], 0)[0]:
        line = sys.stdin.readline()
        if not line:
            sys.exit("No input available: run this in a normal terminal.")
        password = re.sub(r"\D", "", line)
        if len(password) != 6:
            print("That is not a 6-digit code.")
            continue
    ports = open_ports()
    print(f"\rlooking... open ports: {ports or 'none'}        ", end="", flush=True)
    # The wireless debugging port is always open; the pairing port is the extra one.
    for port in ports:
        if password == secret and len(ports) < 2:
            break
        if "Successfully paired" in adb("pair", f"{ip}:{port}", password):
            print("\nPAIRED")
            time.sleep(2)
            sys.exit(0 if connected() else "Paired, but could not connect. Is Wireless debugging still on?")
    if password != secret:
        print("\nThat code did not work. Keep the pairing window open and type the new one.")
sys.exit("\nGave up after 15 minutes.")
