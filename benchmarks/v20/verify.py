"""Recompute the protocol 20 development results from the recorded rows."""
import csv
import json
from pathlib import Path
from statistics import mean

ROOT = Path(__file__).resolve().parent
BUILDS = {
    "vanilla": "Vanilla",
    "c2me": "C2ME",
    "p19": "ABTO 0.1.4",
    "p20": "ABTO 0.1.5 dual",
    "compact": "ABTO 0.1.5 full",
    "c2me4": "C2ME · 4",
    "dual4": "ABTO 0.1.5 dual · 4",
    "full4": "ABTO 0.1.5 full · 4",
}
PHASES = {"join": "Join", "tp1": "Teleport 1", "tp2": "Teleport 2"}


def load_rows(file):
    with (ROOT / file).open(encoding="utf-8", newline="") as fp:
        return list(csv.DictReader(fp))


def recovery():
    rows = load_rows("recovery.csv")
    assert len(rows) == 2048
    assert {(r["capture"], int(r["index"])) for r in rows} == {
        (group, i) for group in "AB" for i in range(1024)
    }
    fields = list(rows[0])[2:]
    avg = {k: mean(int(r[k]) for r in rows) for k in fields}
    smaller = sum(int(r["packed_B"]) < int(r["mc_deflate6_B"]) for r in rows)
    assert smaller == len(rows)
    arch = (ROOT / "architectures.txt").read_text().splitlines()
    assert len(arch) == 6 and arch[0].startswith("aarch64 ") and arch[3].startswith("x86_64 ")
    assert arch[1:3] == arch[4:6]
    for group, record in zip("AB", arch[1:3]):
        count, size, chunks, payloads = record.split()
        assert int(count) == 1024
        assert int(size) == sum(int(row["packed_B"]) for row in rows if row["capture"] == group)
        assert len(bytes.fromhex(chunks)) == len(bytes.fromhex(payloads)) == 32
    print("| Full chunk | Mean bytes | Mean encode, µs | Mean decode, µs |")
    print("|---|---:|---:|---:|")
    print(f"| Minecraft packet, deflate level 6 | {avg['mc_deflate6_B']:,.1f} | — | — |")
    for label, field in (("Protocol 19 recovery", "legacy"), ("Protocol 20 recovery", "packed")):
        print(f"| {label} | {avg[field+'_B']:,.1f} | {avg[field+'_encode_ns']/1e3:.1f} | {avg[field+'_decode_ns']/1e3:.1f} |")
    for label, field in (("protocol 19 recovery", "legacy_B"), ("the reconstructed Minecraft packet", "mc_deflate6_B")):
        print(f"\nMean protocol 20 recovery size was {1-avg['packed_B']/avg[field]:.2%} lower than {label}.")
    print(f"\nThe recovery payload was smaller in {smaller:,} of {len(rows):,} recorded pairs.")


def delivery():
    rows = load_rows("delivery.csv")
    assert len(rows) == len(BUILDS) * len(PHASES)
    index = {(r["build"], r["phase"]): r for r in rows}
    assert set(index) == {(b,p) for b in BUILDS for p in PHASES}
    summary = {}
    for b in BUILDS:
        subset = [index[b,p] for p in PHASES]
        for r in subset:
            assert int(r["installed"]) >= 256 and int(r["frames"]) > 0
            assert float(r["all"]) >= float(r["first"]) > 0
            assert all(float(r[k]) > 0 for k in ("up","down","scpu","ccpu","p95","srss","crss"))
        d = {k: sum(float(r[k]) for r in subset) for k in ("up","down","all","scpu","ccpu")}
        d["MB"] = (d["up"]+d["down"])/1e6
        d["cpu"] = d["scpu"]+d["ccpu"]
        for k in ("srss","crss"):
            d[k] = max(int(r[k]) for r in subset)
        summary[b] = d
    print("| Build | Both ways, MB | Sum of waits, s | Server CPU, s | Client CPU, s | Total CPU, s | Server peak, MiB | Client peak, MiB |")
    print("|---|---:|---:|---:|---:|---:|---:|---:|")
    for b,name in BUILDS.items():
        r=summary[b]
        print(f"| {name} | {r['MB']:.3f} | {r['all']:.3f} | {r['scpu']:.2f} | {r['ccpu']:.2f} | {r['cpu']:.2f} | {r['srss']:,} | {r['crss']:,} |")
    print("\n### Relative changes\n")
    print("Each percentage is the ratio of the three-window totals minus one. A negative value is a reduction.\n")
    print("| Build | Reference | Traffic | Wait | Server CPU | Client CPU | Total CPU |")
    print("|---|---|---:|---:|---:|---:|---:|")
    for b in ("p20","compact","dual4","full4"):
        references = ("vanilla","c2me","p19") if b in ("p20","compact") else ("c2me4", "p20" if b == "dual4" else "compact")
        for base in references:
            fields = ("MB","all","scpu","ccpu","cpu")
            vals = " | ".join(f"{summary[b][k]/summary[base][k]-1:+.2%}" for k in fields)
            print(f"| {BUILDS[b]} | {BUILDS[base]} | {vals} |")
    print("\n### Individual windows\n")
    print("| Phase | Build | Down, MB | Up, kB | First, s | All 256, s | P95 frame, ms | Chunks resident at finish |")
    print("|---|---|---:|---:|---:|---:|---:|---:|")
    for p,phase in PHASES.items():
        for b,name in BUILDS.items():
            r=index[b,p]
            print(f"| {phase} | {name} | {int(r['down'])/1e6:.3f} | {int(r['up'])/1e3:.1f} | {float(r['first']):.3f} | {float(r['all']):.3f} | {float(r['p95']):.2f} | {r['installed']} |")


def generation():
    repeat = json.loads((ROOT / "runner-check.json").read_text())
    assert [(r["build"], r["step"]) for r in repeat] == [("p20", i) for i in range(3)]
    assert round(sum(r["seconds"] for r in repeat), 3) == 20.771
    assert round(sum(r["cpu_s"] for r in repeat), 2) == 52.51
    assert max(r["peak_MiB"] for r in repeat) == 1876
    rows = load_rows("generation.csv")
    builds = {
        "vanilla": "Vanilla",
        "c2me": "C2ME · default (2)",
        "p19": "ABTO 0.1.4 · adaptive (2)",
        "p20": "ABTO 0.1.5 · adaptive (2)",
        "fast": "ABTO 0.1.5 · adaptive (4)",
        "fixed2": "ABTO 0.1.5 · fixed 2",
        "fixed4": "ABTO 0.1.5 · fixed 4",
        "c2me4": "C2ME · 4",
    }
    assert len(rows) == len(builds)*3
    index = {(r["build"],int(r["step"])): r for r in rows}
    assert set(index) == {(k,i) for k in builds for i in range(3)}
    print("Each region has 256 targets. Rates count targets per second. The server can also generate neighboring chunks.\n")
    print("| Build | Region 1, s | Region 2, s | Region 3, s | Sum, s | Targets/s | Server CPU, s | Peak MiB |")
    print("|---|---:|---:|---:|---:|---:|---:|---:|")
    for code, name in builds.items():
        group = [index[code,i] for i in range(3)]
        for i, row in enumerate(group):
            assert int(row["center"]) == 65536 + i*128
            assert all(float(row[k]) > 0 for k in ("seconds","cpu_s","peak_MiB","checks"))
        windows = [float(row["seconds"]) for row in group]
        wait = sum(windows)
        cpu = sum(float(row["cpu_s"]) for row in group)
        rss = max(int(row["peak_MiB"]) for row in group)
        detail = " | ".join(f"{n:.3f}" for n in windows)
        print(f"| {name} | {detail} | {wait:.3f} | {768/wait:.2f} | {cpu:.2f} | {rss:,} |")


if __name__ == "__main__":
    print("## Delivery on one machine with two JVMs\n")
    print("Each row sums three windows of 256 targets. Peak RSS is the highest sample. The final three rows use a separate four-worker configuration.\n")
    delivery()
    print("\n## Server-only generation and loading\n")
    generation()
    print("\n## Full chunk replay\n")
    recovery()
