"""Independently check published correction sizes, codec timings and phase totals."""
from pathlib import Path
from statistics import median
import csv

ROOT = Path(__file__).resolve().parent


def read(name):
    with (ROOT / name).open(encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def require(ok, item):
    if not ok:
        raise ValueError(item)


def traffic():
    samples = read("samples.csv")
    summary = read("summary.csv")
    require([r["capture"] for r in summary] == ["K", "F", "Combined"], "captures")
    for row in summary:
        name = row["capture"]
        data = [r for r in samples if name in ("Combined", r["capture"])]
        expected = 2048 if name == "Combined" else 1024
        require(len(data) == int(row["observations"]) == expected, name)
        if expected == 1024:
            require([int(r["sample"]) for r in data] == list(range(1, 1025)), name)
        for p in ("p18", "p19"):
            for src, dst in (("identical_light_field_B", p+"_light_field_B"),
                             (p+"_correction_B", p+"_correction_B"),
                             (p+"_light_increment_B", p+"_light_increment_B")):
                require(sum(int(r[src]) for r in data) == int(row[dst]), dst)
            for r in data:
                require(int(r[p+"_correction_B"])-int(r[p+"_without_light_B"]) ==
                        int(r[p+"_light_increment_B"]), r["sample"])
            share = 100*int(row[p+"_light_increment_B"])/int(row[p+"_correction_B"])
            require(round(share, 4) == float(row[p+"_relative_pct"]), name)
        for k in ("light_increment", "correction"):
            saving = 100*(1-int(row["p19_"+k+"_B"])/int(row["p18_"+k+"_B"]))
            require(round(saving, 4) == float(row[k+"_saving_pct"]), k)
    print("Checked 2,048 field observations across two captures.")


def timings():
    data = read("codec.csv")
    require(len(data) == 320, "codec rows")
    for version, expected in (("18", 7.6729), ("19", 7.7546)):
        sums = []
        for j in range(1, 5):
            for k in range(1, 21):
                batch = [r for r in data if int(r["jvm"]) == j and int(r["round"]) == k
                         and r["protocol"] == version]
                require(sorted(x["operation"] for x in batch) == ["pack", "unpack"], (j,k))
                require(all(int(x["observations"]) == 2048 for x in batch), (j,k))
                sums.append(sum(int(r["thread_cpu_ns"]) for r in batch)/2048000)
        require(round(median(sums), 4) == expected, version)
        print("P"+version, "median CPU microseconds per field", round(median(sums), 4))


def phases():
    trials = read("../trials.csv")
    rows = read("phases.csv")
    require(len(rows) == 52, "phase aggregates")
    for row in rows:
        series = row["comparison"]
        def measurement(setup):
            runs = {}
            for r in trials:
                if (r["series"], r["setup"]) == (series, setup) and r["phase"] in row["phases"].split("+"):
                    runs[r["order"]] = runs.get(r["order"], 0) + float(r[row["metric"]])
            require(len(runs) == (3 if series == "paired" else 1), setup)
            return median(runs.values())
        before = measurement("P18-default" if series == "paired" else "P18-tuned")
        after = measurement("P19-tuned")
        values = [round(before, 6), round(after, 6), round(100*(after/before-1), 2)]
        require(values == [float(row[k]) for k in ("P18_s","P19_s","change_pct")], row)
    print("Checked 52 gameplay timing and CPU comparisons.")


if __name__ == "__main__":
    traffic()
    timings()
    phases()
