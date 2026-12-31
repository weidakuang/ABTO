"""Recompute ABTO protocol 15 measurements offline from the recorded windows."""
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
    required = {"trials.csv", "historical_vanilla.csv", "pairs.tsv", "prior-run.json", "fields.json"}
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
    with (ROOT / "pairs.tsv").open() as f:
        for pair in csv.DictReader(f, delimiter="\t"):
            coords.remove((pair["phase"], int(pair["x"]), int(pair["z"])))
            check(pair["equal"] == "1" and pair["client_sha256"] == pair["server_sha256"],
                  "same-session pair mismatch")
    check(not coords, "missing coordinates")
    fields = json.loads((ROOT / "fields.json").read_text())
    check(set(fields) == {"pristine", "authority"}, "audit stages")
    for rec in fields.values():
        check(rec["compared"] == 1024 and not rec["different"] and not rec["server_snapshot_missing"],
              "fields")
    prior = json.loads((ROOT / "prior-run.json").read_text())
    check(prior["state_registry_equal"] and prior["phases"]["pristine"]["different"] == 0,
          "cross-run generation")
    print("1,024 distinct coordinates, 2,048 matching pairs in one session")
    print("Independent sessions, differing post-simulation chunks", prior["phases"]["authority"]["different"])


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
    groups = {name: [r for r in rows if r["group"] == name] for name in ("v14", "v15", "v15_tuned", "v14_tuned")}
    for name, group in groups.items():
        check(len(group) == 3, f"expected three {name} runs")
        check(len({(r["server_sha256"], r["client_sha256"]) for r in group}) == 1, "mixed binaries")
    for side in ("client", "server"):
        for version in ("v14", "v15"):
            check(groups[version][0][side + "_sha256"] == groups[version + "_tuned"][0][side + "_sha256"],
                  "different jars in tuning test")
    with (ROOT / "historical_vanilla.csv").open() as file:
        vanilla = list(csv.DictReader(file))
    check(len(vanilla) == 3 and all(r["transport"] == "tcp-loopback" and int(r["installed"]) == 1024
                                     for r in vanilla), "historical multiplayer")
    prior = median(int(r["download"]) + int(r["upload"]) for r in vanilla)
    print(f"Historical multiplayer payload: {prior} bytes. V15 reduction "
          f"{100*(1-median(int(r['total']) for r in groups['v15'])/prior):.2f}%")
    print("                 Protocol 14  Protocol 15    15 tuned     14 tuned    default diff   tuned diff")
    for key in ("total","download","upload","tls","server_cpu","codec_cpu","generation_cpu","client_cpu",
                "first_ms","near_ms","all_ms"):
        v = [median(float(r[key]) for r in g) for g in groups.values()]
        print(f"{key:16s} {v[0]:12.2f} {v[1]:12.2f} {v[2]:12.2f} {v[3]:12.2f}    "
              f"{100*(v[1]/v[0]-1):+6.2f}%   {100*(v[2]/v[3]-1):+8.2f}%")


if __name__ == "__main__":
    checksum_files()
    verify_audit()
    results()
