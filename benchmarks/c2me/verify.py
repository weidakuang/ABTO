"""Recalculate recorded C2ME and ABTO results with the Python standard library."""
import csv
import hashlib
from pathlib import Path
from statistics import median

DIR = Path(__file__).resolve().parent
GROUPS = ("c2me_default", "c2me_4", "abto_14", "abto_15")
METRICS = ("total", "download", "upload", "server_cpu_s", "client_cpu_s",
           "first_ms", "near_ms", "all_ms")
FILES = ("trials.csv", "boundaries.csv")


def require(ok, description):
    if not ok:
        raise ValueError(description)


def read(name):
    with (DIR / name).open(encoding="utf-8", newline="") as stream:
        return list(csv.DictReader(stream))


def calculate():
    expected = "".join(hashlib.sha256((DIR / n).read_bytes()).hexdigest() + "  " + n + "\n"
                       for n in FILES)
    require((DIR / "SHA256SUMS").read_text() == expected, "record hashes")
    bounds = {}
    for b in read("boundaries.csv"):
        key = (b["trial"], b["side"], b["event"])
        require(key not in bounds, key)
        bounds[key] = {k: int(b[k]) for k in ("lo_ms", "hi_ms", "lo_cpu_ns", "hi_cpu_ns")}

    def at(row, side, event):
        b = bounds.pop((row["trial"], side, event))
        t = int(row[event + "_ns"]) / 1e6
        low, high = b["lo_ms"], b["hi_ms"]
        require(0 < high - low < 1000 and low <= t <= high + 270, "CPU coverage")
        a, z = b["lo_cpu_ns"], b["hi_cpu_ns"]
        require(0 <= a <= z, "CPU counter")
        return (a + (z - a) * (t - low) / (high - low)) / 1e9

    groups = {k: [] for k in GROUPS}
    rows = read("trials.csv")
    require(len(rows) == len({r["trial"] for r in rows}) == 12, "trials")
    for row in rows:
        label = row["group"]
        require(int(row["installed"]) == 1024 and int(row["outside"]) >= 0, "target")
        require(int(row["parallelism"]) == (6 if label == "c2me_default" else 4), "workers")
        require((int(row["network_full"]) > 0) == label.startswith("c2me"), "full packets")
        require(int(row["download"]) + int(row["upload"]) == int(row["total"]), "TCP bytes")
        require(abs((int(row["end_ns"]) - int(row["start_ns"])) / 1e6
                    - float(row["all_ms"])) < 60, "timing")
        for side in ("server", "client"):
            cost = at(row, side, "end") - at(row, side, "start")
            require(cost > 0 and abs(cost - float(row[side + "_cpu_s"])) < 1e-6, "CPU time")
        groups[label].append(row)
    require(not bounds, "extra boundaries")
    for label, group in groups.items():
        require(len(group) == 3 and len({r["server_mod_sha256"] for r in group}) == 1, label)
    require(groups["c2me_default"][0]["server_mod_sha256"] == groups["c2me_4"][0]["server_mod_sha256"],
            "C2ME JARs differ")
    return {label: {k: median(float(r[k]) for r in group) for k in METRICS}
            for label, group in groups.items()}


if __name__ == "__main__":
    summary = calculate()
    print("metric".ljust(14), *(g.rjust(14) for g in GROUPS))
    for metric in METRICS:
        print(f"{metric:<14}", *(f"{summary[label][metric]:14.3f}" for label in GROUPS))
    for base in GROUPS[:2]:
        for user in GROUPS[2:]:
            print(f"{user} vs {base}")
            for metric in METRICS:
                delta = 100 * (summary[user][metric] / summary[base][metric] - 1)
                print(f"  {metric:<16} {delta:+.2f}%")
