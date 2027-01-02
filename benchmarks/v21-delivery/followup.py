"""Export a fixed post-completion sample without exposing game logs or local paths."""
import csv
import json
from pathlib import Path
import sys


def read(folder):
    markers = json.loads((folder / 'timing.json').read_text())
    assert [m['targets'] for m in markers] == list(range(256, 1025, 128))
    final = json.loads((folder / 'tail.json').read_text())
    assert all(m['case'] == final['case'] for m in markers)
    row = dict(trial=final['case'], after_ms=final['after_ms'])
    for k in ('scpu', 'ccpu', 'down', 'up'):
        row[k] = final[k]
    for k in ('srss', 'crss'):
        row[k + '_max_mib'] = max(m[k] for m in [*markers, final])
    return row


if __name__ == '__main__':
    writer = None
    for item in sys.argv[1:]:
        path = Path(item)
        row = read(Path(path.read_text().strip()) if path.suffix == '.path' else path)
        if writer is None:
            writer = csv.DictWriter(sys.stdout, fieldnames=list(row), lineterminator='\n')
            writer.writeheader()
        writer.writerow(row)
