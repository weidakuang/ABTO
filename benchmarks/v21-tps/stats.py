"""TPS from completed server ticks. No raw game logs or absolute timestamps needed."""
import math,csv,statistics,bisect
from pathlib import Path

ROOT=Path(__file__).resolve().parent

def compute(case, phase, times, mspt, left, right):
    assert times[0] <= left < right <= times[-1], (case,phase,times[0],left,right,times[-1])
    def split(t): return bisect.bisect_right(times,t)
    i,j=split(left),split(right)
    t=times[i:j]
    averages=mspt[i:j]
    deltas=sorted((b-a)/1000 for a,b in zip(t,t[1:]))
    assert len(deltas) > 1 and deltas[0]>0
    def slowest(s):
        width=s*1000000
        if right-left < width:return None
        return min((split(at+width)-split(at))/s for at in [left,*t] if at<=right-width)
    start,stop=max(zip(t,t[1:]), key=lambda pair:pair[1]-pair[0])
    with (ROOT/(case+'.gc.csv')).open() as stream:
        pauses=[(int(e['begin_us']),int(e['duration_us']))for e in csv.DictReader(stream)]
    overlap=sum(max(0,min(stop,p+d)-max(start,p))for p,d in pauses)
    return dict(trial=case,phase=phase,seconds=(right-left)/1e6,completed_ticks=len(t),
              ticks_per_second=round(len(t)*1e6/(right-left),4),
              lowest_1s=slowest(1),lowest_5s=slowest(5),lowest_10s=slowest(10),
              lowest_60s=slowest(60),interval_p95_ms=round(deltas[math.ceil(len(deltas)*.95)-1],3),
              longest_ms=round(deltas[-1],3),over_100ms=sum(x>100 for x in deltas),
              longest_gap_gc_overlap_ms=round(overlap/1000,3),rolling_mspt_median=round(statistics.median(averages),3),rolling_mspt_max=round(max(averages),3))

def results():
    with (ROOT/'intervals.csv').open() as f:
        for row in csv.DictReader(f):
            trial=row['trial']
            a=int(row['takeoff_us'])
            b=int(row['finish_us'])
            with (ROOT/(trial+'.csv')).open() as stream:
                times,mspt=zip(*[(int(r['relative_us']),float(r['server_rolling_mspt']))for r in csv.DictReader(stream)])
            for phase,begin,end in [('route',0,b),('join',0,a),('flight',a,b)]:
                yield compute(trial,phase,times,mspt,begin,end)
if __name__=='__main__':
    import sys
    rows=list(results())
    out=csv.DictWriter(sys.stdout,fieldnames=rows[0].keys(),lineterminator='\n')
    out.writeheader()
    out.writerows(rows)
