"""Keep phase deltas and omit timestamps, world data and connection identifiers."""
import csv
import json
from pathlib import Path
import sys


def legs(folder):
    before = {'ts': int((folder / 'start').read_text()), 'targets': 0, 'scpu': 0, 'ccpu': 0, 'down': 0, 'up': 0}
    for index, marker in enumerate(json.loads((folder / 'timing.json').read_text())):
        record = dict(trial=marker['case'], phase=index, ms=marker['ts'] - before['ts'])
        for key in ('targets', 'down', 'up', 'scpu', 'ccpu'):
            record[key] = round(marker[key] - before[key], 2)
        yield record
        before = marker


if __name__ == '__main__':
    writer = None
    for item in sys.argv[1:]:
        path = Path(item)
        for row in legs(Path(path.read_text().strip()) if path.suffix == '.path' else path):
            if writer is None:
                writer = csv.DictWriter(sys.stdout, fieldnames=row.keys(), lineterminator='\n')
                writer.writeheader()
            writer.writerow(row)
