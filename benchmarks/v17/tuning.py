#!/usr/bin/env python3
"""Recompute P18 measurements and check cost against 0.1.2 and time against C2ME."""
import argparse
from statistics import median
import native
from compare import check, cpu_time, read

COST = ("server_cpu_s", "client_cpu_s", "combined_cpu_s", "download_bytes", "upload_bytes", "total_bytes")
SPEED = ("first_ms", "nearby_7x7_ms", "all_ms")
PROFILES = {"E": (6, 4, 5, 48, 32), "F": (3, 6, 6, 64, 32), "K": (3, 6, 6, 64, 32)}
BLOCKS = (("1", "2", "3"), ("1", "4", "5"))


def verify_trials():
    rows = read("tuning.csv")
    expected = "JIT Window Staged Parallel E F G E E E F E F E K K K".split()
    check([r["build"] for r in rows] == expected, "profile sequence")
    check(len(set(r["trial"] for r in rows)) == len(rows), "duplicate trial")
    counters = {}
    fields = {"process_cpu_ns": "cpu_s", "workers_ns": "gen_s",
              "codec_ns": "codec_s", "candidates_ns": "candidate_s"}
    for item in read("tuning-cpu.csv"):
        for k in fields:
            counters.setdefault((item["order"], item["side"], k), []).append(
                (float(item["elapsed_ms"]), int(item[k])))
    check(len(counters) == 2 * len(rows) * len(fields), "CPU sample coverage")
    for order, r in enumerate(rows, 1):
        check(int(r["order"]) == order and r["targets"] == "1024" and int(r["extra"]) >= 0, "trial or target")
        check(all(r[k] == "0" for k in ("mismatches", "recovery", "native_full")), "transport failure")
        for a, b in (("upload_bytes", "download_bytes"), ("through_first_bytes", "after_first_bytes")):
            check(int(r["total_bytes"]) == int(r[a]) + int(r[b]) and min(int(r[a]), int(r[b])) > 0, "payload")
        check(0 < float(r["first_ms"]) <= float(r["nearby_7x7_ms"]) <= float(r["all_ms"]), "timing order")
        length = float(r["cpu_window_ms"])
        check(abs(float(r["all_ms"]) - length) < 75, "timer")
        check(int(r["frame_samples"]) > 0 and 0 < float(r["frame_p95_ms"]) <= float(r["frame_max_ms"]), "frames")
        total = 0
        for side, cores in (("server", 20), ("client", 10)):
            for field, key in fields.items():
                seconds = cpu_time(counters[(r["order"], side, field)], length)
                check(abs(seconds - float(r[side + "_" + key])) < .000002, "thread CPU")
                if key == "cpu_s":
                    check(abs(100000 * seconds / length / cores - float(r[side + "_cpu_pct"])) < .00001, "load")
                    total += seconds
        check(abs(total - float(r["combined_cpu_s"])) < .000002, "sum")
    return rows


def verify_audit():
    data = read("tuning-audit.csv")
    check([(r["profile"], r["phase"]) for r in data] == [(tag, phase) for tag in ("K", "F")
          for phase in ("pristine", "authority")], "phase order")
    for row in data:
        check(int(row["compared"]) == 1024 and
              int(row["different"]) == int(row["missing"]) == 0, "field audit")
        check(int(row["block_states"]) == 1024 * 24 * 4096 and
              int(row["biome_samples"]) == 1024 * 24 * 64, "field coverage")
    check(all(r["native_installs_checked"] == "1024" for r in data if r["phase"] == "authority"), "installed packets")


def client_stages():
    rows = read("stages.csv")
    stages = ("features", "noise", "biomes", "carvers", "surface")
    trials = {f"{tag}{i}" for tag in ("f", "k") for i in (1, 2, 3)}
    check({r["trial"] for r in rows} == trials, "stage trial coverage")
    for r in rows:
        check(r["side"] == "client" and r["interval"] in ("connection_to_first", "first_to_target"), "stage interval")
        check(int(r["count"]) > 0 and abs(float(r["mean_wall_ms"]) * int(r["count"]) -
              float(r["sum_wall_ms"])) <= .051 + .000051 * int(r["count"]), "stage sum")
    values = {}
    for tag in ("F", "K"):
        for stage in stages:
            known = [r for r in rows if r["trial"].startswith(tag.lower()) and
                     r["interval"] == "first_to_target" and r["stage"] == stage]
            check(len(known) == len({r["trial"] for r in known}) == 3, "stage samples")
            values[tag, stage] = (median(int(r["count"]) for r in known),
                                  median(float(r["sum_wall_ms"]) for r in known) / 1000)
    return values


def evaluate():
    rows = verify_trials()
    verify_audit()
    client_stages()
    controls = {blocks: native.evaluate(blocks)[1] for blocks in BLOCKS}
    results, failures = {}, {}
    for tag, (count, *params) in PROFILES.items():
        group = [r for r in rows if r["build"] == tag]
        check(len(group) == count and all([int(r[k]) for k in ("server_workers", "client_workers", "window",
              "baseline_slots")] == params for r in group), "profile dimensions")
        med = {k: median(float(r[k]) for r in group) for k in native.KEYS + ("server_cpu_pct", "client_cpu_pct")}
        results[tag] = med
        misses = []
        for blocks, data in controls.items():
            old, control = data["0.1.2"], data["C2ME"]
            misses.extend(("/".join(blocks), "0.1.2", k) for k in COST if med[k] >= old[k])
            misses.extend(("/".join(blocks), "C2ME", k) for k in SPEED if med[k] >= control[k])
            if med["total_bytes"] > control["total_bytes"] * 0.4:
                misses.append(("/".join(blocks), "C2ME", "60% traffic reduction"))
        if any(int(r["tick_warnings"]) for r in group):
            misses.append(("any", "runtime", "tick warnings"))
        if any(r["client_power_before"] != "AC" or r["client_power_after"] != "AC" for r in group):
            misses.append(("any", "power", "AC endpoints"))
        failures[tag] = misses
    return results, failures


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--require-improvement", action="store_true")
    options = parser.parse_args()
    results, failures = evaluate()
    for name, med in results.items():
        print(name, "medians")
        for k, value in med.items():
            print(f"{k:24} {value:12.3f}")
        for blocks, baseline, k in failures[name]:
            print("Miss", blocks, baseline, k)
    if all(failures.values()):
        print("HOLD. No profile meets both cost and speed requirements.")
        if options.require_improvement:
            raise SystemExit(1)
    else:
        print("Review individual trials and stability before considering any release.")
