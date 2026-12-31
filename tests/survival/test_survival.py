import csv,io,json,unittest,zipfile
from itertools import product
from benchmark import summary
from compare import compare
from recipes import here,plan
from model import LIMIT,simulate

data=json.loads((here/'results/inputs.json').read_text())

class Benchmark(unittest.TestCase):
    def test_snapshot(self):
        import hashlib
        settings=json.loads((here/'results/settings.json').read_text())
        for name,digest in settings['hashes'].items():
            self.assertEqual(hashlib.sha256((here/name).read_bytes().replace(b'\r\n',b'\n')).hexdigest(),digest)

    def test_costs(self):
        for route,salvage,kg in product(['missile','icbm','mirv'],[False,True],[1,3,10]):
            heads=3 if route=='mirv' else 1
            a,b,steps=plan(data,route,salvage,kg)
            self.assertEqual((a+b)['uranium'],4*(heads*kg-int(salvage)))
            self.assertEqual((a+b)['nether_star'],heads)
            self.assertEqual(steps.count('pad'),int(not salvage))
            self.assertEqual('centrifuge' in steps,not(salvage and kg==1 and heads==1))
            self.assertEqual(steps[-1],route)
            self.assertEqual(steps.count('engine'),(1 if route=='missile' else 3)-int(salvage))
            self.assertEqual((a+b)['netherite_scrap'],dict(missile=0,icbm=4,mirv=8)[route])
        a,b,_=plan(data,'missile',False,3)
        self.assertEqual((a+b)['iron_ingot'],261)

    def test_deterministic(self):
        def sample(tps):
            return simulate(7,'experienced','mirv',False,3,plan(data,'mirv',False,3),data,tps)
        row=sample(20)
        self.assertEqual(row,sample(20))
        self.assertEqual(row['time_centrifuge'],9)
        self.assertEqual(row['targets'],3)
        self.assertGreater(sample(16)['elapsed'],row['elapsed'])
        self.assertLess(row['warhead'],row['pad'])
        self.assertLess(row['active'],row['online'])
        self.assertLess(row['online'],row['elapsed'])

    def test_censoring(self):
        row=simulate(11,'new','mirv',False,3,plan(data,'mirv',False,3),data,.05)
        self.assertEqual(row['elapsed'],LIMIT)
        self.assertEqual(row['status'],'timeout')
        s=summary([row])
        self.assertEqual(s['success'],0)
        self.assertIsNone(s['launch_all_p50'])
        self.assertNotIn('elapsed_mean',s)

    def test_reports(self):
        with zipfile.ZipFile(here/'results/runs.zip') as z:
            rows=list(csv.DictReader(io.StringIO(z.read('runs.csv').decode())))
        self.assertEqual(len(rows),12000)
        self.assertEqual(len({(r['seed'],r['profile'],r['path'],r['route']) for r in rows}),12000)
        for r in rows:
            self.assertEqual(r['status']=='success',bool(r['launch']))
            self.assertLessEqual(float(r['active']),float(r['elapsed']))
            if r['launch']:
                self.assertEqual(float(r.get('time_centrifuge')),3*int(r['targets'])-int(r['path']=='salvage'))
                self.assertEqual(r['launch'],r['elapsed'])

    def test_anonymous_comparison(self):
        record=dict(route='missile',profile='experienced',salvages=0,status='success',targets=1,
                    difficulty='NORMAL',first_kg=3,payload=[3],online_ms=3600000,elapsed_s=3900,
                    avg_tps=19.8,name='must not appear')
        result=compare([record,dict(record,status='running'),dict(record,payload=[1])])
        self.assertEqual(result['completed_pairs'][0]['human_online_h'],1)
        self.assertEqual(sum(result['excluded'].values()),2)
        self.assertNotIn('must not appear',str(result))

if __name__=='__main__':unittest.main()
