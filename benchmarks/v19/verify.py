#!/usr/bin/env python3
"""Verify the sanitized measurements, then print the primary and control results."""
from collections import defaultdict
import csv
from math import isclose, isfinite
from pathlib import Path
from statistics import median

ROOT = Path(__file__).resolve().parent
PHASES = ('join', 'move', 'return')
PRIMARY = ('P18-default', 'P19-tuned')
METRICS = ('first_s', 'near_s', 'full_s', 'cps', 'progress_n', 'rx_B', 'tx_B', 'both_B',
           'server_s', 'client_s', 'total_s', 'frame_p95_ms', 'frame_max_ms', 'outside')


def read(name):
    with (ROOT / name).open(encoding='utf-8', newline='') as stream:
        return list(csv.DictReader(stream))


def require(ok, context):
    if not ok:
        raise ValueError(context)


def key(row):
    return tuple(row[k] for k in ('series', 'order', 'setup', 'block', 'phase'))


def cpu_at(points, t):
    for (a, x), (b, y) in zip(points, points[1:]):
        if a <= t <= b:
            return x + (y - x) * (t - a) / (b - a)
    raise ValueError('CPU samples do not cover the complete interval')


def validated():
    samples = defaultdict(list)
    for line in read('cpu.csv'):
        points = samples[(key(line), line['side'])]
        t, cpu = float(line['relative_ms']), int(line['process_cpu_ns'])
        require(isfinite(t) and (not points or (points[-1][0] < t and points[-1][1] <= cpu)), key(line))
        points.append((t, cpu))
    rows = []
    seen = set()
    for row in read('trials.csv'):
        identity = key(row)
        require(identity not in seen and row['phase'] in PHASES, identity)
        seen.add(identity)
        for field in list(row)[5:]:
            row[field] = float(row[field])
            require(isfinite(row[field]) and row[field] >= 0, field)
        require(0 < row['first_s'] <= row['near_s'] <= row['full_s'], identity)
        require(row['targets'] == (1600 if row['series']=='scale' else 1024) and row['frames'] > 0, identity)
        require(row['both_B'] == row['rx_B'] + row['tx_B'], identity)
        require(row['progress_n'] <= row['targets'] and row['progress_s'] <= row['full_s'], identity)
        require(10 <= row['progress_s'] < 10.5 or row['progress_n'] == row['targets'], identity)
        require(row['frame_max_ms'] >= row['frame_p95_ms'], identity)
        for side in ('server', 'client'):
            data = samples.pop((identity, side))
            value = (cpu_at(data, row['full_s'] * 1000) - cpu_at(data, 0)) / 1e9
            require(isclose(value, row[side + '_s'], abs_tol=0.00001), (identity, side, value))
        require(isclose(row['server_s']+row['client_s'], row['total_s'], abs_tol=1e-7), identity)
        row['cps'] = row['targets'] / row['full_s']
        rows.append(row)
    require(not samples, 'unmatched CPU data')
    order = [(r['setup'], int(r['block'])) for r in rows if r['series'] == 'paired' and r['phase'] == 'join']
    expected = [(PRIMARY[i], block) for block, sequence in [(1,(0,1)), (2,(1,0)), (3,(0,1))] for i in sequence]
    require(order == expected, 'unexpected paired runs')
    for num in {r['order'] for r in rows}:
        group = [r for r in rows if r['order'] == num]
        require(tuple(r['phase'] for r in group) == PHASES and len({key(r)[:-1] for r in group}) == 1, num)
    require(len({r['order'] for r in rows if r['series'] == 'paired'}) == 6, 'paired trial count')
    for group, setups in [('control', {'P18-tuned','P19-tuned'}), ('scale', set(PRIMARY))]:
        sample = [r for r in rows if r['series']==group]
        require(len(sample)==6 and {r['setup'] for r in sample}==setups, group)
    additional = [r for r in rows if r['series']=='latency']
    require(len(additional)==9 and all(r['setup']=='P19-latency' for r in additional), 'latency profile')
    require(len(rows)==39, 'unexpected windows')
    diagnostics = read('diagnostics.csv')
    require(len(diagnostics)==13, 'missing diagnostic counts')
    for line in diagnostics:
        group = [r for r in rows if r['order']==line['order']]
        require(len(group)==3 and all(r['setup']==line['setup'] and r['lag_warnings_per_run']==int(line['ticks_behind_log_lines']) for r in group), line)
    return rows


def summarize(rows, setup, phase, series='paired'):
    result = []
    for order in {r['order'] for r in rows if r['series']==series and r['setup']==setup}:
        trial = [r for r in rows if r['order']==order and (phase=='combined' or r['phase']==phase)]
        if phase == 'combined':
            rec = {k: sum(r[k] for r in trial) for k in ('targets','full_s','rx_B','tx_B','both_B','server_s','client_s','total_s')}
            rec['cps'] = rec['targets'] / rec['full_s']
        else:
            rec, = trial
            rec = {k: rec[k] for k in METRICS}
        result.append(rec)
    return {field:median(r[field] for r in result) for field in result[0]}


if __name__ == '__main__':
    data = validated()
    print(f'Checked {len(data)} windows and {len(data)*2} CPU series.')
    for group, setups in [('paired', PRIMARY), ('control', ('P18-tuned','P19-tuned')), ('scale', PRIMARY)]:
        for phase in (*PHASES, 'combined'):
            a, b = [summarize(data, k, phase, group) for k in setups]
            print(group, phase, *setups)
            for k in a:
                pct = f'{(b[k]/a[k]-1)*100:+.2f}%' if a[k] else 'n/a'
                print(f'{k:18} {a[k]:12.3f} {b[k]:12.3f} {pct:>10}')

    for phase in (*PHASES, 'combined'):
        a = summarize(data, 'P19-tuned', phase)
        b = summarize(data, 'P19-latency', phase, 'latency')
        print('P19-tuned vs P19-latency', phase)
        for k in a:
            pct = f'{(b[k]/a[k]-1)*100:+.2f}%' if a[k] else 'n/a'
            print(f'{k:18} {a[k]:12.3f} {b[k]:12.3f} {pct:>10}')
