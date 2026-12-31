#!/usr/bin/env python3
"""Compare independently captured regions before simulation and at server authorization."""
import argparse
import collections
import gzip
import json
from pathlib import Path
from snapshot_fields import fields_bytes

def compare(before,after,square,center):
    check_registry=json.loads((before/'server-states.json').read_text())
    if check_registry!=json.loads((after/'server-states.json').read_text()):
        raise ValueError('state identifiers do not agree')
    phases={}
    for kind in ('pristine','authority'):
        counters=collections.Counter()
        changes=collections.Counter()
        examples=[]
        for i in range(square):
            for j in range(square):
                x=center[0]-square//2+i
                z=center[1]-square//2+j
                name=f'server-{kind}-{x}-{z}.snapshot.gz'
                previous=(before/name).read_bytes()
                current=(after/name).read_bytes()
                counters['compared']+=1
                if previous==current or gzip.decompress(previous)==gzip.decompress(current):
                    continue
                counters['different']+=1
                left,right=fields_bytes(previous),fields_bytes(current)
                if left[0]!=right[0] or left[0][:2]!=(x,z):
                    raise ValueError('snapshot coordinate or height changed')
                if len(examples)<5:
                    examples.append([x,z])
                for k,label in ((1,'heightmaps'),(2,'block_entities'),(4,'lighting')):
                    if left[k]!=right[k]:
                        counters[label]+=1
                for (p,u),(q,v) in zip(left[3],right[3]):
                    if u!=v:
                        counters['biome_cells']+=sum(a!=b for a,b in zip(u,v))
                    if p!=q:
                        for a,b in zip(p,q):
                            if a!=b:
                                changes[(check_registry[a],check_registry[b])]+=1
                                counters['blocks']+=1
        phases[kind]=dict(different=counters['different'],counts=dict(counters),examples=examples,
                          common_block_changes=changes.most_common(8))
    return dict(state_registry_equal=True,center=center,square=square,phases=phases)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('before',type=Path)
    parser.add_argument('after',type=Path)
    parser.add_argument('--square',type=int,choices=range(1,33),default=32)
    parser.add_argument('--center',type=int,nargs=2,default=[65536,65536])
    args=parser.parse_args()
    report=compare(**vars(args))
    print(json.dumps(report,indent=2))
    raise SystemExit(int(report['phases']['pristine']['different']!=0))
