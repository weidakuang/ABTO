"""Run an isolated server workload with a local JDK, game files and accepted EULA."""
import argparse
from pathlib import Path as P
import os, json, time, tempfile, shutil
import subprocess as sp

def log(*values):
    print(time.strftime('%T'), *values, flush=True)


def usage(p):
    stat = P('/proc', str(p.pid), 'stat').read_text().rsplit(')', 1)[-1].split()
    return ((int(stat[11]) + int(stat[12])) / os.sysconf('SC_CLK_TCK'),
            round(int(stat[21]) * os.sysconf('SC_PAGE_SIZE') / 1048576))


def commands(p, s):
    p.stdin.write(s + '\n')
    p.stdin.flush()


def run(kind, args):
    support, bench = args.forge, args.work
    host = P(tempfile.mkdtemp(prefix=kind + '-server-', dir=bench))
    (bench / (kind + '-server.path')).write_text(str(host))
    for d in ['home', 'mods', 'config']:
        (host / d).mkdir()
    for file in ('libraries', 'forge-26.2-65.1.3-shim.jar', 'eula.txt'):
        (host / file).symlink_to(support / file)
    jar = args.candidate
    if not jar.is_file():
        raise FileNotFoundError('Provide a signed ABTO server JAR')
    shutil.copyfile(jar, host / 'mods' / jar.name)
    flags = ['-XX:ActiveProcessorCount=10', '-Xms1G', '-Xmx6G', '-Duser.home=' + str(host / 'home'),
             '-XX:+UseCompactObjectHeaders', '-XX:+Use' + args.gc + 'GC',
             '-XX:StartFlightRecording=settings=' + str(P(__file__).with_name('bench.jfc').resolve())
             + ',filename=' + str(host / 'gen.jfr') + ',maxsize=32m,dumponexit=true']
    if not args.adaptive:
        flags += ['-Dabto.server.adaptiveGeneration=false', '-Dabto.server.generationCeiling=4']
    end = ['@libraries/net/minecraftforge/forge/26.2-65.1.3/unix_args.txt', 'nogui']
    props = {'server-ip': '127.0.0.1', 'server-port': 0, 'enable-query': 'false', 'enable-rcon': 'false', 'online-mode': 'true', 'white-list': 'true', 'enforce-whitelist': 'true', 'level-seed': '0', 'level-type': 'abto:relief_v6', 'view-distance': 12, 'simulation-distance': 5, 'max-players': 1, 'pause-when-empty-seconds': 0, 'motd': 'Isolated world generation test'}
    (host / 'server.properties').write_text(''.join((f'{k}={v}\n' for k, v in props.items())))
    pack = host / 'world/datapacks/timing'
    fn = pack / 'data/timer/function'
    fn.mkdir(parents=True)
    (pack / 'pack.mcmeta').write_text(json.dumps({'pack': {'description': 'Timing observer', 'min_format': [107, 0], 'max_format': [107, 1]}}))
    if args.saved_region:
        if args.saved_region.name != 'r.2048.2048.mca' or args.saved_region.stat().st_size <= 8192:
            raise ValueError('Use a populated r.2048.2048.mca from a previous seed-0 trial')
        region = host / 'world/dimensions/minecraft/overworld/region'
        region.mkdir(parents=True)
        shutil.copyfile(args.saved_region, region / args.saved_region.name)
    for step in range(3):
        center = 65536 + step * 128
        lines = ['scoreboard players set #count measured 0']
        for x in range(center - 8, center + 8):
            cond = ' '.join((f'if loaded {x * 16} 80 {z * 16}' for z in range(center - 8, center + 8)))
            lines.append('execute ' + cond + ' run scoreboard players add #count measured 1')
        lines.append(f'execute if score #count measured matches 16 run say READY_ALL_{step}')
        (fn / f'check{step}.mcfunction').write_text('\n'.join(lines) + '\n')
    log(kind, host.name)
    logfile = host / 'console.log'
    environment = os.environ.copy()
    environment.pop('OPENAI_API_KEY', None)
    with logfile.open('w') as f:
        p = sp.Popen(['java', *flags, *end], cwd=host, env=environment, text=True, stdin=sp.PIPE, stdout=f, stderr=sp.STDOUT, start_new_session=True)

    def read():
        return logfile.read_text(errors='replace')
    try:
        limit = time.monotonic() + 95
        while 'For help, type' not in read() and time.monotonic() < limit and (p.poll() is None):
            time.sleep(0.2)
        assert 'For help, type' in read() and 'Failed to load function' not in read(), 'startup'
        commands(p, 'gamerule minecraft:send_command_feedback false\nscoreboard objectives add measured dummy\nfunction timer:check0')
        time.sleep(1.1)
        assert 'Unknown function' not in read() and 'READY_ALL_0' not in read(), 'pack registration'
        rows = []
        for step in range(3):
            center = 65536 + step * 128
            lo = (center - 8) * 16
            hi = (center + 7) * 16
            before, initial = usage(p)
            peak = initial
            start = time.monotonic()
            begin_ms = time.time_ns() // 1_000_000
            commands(p, f'forceload add {lo} {lo} {hi} {hi}')
            attempts = 0
            while time.monotonic() - start < 90 and p.poll() is None:
                commands(p, 'function timer:check' + str(step))
                attempts += 1
                time.sleep(0.085)
                if f'READY_ALL_{step}' in read():
                    break
                if 'Unknown function' in read() or 'Failed to load function' in read():
                    break
                if attempts % 5 == 0:
                    peak = max(peak, usage(p)[1])
            elapsed = time.monotonic() - start
            assert f'READY_ALL_{step}' in read(), 'unconfirmed readiness'
            after, rss = usage(p)
            peak = max(peak, rss)
            row = dict(build=kind, step=step, begin_ms=begin_ms, end_ms=begin_ms+round(elapsed*1000), center=center, seconds=round(elapsed, 3), cpu_s=round(after - before, 2), peak_MiB=peak, checks=attempts)
            rows.append(row)
            log(row)
            (host / 'results.json').write_text(json.dumps(rows, indent=2))
            commands(p, 'forceload remove all')
            time.sleep(1.5)
    finally:
        if p.poll() is None:
            commands(p, 'stop')
            try:
                p.wait(40)
            except sp.TimeoutExpired:
                p.terminate()
                p.wait(20)
    assert p.returncode == 0 and 'All dimensions are saved' in read(), 'shutdown'
    log(kind, 'PASS')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("forge", "work", "candidate"):
        parser.add_argument("--" + name, type=lambda filename: P(filename).resolve(),
                            required=True)
    parser.add_argument("--gc", choices=["Parallel", "G1"], default="Parallel")
    parser.add_argument("--saved-region", type=P, help="Populated-region fallback check only")
    parser.add_argument("--adaptive", action="store_true", help="Leave both server generation settings at default")
    args = parser.parse_args()
    if not __debug__:
        parser.error("Run with Python assertions enabled.")
    if not (args.forge / "eula.txt").is_file():
        parser.error("Provide your existing accepted EULA file in the Forge directory.")
    args.work.mkdir(parents=True, exist_ok=True)
    run('v6x4', args)


if __name__ == "__main__":
    main()
