"""Render the supplementary measurement tables from the redacted records."""
from verify import group, results


FIELDS = [
    ('first_ms','First target (ms)',1),
    ('join_ms','Initial 256 (ms)',1),
    ('total_ms','All 1,024 (ms)',1),
    ('flight_ms','Flight only (ms)',1),
    ('target_rate','New targets/s',2),
    ('install_rate','All flight installs/s',2),
    ('installed','All installs to final marker',1),
    ('moving_installed','Flight installs',1),
    ('slowest_leg_ms','Slowest leg (ms)',1),
    ('wait50','Target wait P50 (ms)',2),
    ('wait95','Target wait P95 (ms)',2),
    ('wait99','Target wait P99 (ms)',2),
    ('waitmax','Longest target wait (ms)',2),
    ('visible_immediately','Ready on entry (%)',2),
    ('interest_to_offer_p95','Interest to offer P95 (ms)',2),
    ('confirmed_p95','Client confirmation P95 (ms)',2),
    ('installed_p95','Final candidate to install P95 (ms)',2),
    ('gap_p95','Install gap P95 (ms)',2),
    ('gap_max','Longest gap (ms)',2),
    ('tick_p95','Server tick interval P95 (ms)',2),
    ('frame_p95','Client frame interval P95 (ms)',2),
    ('scpu','Server CPU (s)',2),
    ('ccpu','Client CPU (s)',2),
    ('cpu','Combined CPU (s)',2),
    ('server_per_install','Server CPU per install (ms)',2),
    ('client_per_install','Client CPU per install (ms)',2),
    ('cpu_per_install','Combined CPU per install (ms)',2),
    ('server_mib','Server RSS, highest sample (MiB)',1),
    ('client_mib','Client RSS, highest sample (MiB)',1),
    ('down','Downstream (B)',1),
    ('up','Upstream (B)',1),
    ('payload_mb','TCP payload (MB)',4),
    ('bytes_per_install','TCP bytes per install',2),
    ('verified_full_sent','Full recoveries sent',1),
    ('strict_match','Strict matches',1),
    ('strict_mismatch','Strict mismatches',1),
    ('failed','Failed candidates',1),
    ('corrections','Movement corrections',1),
    ('post_ms','Follow-up delay (ms)',1),
    ('post_scpu','Extended server CPU (s)',2),
    ('post_ccpu','Extended client CPU (s)',2),
    ('post_cpu','Extended combined CPU (s)',2),
    ('post_mb','Extended TCP payload (MB)',4),
]


def section(title, data, names, reference=0):
    print('## ' + title)
    print()
    rows = [group(data, n) for n in names]
    print('| Metric | ' + ' | '.join(names) + ' | Last vs ' + names[reference] + ' |')
    print('| --- |' + ' ---: |' * (len(names)+1))
    for key, label, digits in FIELDS:
        values = [r[key] for r in rows]
        change = f'{(values[-1]/values[reference]-1)*100:+.2f}%' if values[reference] else '—'
        print('| ' + label + ' | ' + ' | '.join(f'{v:,.{digits}f}' for v in values) + ' | ' + change + ' |')
    print()


def pairs(data, names):
    for base, target in names:
        a, b = data[base], data[target]
        fields = ('total_ms', 'target_rate', 'wait95', 'confirmed_p95', 'scpu', 'ccpu', 'payload_mb')
        changes = [f'{100*(b[k]/a[k]-1):+.2f}%' for k in fields]
        print('| ' + base + ' | ' + target + ' | ' + ' | '.join(changes) + ' |')


def individual(data):
    print('| Trial | Complete (s) | Targets/s | Wait P95 (ms) | Server CPU (s) | Client CPU (s) | TCP (MB) | Installs |')
    print('| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |')
    for trial, r in data.items():
        print(f"| {trial} | {r['total_ms']/1000:.3f} | {r['target_rate']:.2f} | {r['wait95']:.2f} | "
              f"{r['scpu']:.2f} | {r['ccpu']:.2f} | {r['payload_mb']:.4f} | {r['installed']:.0f} |")


if __name__ == '__main__':
    flights = results('flight')
    confirmation = results('confirm')
    print('# All delivery measurements\n')
    print('See the [method](METHOD.md) for build names and timing boundaries. Each block reports medians of per-trial values. Percent changes use unrounded values. Positive rates are faster. Lower waits, CPU time and byte counts are preferable. Extended counters include the extra second after the final marker. A dash means that the reference is zero.\n')
    print('The fixed two-worker group is the candidate at the original ceiling. The higher ceiling in new-plain was removed. Both new-full and new-stress used the original two-worker ceiling. The ship trials used the final rebuild.\n')
    section('Ordinary dual generation, three trials per group', flights, ['prior-plain','old-plain','new-plain','fixed-plain'], 1)
    section('Complete verified delivery, two trials per group', flights, ['old-full','new-full'])
    section('Shared-worker contention, one run per group', flights, ['old-stress','new-stress'])
    section('Final rebuild, two additional trials per group', confirmation, ['old-plain','ship-plain'])
    print('## Changes within each rotation block\n')
    print('Each line compares the two runs within one block. Positive target rates are favorable. For the other columns negative values are favorable. The order alternates for the final two pairs.\n')
    print('| Control | Candidate | Complete | Targets/s | Wait P95 | Confirmation P95 | Server CPU | Client CPU | TCP |')
    print('| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |')
    pairs(flights, [(f'old-plain-{i+5}', f'fixed-plain-{i}') for i in (1,2,3)])
    pairs(flights, [('old-full-3','new-full-1'), ('old-full-4','new-full-2')])
    pairs(confirmation, [('old-plain-9','ship-plain-1'), ('old-plain-10','ship-plain-2')])
    print()
    print('## Individual trials in run order\n')
    individual(flights)
    print()
    individual(confirmation)
