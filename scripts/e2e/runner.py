#!/usr/bin/env python3
"""zaloXpose 4-Tier E2E Test Runner."""
from __future__ import annotations

import argparse
import json
import py_compile
import sys
from collections import Counter, defaultdict
from pathlib import Path
from typing import Any

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

from checks_static import CHECKS  # noqa: E402
from device_ui import DEVICE_CHECKS, run_self_check as device_self_check  # noqa: E402

CATALOG_PATH = HERE / "catalog.json"


def load_catalog() -> dict[str, Any]:
    return json.loads(CATALOG_PATH.read_text(encoding="utf-8"))


def run_self_check(catalog: dict[str, Any]) -> int:
    for py_file in sorted(HERE.glob("*.py")):
        py_compile.compile(str(py_file), doraise=True)

    tests = catalog.get("tests") or []
    ids = [t["id"] for t in tests]
    if len(ids) != len(set(ids)):
        dupes = [i for i, c in Counter(ids).items() if c > 1]
        print(f"[FAIL] Duplicate test IDs in catalog.json: {dupes}")
        return 1

    tier_counts = Counter(t["tier"] for t in tests)
    t1_feats = Counter(t["feature"] for t in tests if t["tier"] == 1)
    t2_feats = Counter(t["feature"] for t in tests if t["tier"] == 2)

    errors: list[str] = []
    if tier_counts[1] < 55:
        errors.append(f"Tier 1 count {tier_counts[1]} < 55")
    if tier_counts[2] < 55:
        errors.append(f"Tier 2 count {tier_counts[2]} < 55")
    if tier_counts[3] < 11:
        errors.append(f"Tier 3 count {tier_counts[3]} < 11")
    if tier_counts[4] < 6:
        errors.append(f"Tier 4 count {tier_counts[4]} < 6")
    if len(tests) < 127:
        errors.append(f"Total count {len(tests)} < 127")

    for idx in range(1, 12):
        f = f"#{idx}"
        if t1_feats[f] < 5:
            errors.append(f"Tier 1 feature {f} has {t1_feats[f]} < 5")
        if t2_feats[f] < 5:
            errors.append(f"Tier 2 feature {f} has {t2_feats[f]} < 5")

    for t in tests:
        chk = t.get("check", "")
        mode = t.get("mode", "")
        if mode in ("static", "unit", "apk"):
            if chk not in CHECKS:
                errors.append(f"{t['id']}: missing static/unit/apk check handler {chk!r}")
        elif mode == "device":
            if chk not in DEVICE_CHECKS:
                errors.append(f"{t['id']}: missing device check handler {chk!r}")
        else:
            errors.append(f"{t['id']}: invalid mode {mode!r}")

    ok_ui, ui_msg = device_self_check()
    if not ok_ui:
        errors.append(f"device_ui self-check failed: {ui_msg}")

    if errors:
        for e in errors:
            print(f"[FAIL] {e}")
        return 1

    print(
        f"[SELF-CHECK PASS] py_compile OK | "
        f"T1={tier_counts[1]} T2={tier_counts[2]} T3={tier_counts[3]} T4={tier_counts[4]} Total={len(tests)} (>=127) | "
        f"handlers=100% resolved | {ui_msg}"
    )
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="zaloXpose 4-Tier E2E Test Runner")
    parser.add_argument("--tier", type=int, choices=[1, 2, 3, 4], action="append", help="Tier(s) to execute")
    parser.add_argument("--all", action="store_true", help="Run all 4 tiers")
    parser.add_argument("--mode", choices=["offline", "device"], default="offline", help="Execution mode (default: offline)")
    parser.add_argument("--serial", default=None, help="ADB device serial (default from catalog.json)")
    parser.add_argument("--apk", default=None, help="Target APK path (default from catalog.json)")
    parser.add_argument("--self-check", action="store_true", help="Validate catalog, syntax, handlers & XML parser with zero ADB calls")
    parser.add_argument("--json", dest="json_out", default=None, help="Write structured JSON report to path")
    args = parser.parse_args()

    catalog = load_catalog()

    if args.self_check:
        return run_self_check(catalog)

    tiers = {1, 2, 3, 4} if (args.all or not args.tier) else set(args.tier)
    serial = args.serial or catalog.get("default_serial", "R58W70RZ3KR")
    apk_path = args.apk or catalog.get("default_apk")

    selected = [t for t in catalog["tests"] if t["tier"] in tiers]
    records: list[dict[str, Any]] = []
    tier_stats: dict[int, Counter[str]] = defaultdict(Counter)

    for t in selected:
        tid = t["id"]
        tier = t["tier"]
        mode = t["mode"]
        chk = t["check"]
        ctx = {"id": tid, "tier": tier, "mode": mode, "serial": serial, "apk_path": apk_path, "params": t.get("params")}

        if mode == "device" and args.mode == "offline":
            status = "SKIP"
            detail = "SKIP (offline mode — live ADB verification deferred to M5 --mode device)"
        else:
            fn = DEVICE_CHECKS[chk] if mode == "device" else CHECKS[chk]
            try:
                ok, detail = fn(ctx)
                status = "PASS" if ok else "FAIL"
            except Exception as exc:  # noqa: BLE001
                status = "FAIL"
                detail = f"Unhandled exception in {chk}: {exc}"

        tier_stats[tier][status] += 1
        records.append({"id": tid, "tier": tier, "feature": t["feature"], "mode": mode, "status": status, "title": t["title"], "detail": detail})
        print(f"[{status:4s}] {tid} ({mode}): {t['title']} -> {detail}")

    print("\n=== Summary by Tier ===")
    total_counts: Counter[str] = Counter()
    for tier in sorted(tiers):
        c = tier_stats[tier]
        total_counts.update(c)
        print(f"Tier {tier}: PASS={c['PASS']} FAIL={c['FAIL']} SKIP={c['SKIP']}")
    print(f"TOTAL : PASS={total_counts['PASS']} FAIL={total_counts['FAIL']} SKIP={total_counts['SKIP']} (Selected={len(selected)})")

    if args.json_out:
        out_path = Path(args.json_out)
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(
            json.dumps({"mode": args.mode, "serial": serial, "apk": apk_path, "summary": dict(total_counts), "results": records}, indent=2),
            encoding="utf-8",
        )

    return 1 if total_counts["FAIL"] > 0 else 0


if __name__ == "__main__":
    raise SystemExit(main())
