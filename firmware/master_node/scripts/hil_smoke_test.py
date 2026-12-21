#!/usr/bin/env python3
"""
SmartFlow ESP32 Master Node — CLI Hardware-in-the-Loop (HIL) Smoke Test.

Drives /devices/<device_id>/shadow/desired via Firebase CLI while tailing
ESP32 Telnet logs (:2323) and asserting /shadow/reported transitions and
UTC /events timestamps — completely independent of the Android app.

SAFETY: Only run with pump breaker/contactor isolated (bench / MCB OFF).
"""

import argparse
import json
import socket
import subprocess
import sys
import threading
import time
from datetime import datetime


class TelnetMonitor:
    def __init__(self, host: str, port: int):
        self.host = host
        self.port = port
        self.lines: list[str] = []
        self._stop = threading.Event()
        self._thread = threading.Thread(target=self._run, daemon=True)

    def start(self) -> None:
        self._thread.start()

    def stop(self) -> None:
        self._stop.set()
        self._thread.join(timeout=2)

    def _run(self) -> None:
        try:
            sock = socket.create_connection((self.host, self.port), timeout=3)
            sock.settimeout(0.5)
            buf = b""
            while not self._stop.is_set():
                try:
                    chunk = sock.recv(4096)
                    if not chunk:
                        break
                    buf += chunk
                    while b"\n" in buf:
                        line, buf = buf.split(b"\n", 1)
                        txt = line.decode("utf-8", "replace").strip()
                        if txt:
                            self.lines.append(txt)
                except socket.timeout:
                    continue
            sock.close()
        except Exception as exc:
            self.lines.append(f"[TELNET_ERR] {exc}")


def fb_get(project: str, path: str):
    proc = subprocess.run(
        ["firebase", "database:get", "--project", project, path],
        capture_output=True,
        text=True,
    )
    if proc.returncode != 0:
        print(f"  [WARN] fb_get {path} failed: {proc.stderr.strip()}")
        return None
    out = proc.stdout.strip()
    return json.loads(out) if out and out != "null" else None


def fb_update(project: str, path: str, payload: dict) -> None:
    last_err = ""
    for attempt in range(3):
        proc = subprocess.run(
            [
                "firebase",
                "database:update",
                "--project",
                project,
                "--force",
                "--data",
                json.dumps(payload),
                path,
            ],
            capture_output=True,
            text=True,
        )
        if proc.returncode == 0:
            return
        last_err = (proc.stderr or proc.stdout).strip()
        if attempt < 2:
            time.sleep(1.5)
    raise RuntimeError(f"fb_update {path} failed: {last_err}")


def wait_for(project: str, base: str, desc: str, pred, timeout: float = 15.0) -> tuple[bool, dict | None]:
    t0 = time.time()
    last = None
    while time.time() - t0 < timeout:
        last = fb_get(project, f"{base}/shadow/reported")
        if last and pred(last):
            print(f"[PASS] {desc} ({time.time() - t0:.1f}s) -> {json.dumps(last)}")
            return True, last
        time.sleep(1.5)
    print(f"[FAIL] {desc} (timeout {timeout:.0f}s) -> last={json.dumps(last)}")
    return False, last


def main() -> int:
    parser = argparse.ArgumentParser(description="SmartFlow ESP32 CLI HIL smoke test")
    parser.add_argument("--device", default="SF-67D42C", help="Device ID (default: SF-67D42C)")
    parser.add_argument("--ip", default="192.168.1.42", help="ESP32 IP for Telnet logs")
    parser.add_argument("--port", type=int, default=2323, help="ESP32 Telnet port (default: 2323)")
    parser.add_argument("--project", default="smartflow-fed87", help="Firebase project ID")
    args = parser.parse_args()

    base = f"/devices/{args.device}"
    telnet = TelnetMonitor(args.ip, args.port)
    telnet.start()
    time.sleep(1.0)

    results: list[tuple[str, bool]] = []

    def record(name: str, ok: bool) -> None:
        results.append((name, ok))

    # 1. Baseline: clear E-STOP & faults, enter MANUAL OFF
    print("\n=== 1. Baseline Reset (MANUAL OFF) ===")
    fb_update(
        args.project,
        f"{base}/shadow/desired",
        {
            "reset_stop": True,
            "clear_error": True,
            "emergency_stop": False,
            "reboot_device": False,
            "mode": "MANUAL",
            "manual_desired": False,
            "countdown_start": False,
        },
    )
    ok, _ = wait_for(
        args.project,
        base,
        "Baseline clean MANUAL OFF",
        lambda r: not r.get("emergency_stop_latched")
        and r.get("last_fault_code") == ""
        and not r.get("is_running")
        and r.get("run_mode") in ("MANUAL_OFF", "MANUAL_COOLDOWN"),
    )
    record("Baseline MANUAL OFF", ok)

    # 2. MANUAL ON (allow extra time if 30s min-off cooldown is active)
    print("\n=== 2. MANUAL ON ===")
    fb_update(args.project, f"{base}/shadow/desired", {"mode": "MANUAL", "manual_desired": True})
    ok, _ = wait_for(
        args.project,
        base,
        "MANUAL ON",
        lambda r: r.get("is_running") is True and r.get("run_mode") == "MANUAL_ON",
        timeout=36.0,
    )
    record("MANUAL ON", ok)

    # 3. MANUAL OFF -> enters MANUAL_COOLDOWN / MANUAL_OFF
    print("\n=== 3. MANUAL OFF ===")
    fb_update(args.project, f"{base}/shadow/desired", {"mode": "MANUAL", "manual_desired": False})
    ok, _ = wait_for(
        args.project,
        base,
        "MANUAL OFF / COOLDOWN",
        lambda r: r.get("is_running") is False
        and r.get("run_mode") in ("MANUAL_OFF", "MANUAL_COOLDOWN"),
    )
    record("MANUAL OFF", ok)

    # 4. COUNTDOWN Start (1 min)
    print("\n=== 4. COUNTDOWN Start (1 min) ===")
    fb_update(
        args.project,
        f"{base}/shadow/desired",
        {"mode": "COUNTDOWN", "countdown_start": True, "countdown_duration_min": 1},
    )
    ok, _ = wait_for(
        args.project,
        base,
        "COUNTDOWN active",
        lambda r: r.get("run_mode") == "COUNTDOWN" and r.get("countdown_remaining_sec", 0) > 0,
    )
    record("COUNTDOWN Start", ok)

    # 5. E-STOP interrupts COUNTDOWN
    print("\n=== 5. E-STOP Interrupt ===")
    fb_update(args.project, f"{base}/shadow/desired", {"emergency_stop": True})
    ok, _ = wait_for(
        args.project,
        base,
        "E-STOP latched",
        lambda r: r.get("emergency_stop_latched") is True
        and r.get("is_running") is False
        and r.get("last_fault_code") == "E_STOP",
    )
    record("E-STOP Latch", ok)

    # 6. Reset E-STOP & clear fault back to clean MANUAL OFF
    print("\n=== 6. E-STOP Reset & Fault Clear ===")
    fb_update(
        args.project,
        f"{base}/shadow/desired",
        {
            "reset_stop": True,
            "clear_error": True,
            "emergency_stop": False,
            "mode": "MANUAL",
            "manual_desired": False,
        },
    )
    ok, _ = wait_for(
        args.project,
        base,
        "E-STOP reset & fault cleared",
        lambda r: not r.get("emergency_stop_latched")
        and r.get("last_fault_code") == ""
        and r.get("last_fault_message") == ""
        and not r.get("is_running"),
    )
    record("E-STOP Reset & Clear", ok)

    # 7. Verify latest event has real UTC epoch ms (>= 2024-01-01)
    print("\n=== 7. Verify UTC Event Timestamps ===")
    evs = fb_get(args.project, f"{base}/events") or {}
    recent = list(evs.items())[-4:]
    latest_ts = 0
    for key, ev in recent:
        ts = int(ev.get("timestamp", 0) or 0)
        latest_ts = max(latest_ts, ts)
        dt = (
            datetime.fromtimestamp(ts / 1000).strftime("%Y-%m-%d %H:%M:%S")
            if ts >= 1704067200000
            else f"INVALID({ts})"
        )
        print(f"  {key} | {dt} | {ev.get('code')} | {ev.get('severity')} | {ev.get('message')}")
    ts_ok = latest_ts >= 1704067200000
    print(f"[{'PASS' if ts_ok else 'FAIL'}] Latest event timestamp is valid UTC ms ({latest_ts})")
    record("UTC Event Timestamps", ts_ok)

    telnet.stop()
    print("\n=== ESP32 Telnet Logs ===")
    for line in telnet.lines[-25:]:
        print(" ", line)

    passed = sum(1 for _, ok in results if ok)
    print(f"\n=== SUMMARY: {passed}/{len(results)} checks passed ===")
    for name, ok in results:
        print(f"  [{'PASS' if ok else 'FAIL'}] {name}")
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
