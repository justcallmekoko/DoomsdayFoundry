"""Uncalibrated event simulation. Units are minutes at 20 TPS unless specified."""
from collections import Counter
from math import ceil,exp,log1p
from random import Random

LIMIT=96*60
# Average minutes per unit when actively targeting a material, including local search.
RATES=dict(iron_ingot=.26,diamond=2.7,redstone=.08,obsidian=.24,quartz=.15,
           planks=.04,cobblestone=.05,stone=.09,blackstone=.08,gold_ingot=.52,
           netherite_scrap=5.8,amethyst_shard=.16)
NETHER={'blaze_rod','ender_pearl','netherite_scrap','quartz','blackstone','nether_star'}
PROFILES={'new':dict(pace=1.52,fatality=.105),'experienced':dict(pace=1.,fatality=.046)}
class Cutoff(Exception):pass

class Run:
    def __init__(self,seed,profile,tps,drops):
        self.drops=drops
        self.r=Random(seed)
        self.fatality=PROFILES[profile]['fatality']
        self.pace=self.r.lognormvariate(0,.20)*PROFILES[profile]['pace']
        self.lag=20/tps
        self.elapsed=self.active=self.online=self.food=self.deaths=self.losses=0
        self.break_at=120
        self.times=Counter()
        self.marks={}
        self.skulls=self.kills=self.scanned=self.trips=0
        self.geode=False

    def spend(self,label,minutes,active=True):
        dt=minutes*self.lag
        spent=min(dt,LIMIT-self.elapsed)
        self.elapsed+=spent
        self.times[label]+=spent
        if label!='break':self.online+=spent
        if active:self.active+=spent
        if self.elapsed>=LIMIT:raise Cutoff

    def work(self,label,base,risk=1):
        # Each task banks completed segments at camp. Lost gear requires a rebuild
        # and the unbanked segment must be repeated. No stored progress is granted.
        r=self.r
        remaining=base*self.pace*r.lognormvariate(-.045,.3)
        while remaining>0:
            if self.online>=self.break_at:
                self.spend('break',10/self.lag,False)
                self.break_at+=120
            if self.food<=0:
                self.spend('food',r.uniform(2,5)*self.pace)
                self.food=r.uniform(24,42)
            segment=min(remaining,5,self.food)
            self.food-=segment
            self.spend(label,segment)
            if r.random()<1-exp(-risk*segment/13):
                self.spend('hostiles',r.uniform(.25,1.2)*self.pace)
                if r.random() < self.fatality:
                    self.deaths+=1
                    self.food=0
                    walk=r.uniform(1,7)*self.pace
                    self.spend('return',walk)
                    if walk>5 or r.random()<.16:
                        self.losses+=1
                        self.spend('regear',r.uniform(14,32)*self.pace)
                        continue
            remaining-=segment

    def trials(self,n,p):
        return sum(1+int(log1p(-self.r.random())/log1p(-p)) for _ in range(n))

    def gather(self,cost):
        # Vanilla tools and fuel are costed separately from Workshop inputs.
        other=cost.keys()-RATES.keys()-NETHER-{'uranium'}
        if other:raise ValueError(other)
        for item in sorted(cost.keys()-NETHER-{'uranium'}):
            if item=='amethyst_shard' and not self.geode:
                self.work('geode',self.r.uniform(8,40))
                self.geode=True
            self.work(item,cost[item]*RATES[item])
        smelt=sum(cost[k] for k in ['iron_ingot','gold_ingot','stone','netherite_scrap'])
        if smelt:self.work('fuel',ceil(smelt/8)*.19)
        if NETHER & cost.keys():
            self.trips+=1
            self.work('nether_travel',self.r.uniform(7,15),1.7)
            if self.trips==1:self.work('fortress_search',self.r.uniform(12,55),2)
            for k in sorted(NETHER & RATES.keys() & cost.keys()):
                self.work(k,cost[k]*RATES[k],1.8)
            for k,minutes in [('blaze_rod',.8),('ender_pearl',1.15)]:
                if cost[k]:self.work(k,self.trials(cost[k],self.drops[k])*minutes,2)
            for _ in range(cost['nether_star']):
                kills=self.trials(3,self.drops['skull'])
                self.kills+=kills
                self.work('skeleton_hunt',kills*.85,2.4)
                self.skulls+=3
                self.work('soul_sand',1.5,1.6)
            self.work('nether_travel',7,1.3)
        if smelt:self.spend('furnaces',ceil(smelt/4)*10/60,False)
        for _ in range(cost['nether_star']):
            self.work('wither',12,6)

    def ore(self,n):
        # Only scan new chunks. Candidate draws are hidden until the simulated
        # player visits; actual deepslate placement is approximated.
        while n>0:
            self.scanned+=1
            self.work('survey',.23)
            if self.r.randrange(5):continue
            blocks=sum(self.r.random()<.8 for _ in range(2))
            if blocks:
                self.work('ore_trip',self.r.uniform(1.5,4.5))
                n-=blocks

    def execute(self,first,rest,steps,salvage,batch_ticks):
        self.work('starter',15) # wood, table, stone tools, shelter, four furnaces
        self.gather(Counter(iron_ingot=38,diamond=3,redstone=1,planks=24))
        self.work('equip',7) # iron armour, shield, bucket, flint and steel, picks
        self.work('portal',10*RATES['obsidian']+4)
        self.marks['equipped']=self.elapsed
        self.gather(first)
        if salvage:
            self.work('assembly',.38,.15)
            self.work('receiver',1,.2)
            self.work('silo_travel',self.r.uniform(4,14))
            self.work('silo_dig',self.r.uniform(3,8))
            self.marks['salvage']=self.elapsed
        if 'centrifuge' in steps:
            self.work('assembly',.76,.15)
            self.work('stations',3,.25)
        self.ore(first['uranium'])
        for item in steps:
            if item in ('receiver','centrifuge','counter'):continue
            if item=='crystal':
                self.work('handling',.28,.2)
                self.spend('centrifuge',batch_ticks/1200,False)
            else:self.work('assembly',.38,.15)
            if item=='warhead' and 'warhead' not in self.marks:
                self.marks['warhead']=self.elapsed
                self.gather(rest)
                self.ore(rest['uranium'])
            if item=='pad':
                self.work('prepare_pad',4,.5)
                self.marks['pad']=self.elapsed
        if salvage:
            self.work('return_to_pad',4,.6)
            self.marks['pad']=self.elapsed
        self.work('launch_checks',1.5,.25)
        self.marks['launch']=self.elapsed

def simulate(seed,profile,route,salvage,kg,plan,data,tps=20):
    run=Run(seed,profile,tps,data['drops'])
    try:run.execute(*plan,salvage,data['batch_ticks'])
    except Cutoff:pass
    assert abs(sum(run.times.values())-run.elapsed)<1e-6
    return dict(seed=seed,profile=profile,route=route,path='salvage' if salvage else 'scratch',
                kg_each=kg,targets=3 if route=='mirv' else 1,tps=tps,
                status='success' if 'launch' in run.marks else 'timeout',
                elapsed=run.elapsed,active=run.active,online=run.online,
                deaths=run.deaths,gear_losses=run.losses,trips=run.trips,
                **{key:run.marks.get(key) for key in ['equipped','salvage','warhead','pad','launch']},
                **{'time_'+key:value for key,value in run.times.items()})
