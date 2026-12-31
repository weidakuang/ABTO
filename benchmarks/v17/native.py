#!/usr/bin/env python3
"""Verify the two-host rotation, process counters and field audit. No network access."""
import argparse
from statistics import median
from compare import read, check, cpu_time

BUILDS = ("0.1.2", "P18", "C2ME")
KEYS = ("total_bytes", "download_bytes", "upload_bytes", "through_first_bytes", "after_first_bytes",
        "first_ms", "nearby_7x7_ms", "all_ms", "server_cpu_s", "client_cpu_s",
        "combined_cpu_s", "frame_p95_ms", "frame_max_ms")
ORDER = (BUILDS, ("C2ME", "0.1.2", "P18"), ("P18", "C2ME", "0.1.2"), ("C2ME", "0.1.2", "P18"), ("P18", "C2ME", "0.1.2"))


def evaluate(blocks=("1", "2", "3")):
    rows = read("native.csv")
    expected = [(str(i), name) for i, block in enumerate(ORDER, 1) for name in block]
    check([(r["block"], r["build"]) for r in rows] == expected, "native trial order")
    samples = {}
    for rec in read("native-cpu.csv"):
        samples.setdefault((rec["order"], rec["side"]), []).append(
            (float(rec["elapsed_ms"]), int(rec["process_cpu_ns"])))
    check(len(samples) == 30, "missing process counters")
    worker_samples = {}
    for rec in read("native-cpu.csv"):
        for field in ("workers_ns", "codec_ns", "candidates_ns"):
            if rec[field]:
                worker_samples.setdefault((rec["order"], rec["side"], field), []).append(
                    (float(rec["elapsed_ms"]), int(rec[field])))
    check(len(worker_samples) == 60, "worker sample coverage")
    for i, row in enumerate(rows, 1):
        def number(k):
            return float(row[k])
        check(int(row["order"]) == i and row["server_jvm"] == "stock", "variant")
        check(int(row["targets"]) == 1024 and int(row["extra"]) >= 0, "target")
        check(0 < number("first_ms") <= number("nearby_7x7_ms") <= number("all_ms"), "milestones")
        check(0 < number("frame_p95_ms") <= number("frame_max_ms") and number("frame_samples") > 0, "frame samples")
        for a, b in (("download_bytes", "upload_bytes"), ("through_first_bytes", "after_first_bytes")):
            check(min(int(row[a]), int(row[b])) > 0 and
                  int(row[a]) + int(row[b]) == int(row["total_bytes"]), "byte accounting")
        if row["build"] == "C2ME":
            check(int(row["native_full"]) >= 1024 and row["recovery"] == row["mismatches"] == "", "control")
        else:
            check(all(row[k] == "0" for k in ("native_full", "recovery", "mismatches")), "ABTO transport")
        end = number("cpu_window_ms")
        check(abs(end - number("all_ms")) < 75 and number("sync_rtt_ms") >= 0, "clock alignment")
        for side in ("client", "server"):
            cpu = cpu_time(samples[(str(i), side)], end)
            check(cpu > 0 and abs(number(side + "_cpu_s") - cpu) < 0.000002, "CPU counter mismatch")
            visible = 20 if side == "server" else 10
            check(abs(100000 * cpu / end / visible - number(side + "_cpu_pct")) < 0.00001, "occupancy")
            if row["build"] != "C2ME":
                for field, label in (("workers_ns", "gen_s"), ("codec_ns", "codec_s"), ("candidates_ns", "candidate_s")):
                    secs = cpu_time(worker_samples[(str(i), side, field)], end)
                    check(abs(number(side + "_" + label) - secs) < 0.000002, "worker CPU")
        check(abs(number("server_cpu_s") + number("client_cpu_s") - number("combined_cpu_s")) < 0.000002,
              "total process time")
    audit = read("native-audit.csv")
    check([r["phase"] for r in audit] == ["pristine", "authority"], "audit phases")
    for row in audit:
        check(int(row["compared"]) == 1024 and int(row["different"]) == int(row["missing"]) == 0, "field audit")
        check(int(row["block_states"]) == 1024 * 24 * 4096 and
              int(row["biome_samples"]) == 1024 * 24 * 64, "coverage")
    rows = [r for r in rows if r["block"] in blocks]
    check(len(rows) == 3 * len(blocks), "missing block")
    metrics = {b: {k: median(float(r[k]) for r in rows if r["build"] == b) for k in KEYS} for b in BUILDS}
    failures = {b: [k for k in KEYS if metrics["P18"][k] >= metrics[b][k]] for b in ("0.1.2", "C2ME")}
    for b in failures:
        if any(r["build"] == "P18" and int(r["tick_warnings"]) for r in rows):
            failures[b].append("tick_warnings")
    return rows, metrics, failures


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--require-improvement", action="store_true")
    args = parser.parse_args()
    rows, metrics, failures = evaluate()
    print("Two hosts, 1024 targets, three planned trials each. Blocks 4 and 5 repeat blocks 2 and 3.")
    for record in read("native.csv"):
        if record["client_power_before"] != record["client_power_after"]:
            print("Client power changed in block", record["block"], record["build"])
    print("Metric                       0.1.2           P18          C2ME")
    for key in KEYS:
        print(f"{key:22}" + "".join(f"{metrics[b][key]:14.3f}" for b in BUILDS))
    _, repeat, issues = evaluate(("1", "4", "5"))
    print("Sensitivity check using blocks 1, 4 and 5")
    for key in KEYS:
        print(f"{key:22}" + "".join(f"{repeat[b][key]:14.3f}" for b in BUILDS))
    for b in failures:
        print("No improvement vs", b, ", ".join(failures[b]) or "none")
    if any(failures.values()) or any(issues.values()):
        print("HOLD. At least one measured median did not improve or a tick warning occurred.")
        if args.require_improvement:
            raise SystemExit(1)
    else:
        print("Check additional requirements and run variability before considering a release.")
