#!/usr/bin/env python3
"""Independently compare every captured initial/final field, without production SHA-256 code."""
import argparse,gzip,io,json,pathlib,re,struct
p=argparse.ArgumentParser();p.add_argument('directory',type=pathlib.Path);p.add_argument('--square',type=int,default=0);p.add_argument('--center',nargs=2,type=int,default=[65536,65536]);args=p.parse_args()
if not 0<=args.square<=32:p.error('square must be 0..32')
root=args.directory
from snapshot_fields import fields
assert json.loads((root/'server-states.json').read_text())==json.loads((root/'client-states.json').read_text()),'state registry differs'
report={}
for kind in ['pristine','authority']:
    count=0;different=[];missing=[];blocks=0;biomes=0;excluded=0
    for client in sorted(root.glob('client-'+kind+'-*.snapshot.gz')):
        match=re.fullmatch(r'client-'+kind+r'-(-?\d+)-(-?\d+)\.snapshot\.gz',client.name);assert match,client.name
        x,z=map(int,match.groups())
        if args.square and not (args.center[0]-args.square//2<=x<args.center[0]+(args.square+1)//2 and args.center[1]-args.square//2<=z<args.center[1]+(args.square+1)//2):excluded+=1;continue
        server=root/client.name.replace('client-','server-',1)
        if not server.exists():missing.append(client.name);continue
        a,b=fields(server),fields(client);count+=1;blocks+=len(a[3])*4096;biomes+=len(a[3])*64
        assert a[0][:2]==(x,z) and b[0][:2]==(x,z),'snapshot coordinates disagree with filename'
        if a!=b:different.append(client.name)
    report[kind]=dict(compared=count,block_states_compared=blocks,biomes_compared=biomes,different=different,server_snapshot_missing=missing,excluded_outside_target=excluded)
print(json.dumps(report,indent=2))
raise SystemExit(1 if any(v['different'] or v['server_snapshot_missing'] or v['compared']<(args.square*args.square if args.square else 1) for v in report.values()) else 0)
