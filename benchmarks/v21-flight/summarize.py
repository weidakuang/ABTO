"""Export the bounded observation interval of each independent flight trial."""
import csv
import json
from pathlib import Path
import re
import subprocess
import sys

def measure(folder, classpath):
    timing = json.loads((folder / 'timing.json').read_text())
    assert [row['targets'] for row in timing] == list(range(256, 1025, 128))
    begin = int((folder / 'start').read_text())
    takeoff = timing[0]['ts']
    end = timing[-1]['ts']
    client = (folder / 'client.log').read_text(errors='replace')
    first = int(re.search(r'FLIGHT FIRST 0 \d+ (\d+)', client)[1])
    server = (folder / 'server.log').read_text(errors='replace')
    stats = subprocess.check_output(['java', '-Xmx180m', '-cp', str(classpath), 'FlightStats',
        str(folder), str(begin), str(takeoff), str(end)], text=True)
    case = timing[0]['case']
    result = dict(trial=case, first_ms=first-begin, join_ms=takeoff-begin,
        flight_ms=end-takeoff, total_ms=end-begin, corrections=server.count('moved too quickly'),
        holds=client.count('FLIGHT HOLD'), **{key: timing[-1][key] for key in ('down','up','scpu','ccpu')})
    for key in ('down','up','scpu','ccpu'):
        result['flight_' + key] = round(timing[-1][key] - timing[0][key], 2)
    result.update(pair.split('=') for pair in stats.split())
    return result

if __name__ == '__main__':
    writer = None
    for link in sys.argv[2:]:
        path = Path(link)
        if path.suffix == '.path':
            path = Path(path.read_text().strip())
        result = measure(path, sys.argv[1])
        if writer is None:
            writer = csv.DictWriter(sys.stdout, fieldnames=list(result))
            writer.writeheader()
        writer.writerow(result)
