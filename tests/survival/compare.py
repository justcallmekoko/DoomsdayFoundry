"""Aggregate reviewed, opt-in solo reports locally. Never emit identifiers."""
from collections import Counter,defaultdict
from pathlib import Path
from statistics import median
import csv,json,sys
from recipes import here

def compare(rows):
    with (here/'results/summary.csv').open() as f:
        ref={(r['route'],r['path'],r['profile']):r for r in csv.DictReader(f)}
    groups=defaultdict(list)
    excluded=Counter()
    for row in rows:
        key=row.get('route'),'salvage' if row.get('salvages') else 'scratch',row.get('profile')
        if row.get('status')!='success':
            excluded['timeout' if row.get('status')=='timeout' else 'invalid_or_interrupted']+=1
            continue
        expected=[3]*(3 if row.get('route')=='mirv' else 1)
        if (key not in ref or row.get('difficulty')!='NORMAL' or row.get('payload')!=expected
            or row.get('targets')!=len(expected) or row.get('salvages') not in (0,1)
            or row.get('first_kg')!=3 or not 0<row['online_ms']<=row['elapsed_s']*1000+1000):
            excluded['unmatched']+=1
            continue
        groups[key].append(row)
    result=[]
    for key,group in sorted(groups.items()):
        measured=median(r['online_ms'] for r in group)/3600000
        predicted=float(ref[key]['online_median'])/60
        result.append(dict(route=key[0],path=key[1],profile=key[2],n=len(group),
                           human_online_h=round(measured,2),model_online_h=round(predicted,2),
                           median_tps=round(median(r['avg_tps'] for r in group),2),
                           delta_h=round(measured-predicted,2)))
    return dict(completed_pairs=result,excluded=excluded)

if __name__=='__main__':
    if len(sys.argv)!=2:raise SystemExit('Provide a folder containing reviewed solo JSON reports.')
    print(json.dumps(compare(json.loads(p.read_text()) for p in Path(sys.argv[1]).glob('*.json')),indent=2))
