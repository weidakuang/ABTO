"""Recompute the published comparisons from recorded trial data using Python 3."""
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
    check(len(paths) == 35, "Unexpected file count")


def verify_audit():
    expected = {(phase, x, z) for phase in ("pristine", "authority")
                for x in range(65520, 65552) for z in range(65520, 65552)}
    with (DATA / "audit/equality.tsv").open() as f:
        for row in csv.DictReader(f, delimiter="\t"):
            expected.remove((row["phase"], int(row["x"]), int(row["z"])))
            check(row["equal"] == "1" and row["client_sha256"] == row["server_sha256"],
                  "Snapshot digest mismatch")
    check(not expected, "Incomplete snapshot record")
    for fields in load("audit/independent-fields.json").values():
        check(fields["compared"] == 1024 and not fields["different"]
              and not fields["server_snapshot_missing"], "Field mismatch")
    print("2,048 matching snapshot pairs across two checkpoints")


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
    for entry in table:
        row = names[entry["name"]]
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
    reduction("Elapsed time reduction vs singleplayer", lambda r: r["all_s"], "l")


if __name__ == "__main__":
    main()
