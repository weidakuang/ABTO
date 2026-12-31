"""Check or rebuild the overview and detailed tables from the four-way data."""
import argparse
from html import escape
from statistics import median

from verify import HERE, PHASES, STACKS, aggregate, calculate, check, window_sums

LABEL = {"join": "Join", "teleport": "Teleport", "reconnect": "Reconnect"}
COLORS = {"Vanilla": "#59677C", "Forge": "#8867B2", "C2ME": "#2164BF", "ABTO": "#00856B"}
COLUMNS = (
    ("total_B", "Game traffic", "MB", 1e6, 2.5),
    ("all_ms", "All 256 installed", "s", 1000, 12),
    ("combined_cpu_s", "Combined CPU", "CPU s", 1, 100),
)


def figure(stats):
    svg = ['<svg xmlns="http://www.w3.org/2000/svg" width="1120" height="666" viewBox="0 0 1120 666" role="img" aria-labelledby="title desc">',
           '<title id="title">Traffic, completion time and CPU for 256 target chunks</title>',
           '<desc id="desc">ABTO transferred the fewest bytes. C2ME finished first in every phase. Each bar shows the median of four trials. Thin lines span the range.</desc>',
           '<rect width="1120" height="666" fill="#fff"/>',
           '<g font-family="system-ui, Segoe UI, Helvetica, sans-serif" fill="#142B44">']

    def rect(x, y, w, h, color, radius=0):
        svg.append(f'<rect x="{x:.2f}" y="{y}" width="{w:.2f}" height="{h}" rx="{radius}" fill="{color}"/>')

    def text(x, y, msg, size=18, weight=500, color="#142B44", anchor="start"):
        svg.append(f'<text x="{x}" y="{y}" font-size="{size}" font-weight="{weight}" '
                   f'fill="{color}" text-anchor="{anchor}">{escape(msg)}</text>')

    text(24, 39, "Chunk delivery on two machines", 28, 700)
    text(24, 69, "Bars show medians across four worlds. Thin lines span the minimum and maximum. Lower is better.", 18, 400, "#455E73")
    text(24, 116, "Phase", 17, 650)
    text(146, 116, "Server", 17, 650)
    width = 188
    for j, (_, label, unit, _, bound) in enumerate(COLUMNS):
        x = 255 + 285*j
        text(x, 110, label, 19, 700)
        text(x, 134, f"0 – {bound} {unit}", 16, 500, "#455E73")
    for i, p in enumerate(PHASES):
        top = 149 + i * 156
        rect(12, top, 1096, 148, "#F2F6FA" if i % 2 == 0 else "#FAFBFD", 8)
        text(24, top+31, LABEL[p], 18, 700)
        for k, s in enumerate(STACKS):
            y = top + 25 + 33*k
            text(146, y+6, s, 17, 660, COLORS[s])
            for j, (metric, _, _, scale, limit) in enumerate(COLUMNS):
                x = 255 + 285*j
                r = stats[p, s, metric]
                values = [r[f]/scale for f in ("minimum", "median", "maximum")]
                check(0 <= min(values) <= max(values) <= limit, "Scale needs adjustment")
                a, b, c = (width * v/limit for v in values)
                rect(x, y-7, width, 14, "#E1E9F0", 3)
                rect(x, y-7, b, 14, COLORS[s], 3)
                rect(x+a, y-1, max(c-a, 1), 2, "#11283C")
                for pos in (a, c):
                    rect(x+pos-0.8, y-5, 1.6, 10, "#11283C")
                text(x+257, y+6, f"{values[1]:.2f}", 17, 650, "#142B44", "end")
    text(24, 647, "ABTO 0.1.3 uses V5 terrain. Controls use standard terrain. Traffic includes both directions and extra chunks.", 16, 450, "#455E73")
    return "\n".join(svg + ["</g>", "</svg>", ""])


def table(lines, headings, rows):
    lines += ["| " + " | ".join(headings) + " |", "|---|" + "---:|" * (len(headings)-1)]
    for name, cells in rows:
        lines.append(f"| {name} | " + " | ".join(cells) + " |")
    lines.append("")


def tables(stats, contrasts, sums):
    out = ["# Four-way benchmark tables", "", "[Overview](README.md) · [Method](METHOD.md) · [Per-run values](measured.csv) · [Ranges](summary.csv) · [Paired counts](comparisons.csv)", "",
           "Values are medians across four fresh worlds per stack. Parentheses give the lowest and highest values where shown. The median of a sum can differ from the sum of medians. Each phase targets 256 columns. The observer uses the same Forge client base on every server.", "",
           "## Sum of the three timed windows", "",
           "Each row combines a join, a teleport and a reconnect. We add the windows within each world before computing medians. The totals cover 768 visits to 512 distinct target positions, excluding time between the windows. [Per-world sums](windows.csv)", ""]
    totals = ["all_ms", "down_B", "up_B", "total_B", "server_cpu_s", "client_cpu_s", "combined_cpu_s"]

    def fmt(key, v):
        if v == "":
            return "—"
        if key.endswith("_B") or key in ("extra", "frames", "native_full", "server_gc_pauses"):
            return f"{v:,.1f}" if v % 1 else f"{v:,.0f}"
        if key.endswith("_ms") and not key.startswith(("frame_", "server_", "client_")):
            return f"{v/1000:.3f}"
        return f"{v:.2f}"

    def total_row(s):
        return [fmt(k, median(r[k] for r in sums if r["server"] == s)) for k in totals]

    table(out, ["Server", "Time (s)", "Down (B)", "Up (B)", "Total (B)", "Server CPU (s)", "Client CPU (s)", "Sum CPU (s)"],
          [(s, total_row(s)) for s in STACKS])
    panels = [
        ("Installation time", "Times in seconds. Player means that the player chunk is present and the loading UI has closed. Teleport starts in an open world. Throughput includes the initial wait.",
         "First|Player|7×7|All (range)|After first|After 7×7|Targets/s",
         "first_ms visible_ms near_ms all_ms after_first_ms after_near_ms targets_per_s", {"all_ms"}),
        ("Traffic by direction", "Both directions in bytes, including game traffic for extra positions. Up share is calculated within each trial. Native full counts incoming standard full chunk packets. ABTO corrections and recovery packets take a separate path.",
         "Down|Up|Up share (%)|Total (range)|Extra positions|Native full",
         "down_B up_B up_pct total_B extra native_full", {"total_B"}),
        ("Traffic by milestone", "First and 7×7 include both directions through each milestone. The next two columns show remaining traffic. B/installed divides phase bytes by 256 plus the observed extra positions. The ratios include control traffic and give an estimate of cost per position.",
         "First (B)|7×7 (B)|After first (B)|After 7×7 (B)|B/target|B/installed",
         "first_B near_B after_first_B after_near_B per_target_B per_installed_B", set()),
        ("CPU cost", "CPU seconds count time across threads. Shares divide by the endpoint’s available logical CPU time. Per-target values include all work during the window.",
         "Server (s)|Client (s)|Sum (s)|Server %|Client %|Server ms/target|Client ms/target",
         "server_cpu_s client_cpu_s combined_cpu_s server_cpu_pct client_cpu_pct server_cpu_ms_per_target client_cpu_ms_per_target", set()),
        ("Frame times and server events", "Times in milliseconds. Each run contributes its own frame percentiles and peak. GC reports server pauses within the window. The tick column is the largest sampled rolling mean per run. Short windows can contain very few frames or tick samples.",
         "Frames|Frame P50|Frame P95|Frame max|GC pauses|GC sum|GC max|Tick mean peak",
         "frames frame_median_ms frame_p95_ms frame_max_ms server_gc_pauses server_gc_sum_ms server_gc_max_ms server_tick_mean_peak_ms", set()),
    ]
    for heading, desc, cols, metrics, ranges in panels:
        out += ["## " + heading, "", desc, ""]
        rows = []
        for p in PHASES:
            for s in STACKS:
                cells = []
                for key in metrics.split():
                    item = stats.get((p, s, key))
                    if item is None:
                        cells.append("—")
                        continue
                    label = fmt(key, item["median"])
                    if key in ranges:
                        label += " (" + "–".join(fmt(key, item[x]) for x in ["minimum", "maximum"]) + ")"
                    cells.append(label)
                rows.append((LABEL[p] + " · " + s, cells))
        table(out, ["Phase · server", *cols.split("|")], rows)
    out += ["## ABTO relative to each control", "",
            "Each percentage is 100 × (ABTO median / control median − 1). Negative means less time, traffic or CPU. Counts in parentheses give the number of blocks in which ABTO had a lower value, out of four. A tie adds nothing to that count.", ""]
    changes = {(r["phase"], r["reference"], r["metric"]): r for r in contrasts}
    for heading, cols, keys in [
            ("Delivery", "First|7×7|All|Down|Up|Both", "first_ms near_ms all_ms down_B up_B total_B"),
            ("CPU and frame time", "Server CPU|Client CPU|Combined CPU|Frame P95|Frame max", "server_cpu_s client_cpu_s combined_cpu_s frame_p95_ms frame_max_ms")]:
        out += ["### " + heading, ""]
        rows = []
        for p in PHASES:
            for s in STACKS[:-1]:
                items = [changes[p, s, key] for key in keys.split()]
                cells = [f"{v['change_pct']:+,.2f}% ({v['lower_blocks']}/4)" for v in items]
                rows.append((LABEL[p] + " · " + s, cells))
        table(out, ["Phase · reference", *cols.split("|")], rows)
    return "\n".join(out)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true")
    args = parser.parse_args()
    rows = calculate()
    summary, changes = aggregate(rows)
    stats = {(r["phase"], r["server"], r["metric"]): r for r in summary}
    files = {"overview.svg": figure(stats), "TABLES.md": tables(stats, changes, window_sums(rows))}
    for path, data in files.items():
        if args.write:
            (HERE / path).write_text(data, encoding="utf-8")
        else:
            check((HERE / path).read_text(encoding="utf-8") == data, path + " differs from the measurements")
    print("Overview and detailed tables match the four-way measurements")


if __name__ == "__main__":
    main()
