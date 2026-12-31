#!/usr/bin/env python3
"""Recompute the three-block F confirmation, independent of profile selection runs."""
import argparse
from statistics import median
from compare import check, cpu_time, read
from native import KEYS
from tuning import COST, SPEED, verify_audit

NAMES = ("0.1.2", "F", "C2ME")
ORDER = (NAMES, ("C2ME", "0.1.2", "F"), ("F", "C2ME", "0.1.2"))
GROUPS = {"process_cpu_ns": "cpu_s", "workers_ns": "gen_s",
          "codec_ns": "codec_s", "candidates_ns": "candidate_s"}


def verify_rotation():
    verify_audit()
    rows = read("rotation.csv")
    check([(r["block"], r["build"]) for r in rows] ==
          [(str(i), b) for i, order in enumerate(ORDER, 1) for b in order], "block order")
    seq = {}
    for rec in read("rotation-cpu.csv"):
        for field in GROUPS:
            if rec[field]:
                seq.setdefault((rec["order"], rec["side"], field), []).append(
                    (float(rec["elapsed_ms"]), int(rec[field])))
    check(len(seq) == 2 * (3 + 6 * len(GROUPS)), "CPU trace count")
    for i, row in enumerate(rows, 1):
        name = row["build"]
        check(row["order"] == str(i) and row["jvm_profile"] == ("F" if name == "F" else "stock"), "profile")
        check(int(row["targets"]) == 1024 and int(row["extra"]) >= 0, "target")
        check(0 < float(row["first_ms"]) <= float(row["nearby_7x7_ms"]) <= float(row["all_ms"]), "milestones")
        check(int(row["frame_samples"]) > 0 and 0 < float(row["frame_p95_ms"]) <= float(row["frame_max_ms"]), "frames")
        for a, b in (("download_bytes", "upload_bytes"), ("through_first_bytes", "after_first_bytes")):
            check(min(int(row[a]), int(row[b])) > 0 and
                  int(row[a]) + int(row[b]) == int(row["total_bytes"]), "byte accounting")
        if name == "C2ME":
            check(int(row["native_full"]) >= 1024 and row["recovery"] == row["mismatches"] == "", "control")
        else:
            check(all(row[k] == "0" for k in ("native_full", "recovery", "mismatches")), "ABTO transport")
        end = float(row["cpu_window_ms"])
        check(abs(end - float(row["all_ms"])) < 75 and float(row["sync_rtt_ms"]) >= 0, "clock alignment")
        total = 0
        for side, cores in (("server", 20), ("client", 10)):
            for field, short in GROUPS.items():
                if name == "C2ME" and short != "cpu_s":
                    check(row[side + "_" + short] == "", "worker field in control")
                    continue
                seconds = cpu_time(seq[str(i), side, field], end)
                check(abs(float(row[side + "_" + short]) - seconds) < .000002, "CPU counters")
                if short == "cpu_s":
                    check(seconds > 0 and abs(100000 * seconds / end / cores -
                          float(row[side + "_cpu_pct"])) < .00001, "utilization")
                    total += seconds
        check(abs(total - float(row["combined_cpu_s"])) < .000002, "process sum")
    return rows


def compare(data):
    base, profile, control = (data[n] for n in NAMES)
    failures = ["0.1.2 " + k for k in COST if float(profile[k]) >= float(base[k])]
    failures += ["C2ME " + k for k in SPEED if float(profile[k]) >= float(control[k])]
    if float(profile["total_bytes"]) > float(control["total_bytes"]) * .4:
        failures.append("C2ME 60% total traffic reduction")
    return failures


def evaluate():
    rows = verify_rotation()
    keys = KEYS + ("server_cpu_pct", "client_cpu_pct")
    med = {name: {k: median(float(r[k]) for r in rows if r["build"] == name) for k in keys}
           for name in NAMES}
    for name, stats in med.items():
        trials = [r for r in rows if r["build"] == name]
        stats["after_first_ms"] = median(float(r["all_ms"]) - float(r["first_ms"]) for r in trials)
        stats["after_nearby_ms"] = median(float(r["all_ms"]) - float(r["nearby_7x7_ms"]) for r in trials)
        stats["target_rate"] = median(1024000 / float(r["all_ms"]) for r in trials)
        if name != "C2ME":
            for field in ("server_gen_s", "client_gen_s", "server_codec_s", "client_candidate_s", "client_codec_s"):
                stats[field] = median(float(r[field]) for r in trials)
    misses = {"median": compare(med)}
    for i in ("1", "2", "3"):
        group = {r["build"]: r for r in rows if r["block"] == i}
        errors = compare(group)
        if any(r["client_power_before"] != "AC" or r["client_power_after"] != "AC" for r in group.values()):
            errors.append("power state")
        if int(group["F"]["tick_warnings"]):
            errors.append("tick warning")
        misses[i] = errors
    return rows, med, misses


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--require-improvement", action="store_true")
    args = parser.parse_args()
    rows, med, misses = evaluate()
    print("Metric".ljust(25), *(f"{n:>13}" for n in NAMES))
    for key in med["C2ME"]:
        print(f"{key:25}", *(f"{med[n][key]:13.3f}" for n in NAMES))
    for label, failures in misses.items():
        print(label, ", ".join(failures) if failures else "passed")
    if any(misses.values()):
        print("HOLD. At least one required median or individual block missed the target.")
        if args.require_improvement:
            raise SystemExit(1)
    else:
        print("Numerical criteria passed for this sample. Review stability and correctness.")
