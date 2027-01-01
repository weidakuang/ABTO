"""Validate the measurements and print the Markdown tables in README.md."""
import csv
import itertools
import math
import re
from collections import Counter, defaultdict
from pathlib import Path
from statistics import median

ROOT = Path(__file__).resolve().parent
LABEL = {"c2me": "C2ME", "c2me4": "C2ME · 4", "p20": "Previous V5",
         "v5": "Revised V5", "v6": "Relief V6", "v6x4": "Relief V6 · 4"}
FULL = {"v6full": "Relief V6 · full", "v6fullx4": "Relief V6 · full · 4"}
NAMES = LABEL | FULL
RUNS = {0: {"c2me": 3, "c2me4": 3, "p20": 1, "v5": 1, "v6": 3, "v6x4": 3, "v6full": 3, "v6fullx4": 3},
        5: {"c2me": 1, "p20": 1, "v5": 1, "v6": 1},
        2: {"c2me": 1, "c2me4": 1, "p20": 1, "v5": 1, "v6": 1}}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def rows(name):
    with (ROOT / name).open(encoding="utf-8", newline="") as stream:
        return list(csv.DictReader(stream))


def groups(name):
    for index, (key, group) in enumerate(itertools.groupby(rows(name), lambda r: r["order"]), 1):
        sample = list(group)
        require(int(key) == index and len(sample) == 3, f"Incomplete sequence {key}")
        build = sample[0]["build"]
        require(build in NAMES and all(r["build"] == build for r in sample), "Build mismatch")
        yield build, sample


def summarize(sample):
    def total(field):
        return sum(float(row[field]) for row in sample)

    def peak(field):
        return max(float(row[field]) for row in sample)

    require([r["phase"] for r in sample] == ["join", "tp1", "tp2"], "Window order")
    for r in sample:
        require(r["seed"] == "0" and int(r["installed"]) >= 256, "Target coverage")
        require(0 < float(r["first"]) <= float(r["all"]), "Timing order")
        for field in ("frames", "p95", "scpu", "ccpu", "crss", "srss", "down", "up"):
            require(0 < float(r[field]) < math.inf, f"Invalid {field}")
    for field in ("down", "up"):
        for index, r in enumerate(sample):
            previous = int(sample[index - 1]["total_" + field]) if index else 0
            require(int(r["total_" + field]) >= previous + int(r[field]), "Byte counter reset")
    down, up = total("down"), total("up")
    last = sample[-1]
    return dict(first=float(sample[0]["first"]), seconds=total("all"), down=down, up=up,
                bytes=down+up, server=total("scpu"), client=total("ccpu"),
                cpu=total("scpu")+total("ccpu"), srss=peak("srss"), crss=peak("crss"),
                p95=peak("p95"), session=float(last["session_s"]),
                traffic=int(last["total_down"])+int(last["total_up"]))


def delivery():
    samples = defaultdict(list)
    for build, sample in groups("delivery.csv"):
        rate = int(sample[0]["Mbps"])
        require(all(int(row["Mbps"]) == rate for row in sample), "Rate mismatch")
        samples[rate, build].append(summarize(sample))
    require({k: len(v) for k, v in samples.items()} ==
            {(rate, b): n for rate, spec in RUNS.items() for b, n in spec.items()}, "Run counts")
    result = {}
    for rate, builds in RUNS.items():
        for b in builds:
            data = samples[rate, b]
            record = {k: median(s[k] for s in data) for k in data[0]}
            times = [s["seconds"] for s in data]
            record.update(n=len(data), low=min(times), high=max(times))
            result[rate, b] = record
    return result


def generation():
    result = {}
    for b, sample in groups("generation.csv"):
        require(b not in result, "Duplicate server run")
        for i, row in enumerate(sample):
            require(int(row["step"]) == i and int(row["center"]) == 65536+128*i, "Wrong region")
            for k in ("seconds", "cpu_s", "checks", "peak_MiB"):
                require(0 < float(row[k]) < math.inf, "Invalid server count")
        times = [float(r["seconds"]) for r in sample]
        result[b] = dict(times=times, seconds=sum(times), cpu=sum(float(r["cpu_s"]) for r in sample),
                         rss=max(int(r["peak_MiB"]) for r in sample))
    require(set(result) == set(LABEL), "Server builds")
    return result


def integrity():
    text = (ROOT / "checks.txt").read_text()
    records = re.findall(r"PRISTINE_DIGEST_PASS samples=768 digest=([0-9a-f]{64})", text)
    require(len(records) == 4 and records[0] == records[1] != records[2] == records[3], "Pristine digest")
    for check in ("VERIFIED_RECOVERY", "CACHE", "STRICT_TRANSFER", "DEMAND_ADMISSION", "READY_SELECTION"):
        require(text.count("ABTO_" + check + "_PASS") == 2, check)
    require("ABTO_AUTHORITY_DETERMINISM_PASS comparisons=18" in text, "Authority")
    arch = (ROOT / "architectures.txt").read_text()
    matches = re.findall(r"columns=327680 sha256=([0-9a-f]{64})", arch)
    require(len(matches) == 2 and matches[0] == matches[1], "Cross-JVM digest")
    for line in (ROOT / "calibration.txt").read_text().splitlines():
        rate, count, seconds, actual = map(float, line.split())
        require(count == 1_500_000 and abs(actual/rate - 1) < .01 and
                abs(count*8/seconds/1e6 - actual) < .01, "Pacer calibration")


def pretty(rate):
    return f"{rate} Mbps" if rate else "Open"


def tables():
    data, server = delivery(), generation()
    integrity()
    print("## End-to-end delivery\n")
    print("| Link | Build | Runs | Join first, s | All 768, s | Range, s | Targets/s | Down, MB | Up, MB | Both, MB |")
    print("|---|---|---:|---:|---:|---:|---:|---:|---:|---:|")
    for (rate, b), r in data.items():
        span = f"{r['low']:.3f}–{r['high']:.3f}" if r["n"] > 1 else "—"
        print(f"| {pretty(rate)} | {NAMES[b]} | {r['n']} | {r['first']:.3f} | {r['seconds']:.3f} | "
              f"{span} | {768/r['seconds']:.1f} | {r['down']/1e6:.3f} | {r['up']/1e6:.3f} | {r['bytes']/1e6:.3f} |")
    print("\n## Relative changes\n")
    print("A negative percentage means less time or fewer bytes. Throughput is the reference time divided by the candidate time.\n")
    print("| Link | Candidate | Reference | Throughput | All time | First time | Bytes | Server CPU | Client CPU | Combined CPU |")
    print("|---|---|---|---:|---:|---:|---:|---:|---:|---:|")
    for rate, profiles in RUNS.items():
        for candidate, ref in [("v6","c2me"),("v6","c2me4"),("v6x4","c2me4"),
                               ("v6full","c2me"),("v6fullx4","c2me4"),("v6full","v6"),("v6fullx4","v6x4"),
                               ("v6","p20"),("v6","v5"),("v5","p20"),("v5","c2me")]:
            if ref not in profiles or candidate not in profiles:
                continue
            a, b = data[rate, candidate], data[rate, ref]
            deltas = " | ".join(f"{a[k]/b[k]-1:+.2%}" for k in ("seconds","first","bytes","server","client","cpu"))
            print(f"| {pretty(rate)} | {NAMES[candidate]} | {LABEL[ref]} | {b['seconds']/a['seconds']:.2f}× | {deltas} |")
    print("\n## Process costs and entire connection\n")
    print("The last two columns include both gaps. The other columns cover timed windows. Each P95 value is the highest of three per-window P95 frame intervals, then the median across runs.\n")
    print("| Link | Build | Server CPU s | Client CPU s | Both CPU s | Server MiB | Client MiB | Max P95, ms | Session s | Session MB |")
    print("|---|---|---:|---:|---:|---:|---:|---:|---:|---:|")
    for (rate, b), r in data.items():
        print(f"| {pretty(rate)} | {NAMES[b]} | {r['server']:.2f} | {r['client']:.2f} | {r['cpu']:.2f} | "
              f"{r['srss']:.0f} | {r['crss']:.0f} | {r['p95']:.2f} | {r['session']:.3f} | {r['traffic']/1e6:.3f} |")
    print("\n## Dedicated server with no player\n")
    print("One fresh world per row. Each region contains 256 target coordinates. Readiness includes generation dependencies and the observation delay.\n")
    print("| Build | Region 1, s | Region 2, s | Region 3, s | All 768, s | Targets/s | CPU s | Peak MiB |")
    print("|---|---:|---:|---:|---:|---:|---:|---:|")
    for b in LABEL:
        r = server[b]
        regions = " | ".join(f"{v:.3f}" for v in r["times"])
        print(f"| {NAMES[b]} | {regions} | {r['seconds']:.3f} | {768/r['seconds']:.1f} | {r['cpu']:.2f} | {r['rss']} |")
    content = rows("content.csv")
    require(Counter(row["build"] for row in content) == Counter(["c2me","p20","v5","v6"]), "Content runs")
    print("\n## Saved target regions\n")
    print("From the first unshaped run for each profile. These are post-simulation observations in the saved world. The pristine comparison is in [checks.txt](checks.txt).\n")
    print("| Build | Chunks | Biomes | Structure starts | Ore blocks | Logs | Leaves | Water blocks |")
    print("|---|---:|---:|---:|---:|---:|---:|---:|")
    for row in content:
        require(int(row["chunks"]) == 768, "Saved region length")
        print("| " + LABEL[row["build"]] + " | " + " | ".join(f"{int(n):,}" for n in list(row.values())[1:]) + " |")


if __name__ == "__main__":
    tables()
