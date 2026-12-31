"""Recompute the published comparisons from recorded trial data using Python 3."""
import bisect
import csv
import hashlib
import json
import math
import statistics
from pathlib import Path

DATA = Path(__file__).resolve().parent / "x64-arm64"


def check(ok, message):
    if not ok:
        raise ValueError(message)


def load(name):
    return json.loads((DATA / name).read_text(encoding="utf-8"))


def verify_files():
    paths = set()
    for line in (DATA / "SHA256SUMS").read_text().splitlines():
        digest, name = line.split("  ", 1)
        path = (DATA / name).resolve()
        check(DATA in path.parents and path not in paths, name)
        check(hashlib.sha256(path.read_bytes()).hexdigest() == digest, name)
        paths.add(path)
    check(len(paths) == 36, "Unexpected file count")


def verify_audit():
    expected = {(phase, x, z) for phase in ("pristine", "authority")
                for x in range(65520, 65552) for z in range(65520, 65552)}
    with (DATA / "audit/equality.tsv").open() as f:
        for row in csv.DictReader(f, delimiter="\t"):
            expected.remove((row["phase"], int(row["x"]), int(row["z"])))
            check(row["equal"] == "1" and row["client_sha256"] == row["server_sha256"],
                  "Snapshot digest mismatch")
    check(not expected, "Incomplete snapshot record")
    independent = load("audit/independent-fields.json")
    check(set(independent) == {"pristine", "authority"}, "Missing field audit phase")
    for fields in independent.values():
        check(fields["compared"] == 1024 and not fields["different"]
              and not fields["server_snapshot_missing"], "Field mismatch")
    phases = load("audit/arm-compare.json")["phases"]
    check(all(p["counts"]["compared"] == 1024 for p in phases.values())
          and phases["pristine"]["different"] == 0 and phases["authority"]["different"] == 139,
          "Cross-session counts")
    print("Same session: 1,024 unique chunks x 2 checkpoints, 2,048 matching snapshot pairs")
    print("Independent sessions: 0 initial and 139 post-simulation differences out of 1,024")


def verify_window(row, window):
    name = row["name"]
    events = window["client_epoch_ns"]
    start, end = (events[k] / 1e6 for k in ("start", "installed_target"))
    check(0 < end - start and abs(end - start - 1000 * row["all_s"]) < 75,
          f"{name} JFR window")
    for key, metric in [("first_chunk", "first_s"), ("visible_player_chunk", "visible_s"),
                        ("nearby_7x7_ready", "near_s"), ("installed_target", "all_s")]:
        event, = [e for e in row["milestones"] if e["event"] == key]
        check(math.isclose(event["milliseconds"] / 1000, row[metric]), f"{name} {key}")
        check(abs(events[key] / 1e6 - start - event["milliseconds"]) < 75, f"{name} {key} JFR")
    if row["mode"] == "local":
        return
    probes = [window[k] for k in ("before", "after")]
    check(all(len(samples) == 5 for samples in probes), f"{name} clock probes")
    offset = statistics.mean(min(samples, key=lambda s: s["rtt_ms"])["remote_minus_local_ms"]
                             for samples in probes)
    check(math.isclose(row["clock_offset_ms"], offset), f"{name} clock alignment")
    for side in ("server", "client"):
        with (DATA / "cpu" / f"{name}-{side}.csv").open() as f:
            data = [{k: int(v) for k, v in x.items()} for x in csv.DictReader(f)]
        times = [x["epoch_ms"] - (offset if side == "server" else 0) for x in data]
        check(times[0] <= start and times[-1] >= end - 300 and
              all(0 < b - a < 1500 for a, b in zip(times, times[1:])), f"{name} {side} sampling")
        check(all(x["visible"] == row[side]["visible"] for x in data), f"{name} {side} CPUs")

        def at(ms):
            hi = max(1, min(len(data) - 1, bisect.bisect_left(times, ms)))
            lo = hi - 1
            fraction = (ms - times[lo]) / (times[hi] - times[lo])
            return data[lo]["jvm_ns"] + (data[hi]["jvm_ns"] - data[lo]["jvm_ns"]) * fraction

        seconds = (at(end) - at(start)) / 1e9
        percent = 100 * seconds / ((end - start) / 1000) / data[0]["visible"]
        check(math.isclose(seconds, row[side]["cpu_s"], abs_tol=1e-6) and
              math.isclose(percent, row[side]["cpu_pct"], abs_tol=1e-6), f"{name} {side} CPU")
        if row["mode"] == "abto":
            observed = max(x["workers"] for x, t in zip(data, times) if start <= t <= end)
            check(observed == row[side]["workers"], f"{name} {side} workers")


def main():
    verify_files()
    verify_audit()
    data = load("metrics.json")
    names = {r["name"]: r for r in data}
    check(len(data) == len(names) == len({r["trial"] for r in data}) == 11, "Trial count")
    check(names["a1"]["packet_fields"] == 1024, "Native packet fields")
    with (DATA / "trials.csv").open(encoding="utf-8-sig") as f:
        table = list(csv.DictReader(f))
    check(len(table) == len({r["name"] for r in table}) == 11, "CSV count")
    windows = load("windows.json")
    check(set(windows) == set(names) == {r["name"] for r in table}, "Missing measurement window")
    for entry in table:
        row = names[entry["name"]]
        verify_window(row, windows[row["name"]])
        end = row["milestones"][-1]
        check(end["event"] == "installed_target" and end["installed"] == 1024, "Target")
        check(math.isclose(row["all_s"], end["milliseconds"] / 1000)
              and math.isclose(float(entry["all_s"]), row["all_s"]), "Elapsed time")
        if row["mode"] == "local":
            check(not row["fresh"]["existing"] and row["fresh"]["checked_regions"], "World")
            continue
        check(int(entry["total"]) == row["total"] == row["rx"] + row["tx"]
              == end["tcp_payload_received_bytes"] + end["tcp_payload_sent_bytes"], "Payload")
        if row["mode"] == "abto":
            check(not row["mismatch"] and row["net_full"] == 0 and row["no_early_void"],
                  "Unexpected synchronization outcome")
            check(row["trace"]["server"]["strict_match"] >= 1024, "Strict verification")
    groups = {}
    for tag, mode in [("l", "local"), ("v", "vanilla"), ("f", "abto")]:
        trials = [names[tag + str(i)] for i in (1, 2, 3)]
        check(all(r["mode"] == mode and not r.get("audit") for r in trials), "Mode")
        if tag == "f":
            check(all(r["server"]["workers"] == 4 and r["client"]["workers"] == 5
                      for r in trials), "Worker settings")
        groups[tag] = trials
        print(mode, "median first / 7x7 / target (s)",
              *(f"{statistics.median(r[k] for r in trials):.2f}"
                for k in ("first_s", "near_s", "all_s")))

    def reduction(label, metric, baseline="v"):
        def median(group):
            return statistics.median(map(metric, groups[group]))
        print(label, f"{100 * (1 - median('f') / median(baseline)):.2f}%")

    reduction("TCP payload reduction vs vanilla multiplayer", lambda r: r["total"])
    reduction("Server CPU time reduction vs vanilla multiplayer", lambda r: r["server"]["cpu_s"])
    client_ratio = (statistics.median(r["client"]["cpu_s"] for r in groups["f"]) /
                    statistics.median(r["client"]["cpu_s"] for r in groups["v"]))
    print(f"Client CPU time relative to vanilla multiplayer {client_ratio:.2f}x")
    reduction("Elapsed time reduction vs singleplayer", lambda r: r["all_s"], "l")


if __name__ == "__main__":
    main()
