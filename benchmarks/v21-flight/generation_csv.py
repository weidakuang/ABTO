"""Combine the three forced-generation windows of each signed-server trial."""
import csv
import json
from pathlib import Path
import subprocess
import sys

def read(path, classes):
    rows = json.loads((path / 'results.json').read_text())
    assert [row['step'] for row in rows] == [0, 1, 2]
    args = ['java', '-Xmx128m', '-cp', classes, 'GenerationStats', str(path / 'gen.jfr'),
            str(rows[0]['begin_ms'] - 100), str(rows[-1]['end_ms'])]
    stats = subprocess.check_output(args, text=True)
    result = dict(trial=path.name, **{f'phase{i+1}_s': r['seconds'] for i, r in enumerate(rows)},
        total_s=round(sum(r['seconds'] for r in rows), 3), cpu_s=round(sum(r['cpu_s'] for r in rows), 2),
        rss_mib=max(r['peak_MiB'] for r in rows))
    result.update(s.split('=') for s in stats.split())
    return result

if __name__ == '__main__':
    writer = None
    for folder in sys.argv[2:]:
        report = read(Path(folder), sys.argv[1])
        if not writer:
            writer = csv.DictWriter(sys.stdout, fieldnames=list(report))
            writer.writeheader()
        writer.writerow(report)
