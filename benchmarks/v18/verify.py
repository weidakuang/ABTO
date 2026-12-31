#!/usr/bin/env python3
"""Verify the 81-chunk reconnect table and recompute the medians."""
import csv
from pathlib import Path
from statistics import median

def check(condition, label):
    if not condition:
        raise ValueError(label)

with Path(__file__).with_name("reconnect.csv").open(newline="") as stream:
    rows = list(csv.DictReader(stream))
check(len(rows) == 12, "expected three trials per condition with two visits each")
expected = {(f"{prefix}{i}", visit) for prefix in ("on", "off") for i in (1, 2, 3) for visit in ("first", "return")}
check({(r["trial"], r["visit"]) for r in rows} == expected, "missing or repeated trial")
for r in rows:
    enabled = r["trial"].startswith("on")
    check(int(r["cache_mib"]) == (64 if enabled else 0), "cache size")
    check(int(r["targets"]) == 81, "target count")
    check(int(r["total_bytes"]) == int(r["download_bytes"]) + int(r["upload_bytes"]), "byte sum")
    check(min(int(r["download_bytes"]), int(r["upload_bytes"])) > 0, "payload")
    check(0 < float(r["first_chunk_ms"]) <= float(r["all_ms"]), "installation order")
    count = [int(r[k]) for k in ("exact_hits", "patched_hits", "stale_misses")]
    check(min(count) >= 0 and sum(count) == (81 if enabled and r["visit"] == "return" else 0), "cache decisions")
for visit in ("first", "return"):
    print(visit, "metric, disabled, enabled, change")
    for field in ("download_bytes", "upload_bytes", "total_bytes", "first_chunk_ms", "all_ms"):
        off, on = [median(float(r[field]) for r in rows if r["visit"] == visit and r["cache_mib"] == size)
                   for size in ("0", "64")]
        print(f"{field:18} {off:12.3f} {on:12.3f} {100*(on/off-1):+.2f}%")
