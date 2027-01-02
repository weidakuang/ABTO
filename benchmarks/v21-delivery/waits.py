"""Extract per-target wait samples from the client-only observer."""
import csv
import json
import re
import sys
from pathlib import Path


def measurements(directory):
    timing = json.loads((directory / 'timing.json').read_text())
    if [row['targets'] for row in timing] != list(range(256, 1025, 128)):
        raise ValueError("Incomplete flight")
    log = (directory / 'client.log').read_text(errors='replace')
    samples = re.findall(r'FLIGHT WAIT_US ([0-9 ]+)', log)
    if len(samples) != 1 or len(samples[0].split()) != 768:
        raise ValueError("Expected one complete series of 768 targets")
    return timing[0]['case'], [int(n) for n in samples[0].split()]


if __name__ == '__main__':
    writer = csv.writer(sys.stdout, lineterminator='\n')
    writer.writerow(['trial', 'new_target', 'wait_us'])
    for item in sys.argv[1:]:
        folder = Path(item)
        if folder.suffix == '.path':
            folder = Path(folder.read_text().strip())
        trial, values = measurements(folder)
        writer.writerows((trial, i, t) for i, t in enumerate(values))
