"""Recompute the four-stack comparison from the published measurements."""
import argparse
import bisect
import csv
import hashlib
import io
import math
from collections import defaultdict
from pathlib import Path
from statistics import median

HERE = Path(__file__).resolve().parent
STACKS = ("Vanilla", "Forge", "C2ME", "ABTO")
PHASES = ("join", "teleport", "reconnect")
ORDERS = (
    ("Vanilla", "ABTO", "C2ME", "Forge"),
    ("C2ME", "Forge", "ABTO", "Vanilla"),
    ("Forge", "C2ME", "Vanilla", "ABTO"),
    ("ABTO", "Vanilla", "Forge", "C2ME"),
)
RAW = ("trials.csv", "cpu.csv", "server-events.csv", "sessions.csv")
METRICS = (
    "first_ms", "visible_ms", "near_ms", "all_ms", "after_first_ms", "after_near_ms", "targets_per_s", "extra", "down_B", "up_B",
    "total_B", "up_pct", "first_B", "first_up_B", "near_B", "near_up_B", "after_first_B", "after_near_B", "per_target_B", "per_installed_B",
    "native_full", "server_cpu_s", "client_cpu_s", "combined_cpu_s", "server_cpu_pct",
    "client_cpu_pct", "server_cpu_ms_per_target", "client_cpu_ms_per_target",
    "frames", "frame_median_ms", "frame_p95_ms", "frame_max_ms",
    "server_gc_pauses", "server_gc_sum_ms", "server_gc_max_ms", "server_tick_mean_peak_ms",
)


def check(ok, label):
    if not ok:
        raise ValueError(label)


def read(name):
    with (HERE / name).open(encoding="utf-8", newline="") as handle:
        return list(csv.DictReader(handle))


def interpolate(samples, t):
    i = bisect.bisect_left(samples, (t, -1))
    if i < len(samples) and samples[i][0] == t:
        return samples[i][1]
    check(0 < i < len(samples), "CPU samples do not bracket the measurement")
    (a, before), (b, after) = samples[i-1:i+1]
    return before + (after - before) * (t - a) / (b - a)


def calculate():
    sessions = read("sessions.csv")
    trials = read("trials.csv")
    order = [stack.lower() + str(i) for i, group in enumerate(ORDERS, 1) for stack in group]
    check([x["trial"] for x in sessions] == order, "Incomplete or reordered blocks")
    check([(r["trial"], r["phase"]) for r in trials] ==
          [(name, phase) for name in order for phase in PHASES], "Phase coverage")
    check(all(set(x) == set(STACKS) for x in zip(*ORDERS)), "Launch positions")
    for s in sessions:
        check(s["ac_start"] == "1", "Unexpected power state")
        check((s["joins"], s["online_checks"]) == ("2", "3"), "Connection checks")
    clocks, events = defaultdict(list), defaultdict(list)
    for row in read("cpu.csv"):
        pair = row["trial"], row["side"]
        t, v = float(row["t_ms"]), int(row["cpu_ns"])
        a = clocks[pair]
        check(not a or (a[-1][0] < t and a[-1][1] <= v), "Nonmonotonic CPU counter")
        a.append((t, v))
    check(set(clocks) == {(k, v) for k in order for v in ("server", "client")}, "CPU streams")
    for row in read("server-events.csv"):
        check(row["event"] in ("tick", "gc"), "Unknown server event")
        events[row["trial"]].append((row["event"], float(row["t_ms"]), int(row["duration_ns"])))
    check(set(events) == set(order), "Missing JFR event stream")
    output = []
    last_stop = {}
    for source in trials:
        name = source["trial"]
        index = order.index(name)
        check(int(source["order"]) == index+1 and int(source["block"]) == index//4+1
              and source["server"] == ORDERS[index//4][index%4], "Server and block labels")
        keys = ("trial", "order", "block", "server", "phase")
        r = {k: v if k in keys or v == "" else float(v) for k, v in source.items()}
        check(all(math.isfinite(x) and x >= 0 for x in r.values() if isinstance(x, float)), name)
        check(r["targets"] == 256 and 0 < r["first_ms"] <= r["near_ms"] <= r["all_ms"], name)
        if r["phase"] == "teleport":
            check(r["visible_ms"] == "", "Teleport has no new connection")
        else:
            check(0 < r["visible_ms"] <= r["all_ms"], "Player chunk readiness")
        check(0 < r["frames"] and r["frame_median_ms"] <= r["frame_p95_ms"] <= r["frame_max_ms"], name)
        check((r["native_full"] == 0) == (r["server"] == "ABTO"), "Unexpected full packet path")
        lo, hi = r["stop_ms"] - r["all_ms"], r["stop_ms"]
        check(lo > last_stop.get(name, -1), "Overlapping phase windows")
        last_stop[name] = hi
        r["total_B"] = r["down_B"] + r["up_B"]
        check(0 < r["first_B"] <= r["near_B"] <= r["total_B"], "Traffic boundary")
        check(0 <= r["first_up_B"] <= r["near_up_B"] <= r["up_B"], "Upload boundary")
        check(0 <= r["first_B"] - r["first_up_B"] <= r["near_B"] - r["near_up_B"]
              <= r["down_B"], "Download boundary")
        r["up_pct"] = 100 * r["up_B"] / r["total_B"]
        for mark in ["first", "near"]:
            r["after_" + mark + "_B"] = r["total_B"] - r[mark + "_B"]
            r["after_" + mark + "_ms"] = r["all_ms"] - r[mark + "_ms"]
        r["per_target_B"] = r["total_B"] / r["targets"]
        r["per_installed_B"] = r["total_B"] / (r["targets"] + r["extra"])
        r["targets_per_s"] = 1000 * r["targets"] / r["all_ms"]
        for side, cores in (("server", 20), ("client", 10)):
            stream = clocks[name, side]
            cpu = (interpolate(stream, hi) - interpolate(stream, lo)) / 1e9
            r[side + "_cpu_s"] = cpu
            r[side + "_cpu_pct"] = 100000 * cpu / (cores * r["all_ms"])
            r[side + "_cpu_ms_per_target"] = 1000 * cpu / r["targets"]
        r["combined_cpu_s"] = r["client_cpu_s"] + r["server_cpu_s"]
        gc, ticks = [], []
        for kind, t, ns in events[name]:
            if kind == "gc":
                overlap = min(hi, t + ns / 1e6) - max(lo, t)
                if overlap > 0:
                    gc.append(overlap)
            elif lo <= t < hi:
                ticks.append(ns / 1e6)
        r["server_gc_pauses"] = len(gc)
        r["server_gc_sum_ms"] = math.fsum(gc)
        r["server_gc_max_ms"] = max(gc, default=0)
        r["server_tick_mean_peak_ms"] = max(ticks) if ticks else ""
        output.append(r)
    return output


def aggregate(output):
    summaries, contrasts = [], []
    for phase in PHASES:
        by_server = {s: [r for r in output if r["phase"] == phase and r["server"] == s]
                     for s in STACKS}
        for metric in METRICS:
            values = {}
            for stack in STACKS:
                a = [r[metric] for r in by_server[stack]]
                values[stack] = a
                good = [x for x in a if x != ""]
                if good:
                    summaries.append(dict(phase=phase, server=stack, metric=metric, n=len(good),
                                          minimum=min(good), median=median(good), maximum=max(good)))
            for control in STACKS[:-1]:
                a, b = values["ABTO"], values[control]
                if "" in a or "" in b:
                    continue
                change = 100 * (median(a) / median(b) - 1) if median(b) else ""
                contrasts.append(dict(phase=phase, reference=control, metric=metric,
                                      abto_median=median(a), reference_median=median(b),
                                      change_pct=change, lower_blocks=sum(x < y for x, y in zip(a, b)),
                                      tied_blocks=sum(x == y for x, y in zip(a, b))))
    return summaries, contrasts


def window_sums(output):
    totals = []
    for i in range(0, len(output), len(PHASES)):
        group = output[i:i+len(PHASES)]
        first = group[0]
        check(len({row["trial"] for row in group}) == 1, "Mixed trials")
        result = {k: first[k] for k in ("trial", "order", "block", "server")}
        for key in ("targets", "extra", "all_ms", "down_B", "up_B", "total_B",
                    "server_cpu_s", "client_cpu_s", "combined_cpu_s"):
            result[key] = math.fsum(row[key] for row in group)
        totals.append(result)
    return totals


def encode(rows):
    buf = io.StringIO()
    writer = csv.DictWriter(buf, fieldnames=list(rows[0]), lineterminator="\n")
    writer.writeheader()
    for row in rows:
        writer.writerow({k: round(v, 6) if isinstance(v, float) else v for k, v in row.items()})
    return buf.getvalue().encode("utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="rebuild derived files from the four input files")
    args = parser.parse_args()
    output = calculate()
    summary, contrasts = aggregate(output)
    products = {"measured.csv": encode(output), "summary.csv": encode(summary),
                "comparisons.csv": encode(contrasts), "windows.csv": encode(window_sums(output))}
    inputs = {p: (HERE / p).read_bytes() for p in RAW}
    lines = [hashlib.sha256(v).hexdigest() + "  " + k for k, v in {**inputs, **products}.items()]
    products["SHA256SUMS"] = ("\n".join(lines) + "\n").encode("ascii")
    for name, data in products.items():
        if args.write:
            (HERE / name).write_bytes(data)
        else:
            check((HERE / name).read_bytes() == data, name + " differs from the recomputed results")
    print(f"{len(output)} phase measurements across {len(ORDERS)*len(STACKS)} independent worlds")
    print("Phase       Server       Total B  First ms    All ms   Server s   Client s")
    for phase in PHASES:
        for stack in STACKS:
            values = {r["metric"]: r["median"] for r in summary if r["phase"] == phase and r["server"] == stack}
            print(f"{phase:<11} {stack:<9} {values['total_B']:>9,.0f} {values['first_ms']:9.1f} "
                  f"{values['all_ms']:9.1f} {values['server_cpu_s']:10.2f} {values['client_cpu_s']:10.2f}")


if __name__ == "__main__":
    main()
