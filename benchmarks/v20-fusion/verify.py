"""Recompute the Markdown tables from individual, ordered observations."""
import csv
import math
from collections import defaultdict
from itertools import groupby
from pathlib import Path
from statistics import median

ROOT = Path(__file__).resolve().parent
PROFILES = ('Dual', 'Full', 'Hybrid', 'C2ME')
N = 3 * 256


def read(filename):
    with (ROOT / filename).open(encoding='utf-8') as stream:
        return list(csv.DictReader(stream))


def validate(condition, message):
    if not condition:
        raise ValueError(message)


def sequences(filename):
    rows = read(filename)
    for order, (key, seq) in enumerate(groupby(rows, lambda r: int(r['order'])), 1):
        batch = list(seq)
        validate(key == order and len(batch) == 3, f'Bad sequence {key}')
        validate(len({r['build'] for r in batch}) == 1, 'Build changed within a sequence')
        yield batch[0]['build'], batch


def summary(runs):
    return {k: median(r[k] for r in runs) for k in runs[0]}


def row(*fields):
    print('| ' + ' | '.join(map(str, fields)) + ' |')


def header(*names):
    print()
    row(*names)
    row('---', *(['---:'] * (len(names) - 1)))


def deliveries(filename='delivery.csv'):
    groups = defaultdict(list)
    for build, batch in sequences(filename):
        validate([r['phase'] for r in batch] == ['join', 'tp1', 'tp2'], 'Phase order')
        link = int(batch[0]['Mbps'])
        last = batch[-1]
        for r in batch:
            validate(r['seed'] == '0' and int(r['Mbps']) == link, 'Scenario changed')
            validate(0 < float(r['first']) <= float(r['all']) and int(r['installed']) >= 256, 'Incomplete')
            for key in ('down', 'up', 'scpu', 'ccpu', 'srss', 'crss', 'p95', 'frames'):
                validate(math.isfinite(float(r[key])) and float(r[key]) > 0, key)
        def total(k):
            return sum(float(r[k]) for r in batch)
        validate(all(int(last['total_' + k]) >= total(k) for k in ('down', 'up')), 'Session traffic')
        validate(float(last['session_s']) > total('all'), 'Session time')
        groups[link, build].append(dict(
            seconds=total('all'), join=float(batch[0]['first']),
            tp1=float(batch[1]['first']), tp2=float(batch[2]['first']),
            down=total('down') / 1e6, up=total('up') / 1e6,
            mb=(total('down') + total('up')) / 1e6,
            session_s=float(last['session_s']),
            session_mb=(int(last['total_down']) + int(last['total_up'])) / 1e6,
            server=total('scpu'), client=total('ccpu'), cpu=total('scpu') + total('ccpu'),
            p95=max(float(r['p95']) for r in batch),
            srss=max(int(r['srss']) for r in batch), crss=max(int(r['crss']) for r in batch)))
    return groups


def report(samples):
    validate(set(samples) == {(k, p) for k in (0, 2) for p in PROFILES}, 'Missing control')
    stats = {key: summary(runs) for key, runs in samples.items()}
    for link, title in ((0, 'Unshaped loopback'), (2, '2 Mbps per direction')):
        print(f'\n## {title}')
        header('Mode', 'Runs', '768 targets, s', 'Range, s', 'Targets/s', 'Down, MB', 'Up, MB', 'Total, MB')
        for build in PROFILES:
            times = [r['seconds'] for r in samples[link, build]]
            validate(len(times) == (1 if link == 2 and build == 'C2ME' else 3), 'Run count')
            r = stats[link, build]
            limits = f'{min(times):.3f}–{max(times):.3f}' if len(times) > 1 else '—'
            row(build, len(times), f"{r['seconds']:.3f}", limits, f"{N/r['seconds']:.1f}",
                *(f'{r[k]:.3f}' for k in ('down','up','mb')))
        print('\n### First target, whole session and resource use')
        header('Mode', 'Join, s', 'TP1, s', 'TP2, s', 'Session, s', 'Session, MB',
               'Server CPU, s', 'Client CPU, s', 'CPU sum, s', 'Worst phase P95, ms', 'Peak RSS, MiB (S / C)')
        for build in PROFILES:
            r = stats[link, build]
            row(build, *(f'{r[k]:.3f}' for k in ('join','tp1','tp2','session_s','session_mb')),
                *(f'{r[k]:.2f}' for k in ('server','client','cpu','p95')), f"{r['srss']} / {r['crss']}")
        print('\n### Hybrid relative to each control')
        header('Control', 'Targets/s', 'Window time', 'Window bytes', 'Session bytes', 'Server CPU', 'Client CPU', 'Total CPU')
        h = stats[link, 'Hybrid']
        for build in ('Dual','Full','C2ME'):
            ref = stats[link, build]
            row(build, f"{ref['seconds']/h['seconds']-1:+.2%}",
                *(f'{h[k]/ref[k]-1:+.2%}' for k in ('seconds','mb','session_mb','server','client','cpu')))


def profiles():
    print('\n## Additional unshaped profiles')
    print('\nThese exploratory tests ran separately after the main rotation. The Hybrid and Full rows '
          'in this table are one later repeat each. Use the main rotation for the default comparison. '
          'The profiles change multiple settings together. See [method](METHOD.md) for the JVM arguments.')
    samples = deliveries('profiles.csv')
    header('Profile', 'Runs', '768 targets, s', 'Range, s', 'Targets/s', 'Total, MB',
           'Join, s', 'TP1, s', 'TP2, s', 'Server CPU, s', 'Client CPU, s', 'Worst phase P95, ms')
    for name in ('Hybrid', 'Full', 'Window', 'Compact'):
        runs = samples[0, name]
        validate(len(runs) == (3 if name in ('Window', 'Compact') else 1), 'Profile run count')
        r = summary(runs)
        bounds = [v['seconds'] for v in runs]
        span = f'{min(bounds):.3f}–{max(bounds):.3f}' if len(runs)>1 else '—'
        row(name, len(runs), f"{r['seconds']:.3f}", span, f"{N/r['seconds']:.1f}",
            *(f'{r[k]:.3f}' for k in ('mb','join','tp1','tp2')),
            *(f'{r[k]:.2f}' for k in ('server','client','p95')))


def generation():
    print('\n## Dedicated server generation')
    print('\nOne sequence per build. Both modes of the previous build use the same server JAR. '
          'The client delivery setting has no effect on this workload.')
    header('Build', '768 targets, s', 'Targets/s', 'Server CPU, s', 'Peak RSS, MiB')
    seen = []
    for build, seq in sequences('generation.csv'):
        seen.append(build)
        validate([int(r['center']) for r in seq] == [65536,65664,65792], 'Target regions')
        validate([int(r['step']) for r in seq] == [0,1,2], 'Wrong step')
        seconds = sum(float(r['seconds']) for r in seq)
        cpu = sum(float(r['cpu_s']) for r in seq)
        validate(seconds > 0 and cpu > 0, 'Missing samples')
        row('Previous V6' if build == 'Dual' else build, f'{seconds:.3f}', f'{N/seconds:.1f}',
            f'{cpu:.2f}', max(int(r['peak_MiB']) for r in seq))
    validate(seen == ['Hybrid', 'Dual', 'C2ME'], 'Server profiles')


def sampling():
    rows = read('sampling.csv')
    validate(len(rows) == 10 and all(int(r['chunks']) == 768 for r in rows), 'Sampler inputs')
    validate([r['first'] for r in rows] == ['scalar', 'tile'] * 5, 'Sampler ordering')
    scalar, tile = [median(float(r[k]) for r in rows) for k in ('scalar_ms', 'tile_ms')]
    print('\n## Isolated terrain sampling')
    print(f'\nThe median over ten alternating pairs on 768 tiles was {scalar:.3f} ms with the scalar sampler '
          f'and {tile:.3f} ms with the tile sampler ({tile/scalar - 1:+.2%} elapsed time). '
          'Only soil and cave intervals are timed. Actual delivery also includes decorations, structures, '
          'lighting, proof exchange and installation.')


if __name__ == '__main__':
    report(deliveries())
    profiles()
    generation()
    sampling()
