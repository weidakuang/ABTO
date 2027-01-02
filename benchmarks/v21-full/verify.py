"""Validate the trial records and recompute the tables. Use Python 3.10+ without -O."""
import csv
import math
import statistics as st
from collections import defaultdict
from pathlib import Path
from sys import argv

ROOT = Path(__file__).resolve().parent
SETS = ('v5a', 'v5b', 'v6')
MODES = (3, 4)


def records(path):
    with (ROOT / path).open(newline='') as f:
        for row in csv.DictReader(f):
            yield {k: (v if k in ('trial', 'set') else float(v)) for k, v in row.items()}


def p95(xs):
    return sorted(xs)[math.ceil(.95 * len(xs)) - 1]


def table(name, data):
    print('\n' + name)
    for key, (a, b) in data.items():
        delta = f'{b/a-1:+.2%}' if a else 'n/a'
        print(f'{key:22s} {a:11.3f} {b:11.3f} {delta:>10s}')


def replay(sets):
    samples = defaultdict(list)
    batches = defaultdict(list)
    smaller = equal = larger = 0
    for name in sets:
        sizes = {}
        for suffix, key, step, dest in [('', 'index', 1, samples), ('-batches', 'start', 32, batches)]:
            expected = {(r, i, m) for r in range(4) for i in range(0, 1024, step) for m in MODES}
            for row in records(name + suffix + '.csv'):
                i, m = row[key], row['mode']
                expected.remove((row['round'], i, m))
                assert all(x >= 0 for x in row.values())
                if step == 1:
                    assert 33 < row['wire_B'] < row['canonical_B'] + 33
                    size = (row['canonical_B'], row['wire_B'])
                    assert sizes.setdefault((i, m), size) == size
                dest[m].append(row)
            assert not expected
        for i in range(1024):
            a, b = (sizes[i, m] for m in MODES)
            assert a[0] == b[0]
            smaller += b[1] < a[1]
            equal += b[1] == a[1]
            larger += b[1] > a[1]
        if name != 'v6':
            assert sum(sizes[i, 3][1] for i in range(1024)) == {'v5a': 4348393, 'v5b': 4346444}[name]
    stats = {}
    for label, key, fn, unit in [
        ('mean B', 'wire_B', st.mean, 1), ('P95 B', 'wire_B', p95, 1),
        ('encode P50 us', 'encode_ns', st.median, 1000), ('encode P95 us', 'encode_ns', p95, 1000),
        ('decode P50 us', 'decode_ns', st.median, 1000), ('decode P95 us', 'decode_ns', p95, 1000)]:
        stats[label] = [fn([r[key] for r in samples[m]]) / unit for m in MODES]
    for kind, unit, div in [('cpu_ns', 'CPU us', 32000), ('alloc_B', 'heap B', 32)]:
        for col in ('encode', 'decode', 'both'):
            cols = ['encode', 'decode'] if col == 'both' else [col]
            stats[col+' '+unit] = [st.mean(sum(r[k+'_'+kind] for k in cols) for r in batches[m])/div for m in MODES]
    table(', '.join(sets) + '    mode 3       mode 4', stats)
    print(f'{smaller} smaller, {equal} equal, {larger} larger')


def references():
    native = {(r['set'], r['index']): (r['mode3_B'], r['mc_deflate6_B']) for r in records('native.csv')}
    assert len(native) == 2048
    vanilla = compact = 0
    arch = (ROOT / 'architectures.txt').read_text().splitlines()
    for name in SETS:
        idx = arch.index(name)
        assert arch[idx+2:idx+4] == arch[idx+6:idx+8]
        assert arch[idx+1].split()[-1] == arch[idx+5].split()[-1]
        assert arch[idx+4].startswith('x86_64') and arch[idx+8].startswith('aarch64')
        assert arch[idx+9] == 'streams byte-identical'
        rows = list(records(name + '.csv'))
        for mode in MODES:
            expected = int(arch[idx+mode-1].split()[1])
            assert sum(r['wire_B'] for r in rows if r['mode'] == mode and r['round'] == 0) == expected
        if name == 'v6':
            continue
        for r in rows:
            if r['round'] != 0:
                continue
            old, mc = native[name, r['index']]
            if r['mode'] == 3:
                assert old == r['wire_B']
            else:
                vanilla += mc
                compact += r['wire_B']
    print(f'V5 reconstructed Minecraft {vanilla:.0f} B, compact {compact:.0f} B, {compact/vanilla-1:+.2%}')
    mixed = list(records('mixed.csv'))
    assert {r['trial'] for r in mixed} == {'mix-oldserver-full', 'mix-oldclient-full'}
    for r in mixed:
        assert r['strict_mismatch'] == r['failed'] == 0
        assert r['all_installed'] >= 1024 and r['full_reproved'] >= 1024
        assert r['generated'] == 0


def flights(path, variant, cases):
    groups = defaultdict(list)
    for r in records(path):
        version, case, run = r['trial'].split('-')
        assert version in ('old', variant) and case in cases
        assert r['strict_mismatch'] == r['failed'] == 0
        assert r['all_installed'] >= 1024 and r['all_strict_match'] >= 1024
        assert r['holds'] == (3 if case == 'stress' else 0)
        assert r['flight_ms'] + r['join_ms'] == r['total_ms']
        if case == 'full':
            assert r['generated'] == 0 and r['verified_full_sent'] > 0 and r['full_reproved'] > 0
        r['bytes'] = r['up'] + r['down']
        r['B/installed'] = r['bytes'] / r['installed']
        r['CPU s'] = r['scpu'] + r['ccpu']
        r['ms CPU/installed'] = r['CPU s'] * 1000 / r['installed']
        r['target/s'] = 768000 / r['flight_ms']
        groups[case, version].append(r)
    for case in cases:
        rows = [groups[case, version] for version in ('old', variant)]
        assert len(rows[0]) == len(rows[1]) == cases[case]
        assert all(len({r['trial'] for r in group}) == cases[case] for group in rows)
        stats = {k: [st.median(r[k] for r in group) for group in rows] for k in (
            'first_ms', 'total_ms', 'flight_ms', 'target/s', 'installed', 'verified_full_sent', 'bytes',
            'B/installed', 'CPU s', 'scpu', 'ccpu', 'ms CPU/installed', 'interest_to_offer_p95', 'confirmed_p95', 'installed_p95',
            'gap_p95', 'gap_max', 'tick_p95', 'frame_p95', 'corrections')}
        table(variant + ' ' + case + f' medians, n={len(rows[0])} per build', stats)


if __name__ == '__main__':
    if not __debug__:
        raise RuntimeError('Use Python with assertions enabled')
    for name in SETS:
        replay((name,))
    replay(SETS)
    references()
    if '--codec-only' not in argv:
        flights('flight.csv', 'pack', {'full': 4, 'plain': 3, 'stress': 1})
        flights('ready.csv', 'ready', {'full': 3})
        for filename, source in [('queues.csv', 'flight.csv'), ('ready-queues.csv', 'ready.csv')]:
            rows = list(records(filename))
            assert {r['trial'] for r in rows} == {r['trial'] for r in records(source) if '-full-' in r['trial']}
            for old in (True, False):
                group = [r for r in rows if r['trial'].startswith('old') == old]
                assert all(0 <= r['authority_pending'] <= r['offered'] and r['samples'] > 0 for r in group)
                pending = sum(r['authority_pending'] for r in group) / sum(r['offered'] for r in group)
                print(filename, 'control' if old else 'candidate', f'{pending:.2%} of observed offers awaiting authority')
