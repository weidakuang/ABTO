"""Check the sanitized trials and print medians. No game installation required."""
import csv
from pathlib import Path
from statistics import median

ROOT = Path(__file__).parent

def load(name):
    with (ROOT / name).open(newline='') as f:
        rows = list(csv.DictReader(f))
    assert len({r['trial'] for r in rows}) == len(rows) > 0
    return [{k: (v if k == 'trial' else float(v)) for k, v in r.items()} for r in rows]

def label(row):
    return '0.2.0' if row['trial'].startswith('old') else '0.2.1-dev'

def summary(name, rows, columns):
    print('\n' + name)
    groups = [[r for r in rows if label(r) == build] for build in ('0.2.0', '0.2.1-dev')]
    assert len(groups[0]) == len(groups[1]) >= 3
    print(f"{'measurement':<24} {'0.2.0':>10} {'0.2.1-dev':>10} {'change':>10}")
    for key in columns:
        before, after = [median(row[key] for row in group) for group in groups]
        delta = f"{(after/before-1):+.2%}" if before else 'n/a'
        print(f"{key:<24} {before:10.3f} {after:10.3f} {delta:>10}")

def verify_native(filename, setup):
    native = load(filename)
    for r in native:
        assert abs(sum(r[f'phase{i}_s'] for i in range(1, 4)) - r['total_s']) < 0.002
        assert r['cpu_s'] > 0 and r['captures'] >= 768
        r['ready_per_s'] = 768 / r['total_s']
        r['slowest_area_s'] = max(r[f'phase{i}_s'] for i in range(1, 4))
    summary('x64 forced generation / ' + setup, native, ['total_s','ready_per_s','cpu_s','rss_mib',
        'slowest_area_s','tick_samples','gaps_over_100ms','gaps_over_250ms','tick_p95_ms','tick_max_ms','max_gc_ms','max_old_park_ms'])


def verify():
    verify_native('generation.csv', 'fixed, Parallel GC')
    verify_native('generation-adaptive.csv', 'adaptive, Parallel GC')
    verify_native('generation-g1.csv', 'fixed, G1')
    populated, = load('saved-region.csv')
    assert populated['empty'] > 0 and populated['native_scan'] >= 1
    delivery = load('flight.csv')
    for r in delivery:
        assert 0 < r['first_ms'] <= r['join_ms'] < r['total_ms']
        assert r['join_ms'] + r['flight_ms'] == r['total_ms']
        assert r['installed'] >= 1024 and r['strict_match'] >= r['installed']
        assert r['confirmed'] == r['installed'] and r['all_installed'] >= r['strict_match']
        assert r['all_strict_match'] >= r['strict_match']
        assert r['strict_mismatch'] == 0 and r['failed'] == 0
        assert r['moving_verified_full_sent'] == 0 and r['verified_full_sent'] == 1
        assert r['holds'] == (3 if 'stress' in r['trial'] else 0)
        assert 0 < r['flight_down'] <= r['down'] and 0 < r['flight_up'] <= r['up']
        r['game_mb'] = (r['down'] + r['up']) / 1e6
        r['moving_mb'] = (r['flight_down'] + r['flight_up']) / 1e6
        r['cpu_s'] = r['scpu'] + r['ccpu']
        r['moving_cpu_s'] = r['flight_scpu'] + r['flight_ccpu']
        r['bytes_per_install'] = (r['down'] + r['up']) / r['installed']
        r['cpu_ms_per_install'] = r['cpu_s'] * 1000 / r['installed']
        r['targets_per_s'] = 768000 / r['flight_ms']
        r['installs_per_s'] = r['moving_installed'] * 1000 / r['flight_ms']
        r['predictions_per_s'] = r['moving_generated'] * 1000 / r['flight_ms']
        r['snapshots_per_s'] = r['moving_authoritative_pristine_capture'] * 1000 / r['flight_ms']
    for scenario in ('plain', 'stress'):
        sample = [r for r in delivery if scenario in r['trial']]
        summary('Flight / ' + scenario, sample, ['first_ms','total_ms','flight_ms','gap_max','gap_p95',
            'generated_p95','confirmed_p95','installed_p95','tick_p95','tick_max','frame_p95',
            'targets_per_s','installs_per_s','predictions_per_s','snapshots_per_s','installed',
            'cancelled','corrections','game_mb','moving_mb','scpu','ccpu','cpu_s','moving_cpu_s',
            'bytes_per_install','cpu_ms_per_install'])
    for version in ('0.2.0', '0.2.1-dev'):
        rows = [r for r in delivery if label(r) == version]
        print(version, 'session and flight totals',
              {k: round(sum(r[k] for r in rows), 3) for k in
               ['down','up','cpu_s','flight_down','flight_up','moving_cpu_s']})
        print(version, {key: int(sum(r[key] for r in rows)) for key in
            ['installed','strict_match','strict_mismatch','failed','verified_full_sent','moving_verified_full_sent',
             'all_installed','all_strict_match']})

if __name__ == '__main__':
    if not __debug__:
        raise SystemExit('Run with Python assertions enabled.')
    verify()
