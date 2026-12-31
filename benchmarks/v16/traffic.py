"""Rebuild the traffic report from the archived trial rows. No network calls."""
import csv
import io
from pathlib import Path
from statistics import median

ROOT = Path(__file__).resolve().parent
GROUPS = ("forge", "abto14", "abto15", "abto16")


def read(path):
    with path.open(encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def records():
    for r in read(ROOT / "historical_vanilla.csv"):
        if (r["transport"], r["seed"], r["view"], r["square"]) != ("tcp-loopback", "0", "22", "32"):
            raise ValueError("Inconsistent Forge reference")
        yield "forge", "historical_vanilla.csv", r
    for r in read(ROOT.parent / "v15/trials.csv"):
        if r["group"] == "v14":
            yield "abto14", "../v15/trials.csv", r
    for r in read(ROOT / "trials.csv"):
        if r["phase"] == "interleaved":
            yield {"v15": "abto15", "v16": "abto16"}[r["group"]], "trials.csv", r


def export():
    out = io.StringIO()
    writer = csv.writer(out, lineterminator="\n")
    writer.writerow(["group", "comparison", "source", "trial", "installed", "outside",
                     "download_bytes", "upload_bytes", "total_bytes", "bytes_per_target",
                     "bytes_per_installed", "at_first_chunk_bytes", "after_first_chunk_bytes",
                     "window_ms", "mean_mbps"])
    for group, source, r in records():
        target, extra = int(r["installed"]), int(r["extra"])
        down, up = int(r["download"]), int(r["upload"])
        total = down + up
        if target != 1024 or extra < 0 or total != int(r.get("total", total)):
            raise ValueError("Inconsistent target count or payload")
        first = int(r["first_bytes"]) if r.get("first_bytes") else None
        elapsed = r.get("all_ms", "")
        rate = f"{total * 8 / (float(elapsed) * 1000):.6f}" if elapsed else ""
        writer.writerow([group, "interleaved" if source == "trials.csv" else "historical",
                         source, r.get("trial") or r["run"], target, extra, down, up, total,
                         f"{total / target:.6f}", f"{total / (target + extra):.6f}",
                         first, total - first if first is not None else None, elapsed, rate])
    return out.getvalue().encode("utf-8")


def main():
    data = export()
    if data != (ROOT / "traffic.csv").read_bytes():
        raise ValueError("Traffic export differs from archived inputs")
    rows = list(csv.DictReader(io.StringIO(data.decode("utf-8"))))
    groups = {g: [r for r in rows if r["group"] == g] for g in GROUPS}
    if any(len(g) != 3 for g in groups.values()) or len(rows) != 12:
        raise ValueError("Expected three observations per group")

    def med(group, col="total_bytes"):
        return median(float(r[col]) for r in groups[group])

    for g in GROUPS:
        print(g, f"{med(g):,.0f} bytes   {med(g) / 1024**2:.3f} KiB/target"
                 f"   {100 * (med(g) / med('forge') - 1):+.2f}% vs historical Forge")
    for col in ("download_bytes", "upload_bytes", "total_bytes", "at_first_chunk_bytes",
                "after_first_chunk_bytes", "bytes_per_installed", "mean_mbps"):
        a, b = med("abto15", col), med("abto16", col)
        print(f"{col:25} {a:14,.4f}  {b:14,.4f}    {100*(b/a-1):+.2f}%")
    print("Linear estimates in decimal MB for repeated equal-size workloads")
    for n in (10000, 100000, 1000000):
        old, new = (n * med(g) / 1024 / 1e6 for g in ("forge", "abto16"))
        print(f"{n:,} targets   {old:,.2f}   {new:,.2f}   saved {old-new:,.2f}")
    limit = int(med("forge") * 0.2)
    print(f"Hypothetical 80% saving requires <= {limit:,} bytes, another "
          f"{100 * (1 - limit/med('abto16')):.2f}% below protocol 16")


if __name__ == "__main__":
    main()
