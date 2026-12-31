"""Recompute ABTO protocol 16 measurements offline from the recorded windows."""
import bisect
import csv
import hashlib
import json
import math
from pathlib import Path
from statistics import median

ROOT = Path(__file__).resolve().parent


def check(condition, detail):
    if not condition:
        raise ValueError(detail)


def checksum_files():
    files = set()
    for line in (ROOT / "SHA256SUMS").read_text().splitlines():
        digest, name = line.split("  ", 1)
        path = (ROOT / name).resolve()
        check(ROOT in path.parents and path not in files, name)
        check(hashlib.sha256(path.read_bytes()).hexdigest() == digest, name)
        files.add(path)
    required = {"trials.csv", "pressure.csv", "traffic.csv", "historical_vanilla.csv", "pairs.tsv", "pristine-v15.tsv", "prior-run.json", "fields.json"}
    required.update(f"samples/{r['trial']}-{side}.csv" for r in read_rows()
                    for side in ("server", "client"))
    check({f.relative_to(ROOT).as_posix() for f in files} == required, "record set")


def read_rows():
    with (ROOT / "trials.csv").open(encoding="utf-8") as f:
        return list(csv.DictReader(f))


def cpu(row, side):
    with (ROOT / "samples" / f"{row['trial']}-{side}.csv").open() as f:
        sample = [{k: int(v) for k, v in p.items()} for p in csv.DictReader(f)]
    stamps = [p["epoch_ms"] for p in sample]
    start, end = int(row["start_ns"]) / 1e6, int(row["end_ns"]) / 1e6
    check(0 < start < end and abs((end - start) - float(row["all_ms"])) < 60, "timer")
    check(stamps[0] <= start and stamps[-1] >= end - 270, "coverage")
    check(all(0 < b - a < 1000 for a, b in zip(stamps, stamps[1:])), "sampling")
    check(max(p["workers"] for p in sample if start <= p["epoch_ms"] <= end)
          == (4 if side == "server" else 5), "world generation workers")

    def at(ms, key):
        i = max(1, min(len(stamps) - 1, bisect.bisect_right(stamps, ms)))
        fraction = (ms - stamps[i-1]) / (stamps[i] - stamps[i-1])
        return (sample[i-1][key] + fraction * (sample[i][key] - sample[i-1][key])) / 1e9

    first = int(row["first_ns"]) / 1e6
    check(start < first < end and abs((first - start) - float(row["first_ms"])) < 60, "first chunk")
    for event in ("visible", "near"):
        value = int(row[event + "_ns"]) / 1e6
        check(start < value <= end and abs(value - start - float(row[event + "_ms"])) < 60, event)
    check(math.isclose(float(row[side + "_cpu"])*10000/(end-start), float(row[side + "_avg_pct"]), abs_tol=1e-6), "CPU share")
    check(math.isclose(at(first, "jvm_ns") - at(start, "jvm_ns"), float(row[side + "_first"]), abs_tol=1e-6), "first CPU")
    check(math.isclose(sample[-1]["jvm_ns"] / 1e9, float(row[side + "_last"]), abs_tol=1e-6), "last CPU")
    check(all(p["visible"] == 10 for p in sample), "processor count")
    fields = {side + "_cpu": "jvm_ns"}
    if side == "server":
        fields.update(generation_cpu="workers_ns", codec_cpu="codec_ns")
    for label, key in fields.items():
        check(all(a[key] <= b[key] for a, b in zip(sample, sample[1:])), key)
        check(math.isclose(at(end, key) - at(start, key), float(row[label]), abs_tol=1e-6),
              row["trial"] + " " + label)


def verify_audit():
    coords = {(phase, x, z) for phase in ("pristine", "authority")
              for x in range(65520, 65552) for z in range(65520, 65552)}
    with (ROOT / "pristine-v15.tsv").open() as f:
        old = {(p["x"], p["z"]): p["server_sha256"] for p in csv.DictReader(f, delimiter="\t")}
    check(len(old) == 1024, "protocol 15 coverage")
    with (ROOT / "pairs.tsv").open() as f:
        for pair in csv.DictReader(f, delimiter="\t"):
            if pair["phase"] == "pristine":
                check(pair["server_sha256"] == old.pop((pair["x"], pair["z"])), "cross-version digest")
            coords.remove((pair["phase"], int(pair["x"]), int(pair["z"])))
            check(pair["equal"] == "1" and pair["client_sha256"] == pair["server_sha256"],
                  "same-session pair mismatch")
    check(not coords and not old, "missing coordinates")
    fields = json.loads((ROOT / "fields.json").read_text())
    check(set(fields) == {"pristine", "authority"}, "audit stages")
    for rec in fields.values():
        check(rec["block_states_compared"] == 98304 * 1024 and rec["biomes_compared"] == 1536 * 1024, "volume")
        check(rec["compared"] == 1024 and not rec["different"] and not rec["server_snapshot_missing"],
              "fields")
    prior = json.loads((ROOT / "prior-run.json").read_text())
    check(prior["state_registry_equal"] and prior["phases"]["pristine"]["different"] == 0,
          "cross-run generation")
    check(prior["phases"]["pristine"]["counts"]["compared"] == 1024, "prior run")
    print("1,024 identical initial digests across versions")
    print("1,024 distinct coordinates, 2,048 matching pairs in one session")
    print("Independent sessions, differing post-simulation chunks", prior["phases"]["authority"]["different"])


def memory(trials):
    with (ROOT / "pressure.csv").open() as f:
        rows = list(csv.DictReader(f))
    indexed = {(r["trial"], r["side"]): r for r in rows}
    required = {(r["trial"], side) for r in trials for side in ("server", "client")}
    check(set(indexed) == required and len(rows) == len(required), "JFR coverage")
    for r in rows:
        check(0 < int(r["longest_gc_pause_ns"]) <= int(r["total_gc_pause_ns"]), "GC pauses")
        check(all(int(r[key]) > 0 for key in ("allocation_samples", "heap_samples", "gc_count")), "JFR samples")
        check(0 < int(r["peak_heap_at_gc_bytes"]) <= 3 * 1024**3, "heap")
    print("Interleaved JFR counters")
    for field in ("sampled_allocation_bytes", "total_gc_pause_ns", "peak_heap_at_gc_bytes", "longest_gc_pause_ns"):
        sides = ("server", "client", "pair") if field in ("sampled_allocation_bytes", "total_gc_pause_ns") else ("server", "client")
        for side in sides:
            keys = ("server", "client") if side == "pair" else (side,)
            a, b = (median(sum(int(indexed[r["trial"], k][field]) for k in keys)
                           for r in trials if r["group"] == version) for version in ("v15", "v16"))
            check(a > 0 and b > 0, field)
            print(f"{field:26s} {side:6s} {a:12d} {b:12d} {100*(b/a-1):+7.2f}%")


def results():
    rows = read_rows()
    check(len(rows) == len({r["trial"] for r in rows}), "trial identity")
    for r in rows:
        check(int(r["download"]) + int(r["upload"]) == int(r["total"]), "bytes")
        check(int(r["mismatches"]) == int(r["full_packets"]) == 0, "failed verification or fallback")
        check(int(r["installed"]) == 1024 and int(r["matched"]) >= 1024, "target")
        for side in ("client", "server"):
            cpu(r, side)
        r["tls"] = int(r["tls_to_client"]) + int(r["tls_to_server"])
        count = int(r["installed"]) + int(r["extra"])
        check(math.isclose(float(r["total"]) / count, float(r["per_installed_bytes"])), "payload per chunk")
        check(math.isclose(1000 * float(r["pair_cpu"]) / count, float(r["per_installed_ms_cpu"])), "CPU per chunk")
        check(math.isclose(float(r["all_ms"]) - float(r["first_ms"]), float(r["post_first_ms"])), "after first")
        check(math.isclose(float(r["pair_last"]) - float(r["pair_cpu"]), float(r["outside_cpu"])), "outside")
        check(0 < int(r["first_bytes"]) <= int(r["total"]), "first chunk traffic")
        for suffix in ("cpu", "first", "last", "avg_pct"):
            check(math.isclose(float(r["pair_" + suffix]), float(r["server_" + suffix])
                               + float(r["client_" + suffix]), abs_tol=1e-6), "combined CPU")
    groups = {name: [r for r in rows if r["group"] == name] for name in ("v15", "v16")}
    for name, group in groups.items():
        check(len(group) == 6, name)
        check(len({(r["server_sha256"], r["client_sha256"]) for r in group}) == 1, "mixed binaries")
    check(len(rows) == 15 and sum(r["group"] == "audit" for r in rows) == 1, "trial count")
    for r in rows:
        if r["group"] == "audit":
            for side in ("client", "server"):
                check(r[side + "_sha256"] == groups["v16"][0][side + "_sha256"], "audit build")
    check([r["group"] for r in rows[-6:]] == ["v15","v16","v16","v15","v15","v16"], "test order")
    check([r for r in rows if r["phase"] == "interleaved"] == rows[-6:], "sequence")
    check(len({r["power"] for r in rows[-6:]}) == 1 and rows[-1]["power"] in {"AC","battery"}, "power")
    check(all(int(a["end_ns"]) < int(b["start_ns"]) for a,b in zip(rows, rows[1:])), "overlap or bad timestamps")
    with (ROOT / "historical_vanilla.csv").open() as file:
        vanilla = list(csv.DictReader(file))
    check(len(vanilla) == 3 and all(r["transport"] == "tcp-loopback" and int(r["installed"]) == 1024
                                     for r in vanilla), "historical multiplayer")
    prior = median(int(r["download"]) + int(r["upload"]) for r in vanilla)
    print(f"Historical Forge multiplayer payload {prior} bytes. V16 reduction "
          f"{100*(1-median(int(r['total']) for r in groups['v16'][3:])/prior):.2f}%")
    for title, scope in (("Exploratory, power varied", slice(0,3)), ("Interleaved 3 per build", slice(3,None))):
        print(title, "    protocol 15   protocol 16    change")
        for key in ("first_ms","visible_ms","near_ms","post_first_ms","all_ms","frame_p95_ms","total","download","upload","tls","first_bytes",
                    "server_cpu","client_cpu","pair_cpu","server_first","client_first","pair_first",
                    "generation_cpu","codec_cpu","server_last","client_last","pair_last","outside_cpu",
                    "server_avg_pct","client_avg_pct","pair_avg_pct","extra","per_installed_bytes",
                    "per_installed_ms_cpu","other_cpu_percent"):
            a, b = (median(float(r[key]) for r in g[scope]) for g in groups.values())
            print(f"{key:18s} {a:12.2f} {b:12.2f}  {100*(b/a-1):+7.2f}%")

    memory(rows[-6:])


if __name__ == "__main__":
    checksum_files()
    verify_audit()
    results()
