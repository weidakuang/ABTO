#!/usr/bin/env python3
"""Recompute both comparisons. This script cannot publish a release."""
import argparse
from statistics import median

from compare import METRICS, check, cpu_time, read, summary, verify


def upstream():
    rows = read("c2me.csv")
    samples = read("c2me-cpu.csv")
    check([r["order"] for r in rows] == ["1", "2", "3"], "control trial order")
    for r in rows:
        check(r["build"] == "C2ME" and r["workers"] == "6", "wrong control")
        check(r["targets"] == "1024" and int(r["native_full"]) >= 1024, "control installation")
        for a, b in (("download_bytes", "upload_bytes"), ("through_first_bytes", "after_first_bytes")):
            check(min(int(r[a]), int(r[b])) > 0 and int(r[a]) + int(r[b]) == int(r["total_bytes"]), "byte sum")
        end = float(r["cpu_window_ms"])
        check(0 < float(r["first_ms"]) <= float(r["nearby_7x7_ms"]) <= float(r["all_ms"]), "timing")
        check(abs(float(r["all_ms"]) - end) < 60, "window")
        total = 0.0
        for side in ("server", "client"):
            points = [(float(s["elapsed_ms"]), int(s["process_cpu_ns"])) for s in samples
                      if s["order"] == r["order"] and s["side"] == side]
            seconds = cpu_time(points, end)
            check(abs(seconds - float(r[side + "_cpu_s"])) < .000002, "process CPU")
            total += seconds
        check(abs(total - float(r["combined_cpu_s"])) < .000002, "combined CPU")
        check(abs(total * 10000 / end - float(r["combined_cpu_pct"])) < .00001, "CPU occupancy")
    return {key: median(float(r[key]) for r in rows) for key in METRICS}


def screen():
    data = summary(verify())
    data["C2ME"] = upstream()
    candidate = data["0.1.3"]
    failures = {}
    for base in ("0.1.2", "C2ME"):
        ref = data[base]
        failures[base] = [key for key in METRICS if candidate[key] >= ref[key]]
    return data, failures


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--require-improvement", action="store_true",
                        help="Exit 1 if any measured median fails to improve against either control")
    args = parser.parse_args()
    data, failures = screen()
    print("Metric                       0.1.0         0.1.2    Candidate          C2ME")
    for key in METRICS:
        print(f"{key:22}" + "".join(f"{s[key]:14.3f}" for s in data.values()))
    for base, metrics in failures.items():
        print("No improvement vs", base, ", ".join(metrics) or "none")
    if any(failures.values()):
        print("HOLD. The candidate fails the measured comparison.")
        if args.require_improvement:
            raise SystemExit(1)
    else:
        print("Measured medians improved. Recheck run variability and unmeasured requirements before any release.")
