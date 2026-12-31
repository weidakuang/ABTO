#!/usr/bin/env python3
"""Check nine fresh-world runs and recompute CPU time and per-version medians."""
import bisect
import csv
from pathlib import Path
from statistics import median

ROOT = Path(__file__).parent
PROTOCOL = {"0.1.0": "14", "0.1.2": "16", "0.1.3": "17"}
METRICS = (
    "download_bytes", "upload_bytes", "total_bytes", "through_first_bytes", "after_first_bytes",
    "first_ms", "nearby_7x7_ms", "all_ms", "server_cpu_s", "client_cpu_s", "combined_cpu_s", "combined_cpu_pct"
)


def check(ok, label):
    if not ok:
        raise ValueError(label)


def read(name):
    with (ROOT / name).open(newline="") as f:
        return list(csv.DictReader(f))


def cpu_time(samples, end):
    t, ns = zip(*samples)
    check(t[0] <= 0 < t[1] and t[-1] >= end - 270, "sample coverage")
    check(all(0 < b - a < 1000 for a, b in zip(t, t[1:])), "sample gap")
    check(all(a <= b for a, b in zip(ns, ns[1:])), "CPU counter went backwards")

    def at(target):
        hi = min(len(t) - 1, bisect.bisect_right(t, target))
        lo = hi - 1
        return ns[lo] + (ns[hi] - ns[lo]) * (target - t[lo]) / (t[hi] - t[lo])

    return (at(end) - at(0)) / 1e9


def verify():
    rows = read("fresh.csv")
    check([int(r["order"]) for r in rows] == list(range(1, 10)), "trial sequence")
    check([(r["version"], int(r["block"])) for r in rows] ==
          [(version, block) for block, indices in enumerate(((2, 1, 0), (1, 0, 2), (0, 2, 1)), 1)
           for version in (list(PROTOCOL)[i] for i in indices)], "rotation")
    samples = {}
    for s in read("cpu-samples.csv"):
        samples.setdefault((s["order"], s["side"]), []).append((float(s["elapsed_ms"]), int(s["process_cpu_ns"])))
    check(len(samples) == 18, "expected two JVMs per trial")
    for r in rows:
        check(PROTOCOL[r["version"]] == r["protocol"], "version")
        check(int(r["targets"]) == 1024 and int(r["extra"]) >= 0, "install count")
        check(all(int(r[k]) == 0 for k in ("mismatches", "native_full", "recovery")), "unexpected recovery or mismatch")
        for a, b in (("download_bytes", "upload_bytes"), ("through_first_bytes", "after_first_bytes")):
            check(min(int(r[a]), int(r[b])) > 0 and int(r[a]) + int(r[b]) == int(r["total_bytes"]), "payload sum")
        end = float(r["cpu_window_ms"])
        check(0 < float(r["first_ms"]) <= float(r["nearby_7x7_ms"]) <= float(r["all_ms"]), "timestamp order")
        check(abs(end - float(r["all_ms"])) < 60, "timer alignment")
        combined = 0.0
        for side in ("server", "client"):
            seconds = cpu_time(samples[r["order"], side], end)
            check(abs(seconds - float(r[side + "_cpu_s"])) < .000002, "CPU time")
            combined += seconds
        check(abs(combined - float(r["combined_cpu_s"])) < .000002, "CPU sum")
        check(abs(combined * 100 / (10 * end / 1000) - float(r["combined_cpu_pct"])) < .00001, "CPU occupancy")
    return rows


def summary(rows):
    return {v: {k: median(float(r[k]) for r in rows if r["version"] == v) for k in METRICS} for v in PROTOCOL}


if __name__ == "__main__":
    data = summary(verify())
    print("metric                       0.1.0         0.1.2         0.1.3    vs 0.1.2    vs 0.1.0")
    for key in METRICS:
        a, b, c = (s[key] for s in data.values())
        print(f"{key:22} {a:13.3f} {b:13.3f} {c:13.3f} {100*(c/b-1):+9.2f}% {100*(c/a-1):+9.2f}%")
