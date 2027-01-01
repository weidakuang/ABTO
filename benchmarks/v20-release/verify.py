"""Print all comparison tables using only the Python standard library and windows.csv."""
import csv
import math
from collections import defaultdict
from itertools import groupby
from pathlib import Path
from statistics import median

ROOT = Path(__file__).resolve().parent
TARGETS = 768
PROFILES = {
    'Beta': ('0.1.4-beta', 'abto:ordered_v5', 'Stock'),
    'Beta Compact': ('0.1.4-beta', 'abto:ordered_v5', 'Compact'),
    'Dev V5 Compact': ('0.1.5-dev', 'abto:ordered_v5', 'Compact'),
    'Dev V6 Compact': ('0.1.5-dev', 'abto:relief_v6', 'Compact')
}


def need(condition, error):
    if not condition:
        raise ValueError(error)


def reads(path=ROOT/'windows.csv'):
    with path.open(encoding='utf-8') as file:
        rows = list(csv.DictReader(file))
    for n, (order, group) in enumerate(groupby(rows, key=lambda r: int(r['order'])), 1):
        seq = list(group)
        need(n == order and len(seq) == 3, 'Expected three windows per run in chronological order')
        need([r['phase'] for r in seq] == ['join', 'tp1', 'tp2'], 'Phase sequence')
        profile = seq[0]['profile']
        for r in seq:
            need(r['profile'] == profile and int(r['round']) == (n - 1)//4 + 1, 'Round or profile changed')
            need((r['version'], r['preset'], r['jvm']) == PROFILES[profile], 'Unexpected configuration')
            need(r['seed'] == '0' and int(r['installed']) >= 256, 'Target sample')
            need(0 < float(r['first']) <= float(r['all']), 'First target after end of measurement')
            for key in ('down','up','scpu','ccpu','frames','p95','srss','crss','all'):
                need(math.isfinite(float(r[key])) and float(r[key]) > 0, key)
        last = seq[-1]
        duration = sum(float(r['all']) for r in seq)
        down, up = (sum(int(r[k]) for r in seq) for k in ('down', 'up'))
        cpu_s, cpu_c = (sum(float(r[k]) for r in seq) for k in ('scpu', 'ccpu'))
        session = int(last['total_down']) + int(last['total_up'])
        need(session >= down + up and float(last['session_s']) >= duration, 'Whole-session accounting')
        yield profile, dict(
            order=order, repetition=int(last['round']), time=duration, tps=TARGETS/duration,
            down=down/1e6, up=up/1e6, mb=(down+up)/1e6,
            session_s=float(last['session_s']), session_mb=session/1e6, gap_mb=(session-down-up)/1e6,
            server=cpu_s, client=cpu_c, cpu=cpu_s+cpu_c, p95=max(float(r['p95']) for r in seq),
            srss=max(int(r['srss']) for r in seq), crss=max(int(r['crss']) for r in seq),
            **{r['phase'] + '_' + k: float(r[k]) for r in seq for k in ('first','all')})


def groups(complete=True):
    result = defaultdict(list)
    for mode, run in reads():
        result[mode].append(run)
    if complete:
        for p in PROFILES:
            need([r['repetition'] for r in result[p]] == [1, 2, 3], 'Incomplete rounds for ' + p)
    return result


def summarize(g):
    return {p: {k: median(sample[k] for sample in runs) for k in runs[0]} for p,runs in g.items()}


def row(*fields):
    print('| ' + ' | '.join(str(f) for f in fields) + ' |')


def header(*fields):
    print()
    row(*fields)
    row('---', *(['---:']*(len(fields)-1)))


def tables():
    g = groups()
    s = summarize(g)
    print('## Delivery across 768 targets')
    header('Profile','Time, s','Range, s','Targets/s','Down, MB','Up, MB','Both, MB','Session, s','Session, MB')
    for profile in PROFILES:
        r = s[profile]
        times = [v['time'] for v in g[profile]]
        row(profile, f"{r['time']:.3f}", f"{min(times):.3f}–{max(times):.3f}", f"{r['tps']:.1f}",
            *(f'{r[k]:.3f}' for k in ('down','up','mb','session_s','session_mb')))
    print('\n## Time to the first and last target in each phase')
    header('Profile','Join first, s','Join all, s','TP1 first, s','TP1 all, s','TP2 first, s','TP2 all, s')
    for profile in PROFILES:
        row(profile, *(f"{s[profile][phase+'_'+k]:.3f}" for phase in ('join','tp1','tp2') for k in ('first','all')))
    print('\n## Process and frame measurements')
    header('Profile','Server CPU, s','Client CPU, s','Combined CPU, s','Worst phase P95, ms','Server peak, MiB','Client peak, MiB')
    for profile in PROFILES:
        r = s[profile]
        row(profile, *(f'{r[k]:.2f}' for k in ('server','client','cpu','p95')),r['srss'],r['crss'])
    print('\n## Change relative to each control')
    print('\nPositive numbers mean more of the named quantity. Lower time and traffic are preferable. Higher throughput is preferable.')
    header('Profile vs control','Elapsed','Targets/s','Window traffic','Session traffic','Server CPU','Client CPU','Combined CPU','Join first','Worst phase P95')
    for p,q in [('Dev V6 Compact','Beta'),('Dev V6 Compact','Beta Compact'),
                ('Dev V6 Compact','Dev V5 Compact'),('Dev V5 Compact','Beta Compact'),('Beta Compact','Beta')]:
        row(p+' vs '+q, *(f'{s[p][k]/s[q][k]-1:+.2%}' for k in
            ('time','tps','mb','session_mb','server','client','cpu','join_first','p95')))
    print('\n## Within-round comparisons')
    print('\nThe counts show how many of three rounds the first profile used less time, traffic or CPU than the second. Medians can rank builds differently when results vary by round.')
    header('Profile vs control','Faster delivery','Less window traffic','Less session traffic','Lower combined CPU time')
    for p,q in [('Dev V6 Compact','Beta'),('Dev V6 Compact','Beta Compact'),('Dev V5 Compact','Beta Compact'),('Beta Compact','Beta')]:
        row(p+' vs '+q, *(sum(a[k] < b[k] for a,b in zip(g[p], g[q])) for k in ('time','mb','session_mb','cpu')))
    print('\n## Individual runs in execution order')
    header('Run','Round','Profile','Time, s','Targets/s','Window MB','Pause MB','Session MB','Combined CPU, s')
    for p,r in reads():
        row(r['order'],r['repetition'],p,f"{r['time']:.3f}",f"{r['tps']:.1f}",
            *(f'{r[k]:.3f}' for k in ('mb','gap_mb','session_mb')),f"{r['cpu']:.2f}")


if __name__ == '__main__':
    tables()
