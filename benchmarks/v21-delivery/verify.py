"""Recompute each flight statistic with the standard library. Run from any directory."""
from collections import defaultdict
import csv
import re
from pathlib import Path
from statistics import median


ROOT = Path(__file__).resolve().parent


def load(name):
    with (ROOT / name).open(newline='') as f:
        yield from csv.DictReader(f)


def results(table):
    waits = defaultdict(list)
    for r in load(table + '-waits.csv'):
        series = waits[r['trial']]
        assert int(r['new_target']) == len(series)
        series.append(int(r['wait_us']) / 1000)
    data = {}
    for entry in load(table + '.csv'):
        trial = entry.pop('trial')
        assert trial not in data
        r = {k: float(v) for k, v in entry.items()}
        w = sorted(waits.pop(trial))
        assert len(w) == 768 and min(w) >= 0
        assert 0 <= r['first_ms'] <= r['join_ms']
        assert r['flight_ms'] > 0 and r['join_ms'] + r['flight_ms'] == r['total_ms']
        assert r['strict_mismatch'] == r['failed'] == 0
        assert r['holds'] == (3 if 'stress' in trial else 0)
        assert r['installed'] >= 1024 and r['moving_installed'] >= 768
        if 'full' in trial:
            assert r['verified_full_sent'] >= 1024 and r['generated'] == 0
        r.update(wait50=median(w), wait95=w[729], wait99=w[760], waitmax=w[-1],
                 visible_immediately=100 * w.count(0) / 768,
                 target_rate=768000 / r['flight_ms'],
                 install_rate=1000 * r['moving_installed'] / r['flight_ms'],
                 cpu=r['scpu'] + r['ccpu'], payload_mb=(r['down'] + r['up']) / 1e6,
                 bytes_per_install=(r['down'] + r['up']) / r['installed'],
                 cpu_per_install=1000 * (r['scpu'] + r['ccpu']) / r['installed'],
                 server_per_install=1000 * r['scpu'] / r['installed'],
                 client_per_install=1000 * r['ccpu'] / r['installed'])
        data[trial] = r
    assert data and not waits
    if table in ('flight', 'confirm'):
        prefix = 'confirm-' if table == 'confirm' else ''
        phases = defaultdict(list)
        for leg in load(prefix + 'legs.csv'):
            series = phases[leg.pop('trial')]
            assert int(leg['phase']) == len(series)
            assert int(leg['targets']) == (128 if series else 256)
            series.append({k: float(v) for k, v in leg.items()})
        assert set(phases) == set(data)
        for trial, r in data.items():
            legs = phases[trial]
            assert len(legs) == 7 and legs[0]['ms'] == r['join_ms']
            assert sum(l['ms'] for l in legs) == r['total_ms']
            for k in ('down', 'up', 'scpu', 'ccpu'):
                assert abs(sum(l[k] for l in legs) - r[k]) < 1e-6
                assert abs(sum(l[k] for l in legs[1:]) - r['flight_' + k]) < 1e-6
            r['slowest_leg_ms'] = max(l['ms'] for l in legs[1:])
        followup = set()
        for entry in load(prefix + 'followup.csv'):
            trial = entry.pop('trial')
            assert trial not in followup
            followup.add(trial)
            tail = {k: float(v) for k, v in entry.items()}
            r = data[trial]
            assert 995 <= tail['after_ms'] < 1300
            assert all(tail[k] >= r[k] for k in ('down', 'up', 'scpu', 'ccpu'))
            r.update(post_ms=tail['after_ms'], server_mib=tail['srss_max_mib'], client_mib=tail['crss_max_mib'],
                     post_scpu=tail['scpu'], post_ccpu=tail['ccpu'], post_cpu=tail['scpu'] + tail['ccpu'],
                     post_mb=(tail['down'] + tail['up']) / 1e6)
        assert followup == set(data)
    return data


def group(data, prefix):
    records = [v for k, v in data.items() if k.startswith(prefix + '-')]
    assert records, prefix
    return {k: median(r[k] for r in records) for k in records[0]}


def show(data, names):
    print('measure', *names)
    groups = [group(data, n) for n in names]
    fields = ('first_ms join_ms flight_ms total_ms target_rate install_rate wait50 wait95 wait99 waitmax slowest_leg_ms '
              'visible_immediately confirmed_p95 installed_p95 interest_to_offer_p95 tick_p95 frame_p95 '
              'gap_p95 gap_max scpu ccpu cpu cpu_per_install payload_mb bytes_per_install installed moving_installed '
              'verified_full_sent strict_match strict_mismatch failed corrections post_ms post_scpu post_ccpu post_cpu '
              'post_mb server_mib client_mib')
    for k in fields.split():
        print(k, *(round(g[k], 5) for g in groups))


def check_builds(scheduled, confirmation):
    hashes = {}
    fixtures = {}
    seen = set()
    for row in load('builds.csv'):
        name = row['trial']
        assert name not in seen
        seen.add(name)
        assert int(row['generation_ceiling']) == (3 if name.startswith('new-plain-') else 2)
        variant = name.split('-')[0]
        if variant in ('new', 'fixed'):
            variant = 'trial'
        for column, table in [('client_sha256', hashes), ('fixture_sha256', fixtures)]:
            value = row[column]
            assert re.fullmatch('[a-f0-9]{64}', value) and table.setdefault(variant, value) == value
    assert seen == set(scheduled) | set(confirmation)
    assert len(hashes) == len(fixtures) == 4
    text = (ROOT / 'checks.txt').read_text()
    assert all(v in text for v in hashes.values())
    assert text.count('1024 legacy and 1024 compact frames verified') == 6
    modes = [0, 0]
    for group in ('v5a', 'v5b', 'v6'):
        lengths = {}
        for row in load('../v21-full/' + group + '.csv'):
            key = (int(row['index']), int(row['mode']))
            assert lengths.setdefault(key, int(row['wire_B'])) == int(row['wire_B'])
        assert len(lengths) == 2048
        for mode in (3, 4):
            total = sum(lengths[i, mode] for i in range(1024))
            for arch in ('aarch64', 'x86_64'):
                assert f'{arch} mode={mode} identical=1024 bytes={total}' in text
            modes[mode - 3] += total
        assert all(lengths[i, 4] < lengths[i, 3] for i in range(1024))
    print('Complete bytes by mode', *modes, 'savings', round((1 - modes[1] / modes[0]) * 100, 2))


if __name__ == '__main__':
    if not __debug__:
        raise RuntimeError('Enable Python assertions for validation')
    output = results('flight')
    assert len(output) == 18
    show(output, ['prior-plain', 'old-plain', 'fixed-plain', 'new-plain'])
    show(output, ['old-full', 'new-full'])
    show(output, ['old-stress', 'new-stress'])
    print('Validated flights', len(output))
    if (ROOT / 'confirm.csv').is_file():
        final = results('confirm')
        assert len(final) == 4
        show(final, ['old-plain', 'ship-plain'])
        if (ROOT / 'builds.csv').is_file():
            check_builds(output, final)
    print('Exploratory flights', len(results('exploratory')))
