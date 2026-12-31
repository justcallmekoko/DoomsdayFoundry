"""Run paired scenario seeds. Only generated scenario data goes in the report."""
import argparse,csv,hashlib,json,random,statistics,sys,zipfile
from itertools import product
from math import floor
from recipes import export,here,plan
from model import simulate,LIMIT,PROFILES,RATES

def stats(values):
    s=sorted(x for x in values if x is not None)
    if not s:return dict(n=0)
    def p(f):
        n=(len(s)-1)*f
        i=floor(n)
        return s[i]+(s[min(len(s)-1,i+1)]-s[i])*(n-i)
    return dict(n=len(s),mean=statistics.mean(s),median=p(.5),p10=p(.1),p90=p(.9))

def summary(rows):
    wins=[row for row in rows if row['status']=='success']
    d=dict(attempts=len(rows),success=len(wins),timeouts=len(rows)-len(wins),
           completed_24h=sum(r["elapsed"]<=1440 for r in wins),pct=100*len(wins)/len(rows),deaths=sum(r['deaths'] for r in rows),
           losses=sum(r['gear_losses'] for r in rows),
           capped_mean=statistics.mean(r['elapsed'] for r in rows))
    for key in ['equipped','salvage','warhead','pad','launch','active','online','elapsed']:
        pool=wins if key in ('elapsed','online','active') else rows
        for metric,v in stats(r[key] for r in pool).items():d[key+'_'+metric]=v
    # Fixed administrative censoring: order statistics before the cutoff
    # are observed. Do not fill an unobserved percentile with the cutoff.
    for key in ['equipped','warhead','pad','launch']:
        values=sorted(row[key] for row in rows if row[key] is not None)
        for p in (10,50,90):
            rank=(len(rows)*p+99)//100
            d[key+'_all_p'+str(p)]=values[rank-1] if rank<=len(values) else None
    for key in sorted(set().union(*(r.keys() for r in wins))):
        if key.startswith('time_'):d[key]=statistics.mean(r.get(key,0) for r in wins)
    return d

def write(path,rows,fields):
    names=list(fields)+sorted(set().union(*(r.keys() for r in rows))-set(fields))
    with path.open('w',newline='') as f:
        w=csv.DictWriter(f,fieldnames=names,lineterminator='\n')
        w.writeheader()
        for row in rows:w.writerow({k:round(v,4) if isinstance(v,float) else v for k,v in row.items()})

def run(out,n,master,kg,tps,data):
    out.mkdir(parents=True,exist_ok=True)
    generator=random.Random(master)
    seeds=generator.sample(range(1,2**31),n)
    settings=dict(assumed_profiles=PROFILES,assumed_minutes_per_unit=RATES,
        minecraft=data['minecraft'],mod=data['mod'],python=sys.version.split()[0],
        assumed_difficulty='normal',mode='uncalibrated solo survival model',master=master,count_per_group=n,
        clock_tps=tps,cutoff_minutes=LIMIT,kg_per_head=kg,initial_inventory=[],
        assumed_keep_inventory=False,hostile_encounters=True,hunger=True,seed_access=False,
        sessions='10 minutes off per 120 online, no overnight gaps',looting_level=0,
        hashes={name:hashlib.sha256((here/name).read_bytes().replace(b'\r\n',b'\n')).hexdigest()
                for name in ['benchmark.py','model.py','recipes.py']})
    reports=[]
    material={}
    rows=[]
    for route,salvage in product(['missile','icbm','mirv'],[False,True]):
        order=plan(data,route,salvage,kg)
        path='salvage' if salvage else 'scratch'
        material[route+'_'+path]=dict(first=order[0],remaining=order[1],craft=order[2])
        for profile in ['experienced','new']:
            group=[simulate(seed,profile,route,salvage,kg,order,data,tps) for seed in seeds]
            rows.extend(group)
            report=dict(route=route,path=path,profile=profile,**summary(group))
            reports.append(report)
            print(route,path,profile,report['success'],*(round(report.get(k,0)/60,2) for k in
                  ['warhead_median','elapsed_mean','elapsed_median','elapsed_p10','elapsed_p90','active_mean']),
                  round(report['deaths']/n,2),round(report.get('time_skeleton_hunt',0)/60,2),flush=True)
    for name,val in [('settings',settings),('bills',material),('inputs',data)]:
        (out/(name+'.json')).write_text(json.dumps(val,indent=2,sort_keys=True)+'\n')
    write(out/'summary.csv',reports,['route','path','profile','attempts','success','timeouts','pct','deaths','losses'])
    tmp=out/'generated-runs.tmp'
    write(tmp,rows,['seed','route','path','profile','status','kg_each','targets','elapsed','active'])
    with zipfile.ZipFile(out/'runs.zip','w') as archive:
        info=zipfile.ZipInfo('runs.csv')
        archive.writestr(info,tmp.read_bytes(),compress_type=zipfile.ZIP_DEFLATED)
    tmp.unlink()

if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('--n',type=int,default=1000)
    p.add_argument('--master',type=int,default=811240)
    p.add_argument('--kg',type=int,default=3)
    p.add_argument('--tps',type=float,default=20)
    p.add_argument('--out',type=type(here),default=here.parents[1]/'build/survival')
    p.add_argument('--snapshot',action='store_true',help='replay the published inputs without Minecraft')
    args=p.parse_args()
    if not (args.n>0 and args.kg>0 and 0<args.tps<=20):p.error('invalid count, mass or tick rate')
    data=json.loads((here/'results/inputs.json').read_text()) if args.snapshot else export()
    run(args.out,args.n,args.master,args.kg,args.tps,data)
