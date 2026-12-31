"""Rebuild the 1,024-target tables without pooling different experiments."""
import csv
import sys
from pathlib import Path
from statistics import median

ROOT = Path(__file__).resolve().parent
BASE = ROOT.parent
groups = []


def records(path):
    with (BASE / path).open(encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def pick(r, *keys):
    for k in keys:
        if r.get(k):
            return float(r[k])
    return None


def standard(r):
    def sec(key, *alternatives):
        return pick(r, key) if key in r else pick(r, *alternatives) / 1000
    down = pick(r, "download_bytes", "download", "rx")
    up = pick(r, "upload_bytes", "upload", "tx")
    total = pick(r, "total_bytes", "total")
    if total is not None and total != down + up:
        raise ValueError("Directional bytes do not add up")
    cpu = pick(r, "server_cpu_s", "server_cpu")
    client = pick(r, "client_cpu_s", "client_cpu")
    combined = cpu + client if None not in (cpu, client) else None
    return [sec("first_s", "first_ms"), sec("near_s", "near_ms", "nearby_7x7_ms"),
            sec("all_s", "all_ms"), down, up, total, cpu, client, combined]


def panel(title, description, link):
    groups.append((title, description, link, []))


def add(label, path, match, expected=3):
    values = [standard(r) for r in records(path) if match(r)]
    if len(values) != expected:
        raise ValueError((label, path, len(values)))
    groups[-1][3].append((label, path, values))


def series():
    panel("Intel server and M4 client · final rotations",
          "The last three confirmation blocks used mains power. F is an optional ABTO 0.1.3 configuration with six generation workers per endpoint. The C2ME server used Fabric and standard terrain.",
          "v18/TRAFFIC.md")
    for k, label in (("C2ME", "C2ME default"), ("0.1.2", "ABTO 0.1.2"), ("F", "ABTO 0.1.3 F")):
        add(label, "v18/rotation.csv", lambda r: r["build"] == k)
    for title, blocks in (("original stock JVM blocks", ("1", "2", "3")),
                          ("stock JVM repeats", ("4", "5"))):
        panel("Intel server and M4 client · " + title,
              "Early protocol 18 preceded the cache recovery fix. The Mac changed power source during blocks 2 and 3. Blocks 4 and 5 repeated those orders on mains power. The repeats below have only two observations per stack.",
              "v18/README.md#stock-jvm-on-the-intel-x64-server-and-apple-m4-client")
        for k, label in (("C2ME", "C2ME default"), ("0.1.2", "ABTO 0.1.2"), ("P18", "ABTO P18 candidate")):
            add(label, "v18/native.csv", lambda r: r["build"] == k and r["block"] in blocks, len(blocks))
    panel("Intel server and M4 client · profile selection",
          "Exploratory runs preceded the final rotations. These are the three profiles with repeated observations. Profile E includes all six runs marked E in the source data.",
          "v18/README.md#earlier-profile-selection-on-the-two-machines")
    for k in ("E", "F", "K"):
        add("ABTO P18 " + k, "v18/tuning.csv", lambda r: r["build"] == k, 6 if k == "E" else 3)
    panel("Intel server and M4 client · original Forge comparison",
          "The dedicated control used Forge without ABTO. Its raw mode label is vanilla. Singleplayer ran on the M4 with an integrated server. The singleplayer rows provide timing context only. The separate audit and six-worker experiment are excluded.",
          "README.md#earlier-x64-server-and-arm64-client-experiment")
    for prefix, label in (("v", "Forge multiplayer"), ("f", "ABTO 0.1.0 implementation"), ("l", "Forge singleplayer")):
        add(label, "x64-arm64/trials.csv", lambda r: r["name"] in {prefix + str(i) for i in range(1, 4)})
    panel("One M4 · C2ME worker settings and ABTO protocols 14 and 15",
          "Both JVMs shared one Mac. Native C2ME math acceleration was unavailable. The four-worker control changes the C2ME executor. Worker counts do not imply identical work.",
          "c2me/README.md")
    for k, label in (("c2me_default", "C2ME default"), ("c2me_4", "C2ME four workers"),
                     ("abto_14", "ABTO 0.1.0 implementation"), ("abto_15", "ABTO 0.1.1-dev")):
        add(label, "c2me/trials.csv", lambda r: r["group"] == k)
    panel("One M4 · protocol 16 comparison",
          "Interleaved runs 4–6 of each implementation. These protocol 15 runs are separate from the earlier C2ME study.",
          "v16/README.md")
    for name, label in (("r61b", "ABTO 0.1.1-dev"), ("r62c", "ABTO 0.1.2")):
        add(label, "v16/trials.csv", lambda r: r["trial"] in {name + "-" + str(i) for i in (4, 5, 6)})
    panel("One M4 · early cache experiment",
          "The C2ME control followed the version rotation on the same machine. P17 was a development candidate. The released 0.1.3 uses P18.",
          "v18/README.md#historical-versions-on-one-m4")
    add("C2ME default", "v18/c2me.csv", lambda r: True)
    for k, label in (("14", "ABTO 0.1.0 implementation"), ("16", "ABTO 0.1.2"), ("17", "ABTO P17 candidate")):
        add(label, "v18/fresh.csv", lambda r: r["protocol"] == k)


def display(value, index):
    if value is None:
        return "—"
    return f"{value:,.0f}" if 3 <= index <= 5 else f"{value:.3f}"


def build():
    series()
    count = sum(len(row[2]) for g in groups for row in g[3])
    rows = sum(len(g[3]) for g in groups)
    out = ["# Earlier 1,024-chunk comparisons", "", "[Current four-way test](README.md) · [All experiments](../README.md)", "",
           f"These {rows} rows summarize {count} earlier runs. Timings and CPU costs are in seconds. Traffic values count bytes in the game TCP stream, including traffic for extra chunks. Each cell is the median of the per-run values. Combined CPU is summed within each run before taking the median.", "",
           "Compare machines and configurations only within their original experiment. ABTO used V5 terrain. The controls used standard terrain. The vanilla server from the [new 256-target test](README.md) did not participate in these earlier runs. A dash means the source does not provide a comparable value.", ""]
    for title, description, link, samples in groups:
        out += ["## " + title, "", description + f" [Method](../{link})", "",
                "| Configuration | Runs | First | 7×7 | All | Down | Up | Total | Server CPU | Client CPU | Combined |",
                "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
        for label, path, values in samples:
            cells = [display(median(a) if None not in a else None, i) for i, a in enumerate(zip(*values))]
            out.append(f"| [{label}](../{path}) | {len(values)} | " + " | ".join(cells) + " |")
        out.append("")
    out += ["Run `python3 -B benchmarks/four-way/archive.py` from the repository root to check these tables against the original CSV files.", ""]
    return "\n".join(out)


if __name__ == "__main__":
    target = ROOT / "HISTORY.md"
    content = build()
    if sys.argv[1:] == ["--write"]:
        target.write_text(content, encoding="utf-8")
    elif target.read_text(encoding="utf-8") != content:
        raise SystemExit("HISTORY.md differs from its source files")
    print(content.splitlines()[4].split(".")[0])
