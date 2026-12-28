"""Reproduce the complete climate candidate and falsification checks. No third-party packages."""
import argparse, collections, itertools, json, math, random
from pathlib import Path
from climate import *
from registry import capture
from terrarium import actual_sequence
from summit import summit_checks

def q(xs,p):
    a=sorted(xs);return a[max(0,math.ceil(len(a)*p)-1)]
def comparison(samples):
    # Use measured vanilla biome temperature/downfall, not the multi-noise parameter named temperature.
    # Same 4 player-facing landscapes and same 57 IDs in both candidates.
    a=collections.defaultdict(list)
    for b,r in IDX.items():
        actual=R["biomes"][b]
        temp=sum(actual["temperature"]>=v for v in (.15,.55,.95));hum=sum(actual["downfall"]>=v for v in (.34,.67))
        a[(P["pools"][r["pool"]][0],temp,hum)].append(b)
    exact=collections.defaultdict(list)
    for b,r in IDX.items():exact[(P["pools"][r["pool"]][0],R["biomes"][b]['temperature'],R["biomes"][b]['downfall'])].append(b)
    hist=collections.Counter(len(v) for v in a.values())
    # Isolate sampling from UI: evaluate IID and deck on identical pools for all 16 selectors.
    iid=[];deck=[];worst_group=max(POOL,key=lambda p:len(POOL[p]));wseq=[];wbase=[]
    rng=random.Random(0xF057)
    for p,members in POOL.items():
        for seed in range(samples):
            seen=set();steps=0
            while len(seen)<len(members):seen.add(rng.choice(members));steps+=1
            iid.append(steps)
            h=Core(seed); ds=0; seen.clear()
            while len(seen)<len(members):seen.add(h.complete(p));ds+=1
            deck.append(ds)
            if p==worst_group:wseq.append(ds);wbase.append(steps)
    return {"candidate_A_cartesian":{"nominal_slots":48,"nonempty_slots":len(a),"empty_slots":48-len(a),"bin_size_histogram":dict(sorted(hist.items())),
              "max_bin":max(map(len,a.values())),"exact_signal_collisions":sorted([sorted(v) for v in exact.values() if len(v)>1],key=lambda x:(-len(x),x)),
              "bins":{"|".join(map(str,k)):sorted(v) for k,v in sorted(a.items())}},
            "candidate_B_conditional":{"nominal_slots":len(POOL),"empty_slots":0,"distinct_selectors":len(POOL),"max_bin":max(map(len,POOL.values())),"pool_sizes":{p:len(v) for p,v in POOL.items()}},
            "sampling":{"trials_per_pool":samples,"independent_pools":len(POOL),"full_cover_iid_p50_p95_max":[q(iid,.5),q(iid,.95),max(iid)],"full_cover_deck_p50_p95_max":[q(deck,.5),q(deck,.95),max(deck)],"largest_pool":worst_group,"largest_iid_p50_p95_max":[q(wbase,.5),q(wbase,.95),max(wbase)],"largest_deck_p50_p95_max":[q(wseq,.5),q(wseq,.95),max(wseq)],
             "largest_from_new_pool_bound":len(POOL[worst_group]),"largest_any_phase_bound":2*len(POOL[worst_group])-1}}
def trace_settlements():
    c=Core("decision");d=Core("decision"); anchors={"wood":"forest","water":"river","open":"meadow","rock":"sulfur_caves"}
    for b in anchors.values():
        for _ in range(240):
            c.settle(b,40);d.settle(b,80)
    before=c.snapshot()
    for p in POOL:
        for _ in range(20): c.select(p); c.complete(p,valid=False)
    for b in IDX:c.settle(b,10000,healthy=False)
    need(before==c.snapshot(),"preview/invalid patch/unhealthy leaked ledger units")
    need(list(c.receipts.values())==[4]*4 and all(d.receipts[k]==2*v for k,v in c.receipts.items()),"area-time imbalance")
    # A player switches before the threshold every time. No first-completion payout or lost remainders.
    rotating=Core("rotation")
    for _ in range(13):
        for b in anchors.values(): rotating.settle(b,195)
    need(rotating.receipts==dict.fromkeys(SLATE,1) and rotating.credit==dict.fromkeys(SLATE,135),"switching can multiply income")
    atomic=Core("settle");cells=[(k, "meadow") for k in range(40)]
    for p in range(60):atomic.settle_period(p,cells)
    atomic=Core.restore(atomic.snapshot());snap=atomic.snapshot()
    atomic.settle_period(59,cells);need(atomic.snapshot()==snap,"duplicate period after restart")
    for period,batch in ((61,cells),(60,cells+[cells[0]])):
        try:atomic.settle_period(period,batch)
        except ValueError:pass
        else:raise ValueError("invalid settlement")
        need(atomic.snapshot()==snap,"invalid transaction partially applied")
    need(atomic.receipts['open']==1,"actual period ledger")
    return {"duplicate_period_after_reload":"no-op","overlap_and_missing_period":"rejected atomically","equal_four_40_cells_240_periods":c.receipts,"equal_four_80_cells_240_periods":d.receipts,"split_13x195_remainders":rotating.credit}
def test_cases(es):
    # Each bad input must fail for the intended reason (independent of 'tests all green').
    failures={}
    a=B["start"]["desert"]; g=goals()
    def probe(name,start,rules,expect):
        known,_=closure(start,rules)
        need(expect not in known,name+" negative failed")
        return len(g-known.keys())
    failures["desert_without_accessible_wood"]=probe("no wood",[x for x in a if x!="reachable_timbered_mineshaft"],es,"core")
    failures["warm_summit_requires_imported_snow"]=probe("snow loop",a,[e for e in es if "snow_cap" not in e.gives]+[edge(["altar","summit","item:snowball"],["snow_cap"],"需先有雪")],"core")
    failures["no_fishing_even_if_ores_present"]=probe("no fishing",a,[e for e in es if e.source!="fish"],"core")
    failures["overharvest_stops_growth_not_fishing"]=probe("overharvest",a,[e for e in es if "healthy" not in e.gives],"grown:"+SLATE['wood'])
    known,_=closure(a,[e for e in es if "healthy" not in e.gives]);need("catch:"+SLATE['wood'] in known,"mixed fish vs grown receipts")
    failures["water_pool_without_rebuildable_water_site"]=probe("no wet bed",a,[e for e in es if "site:wet" not in e.gives],"free:warm_ocean")
    # Deliberately only let the PROPAGULE come from the plant itself and require it for the first mangrove appearance.
    trap=[e for e in es if "free:mangrove_swamp" not in e.gives and "locked:mangrove_swamp" not in e.gives]
    trap.append(edge(["pool:wetland","item:mangrove_propagule"],["locked:mangrove_swamp"],"self-lock"))
    failures["true_self_dependent_mangrove"]=probe("self lock",a,trap,"locked:mangrove_swamp")
    # Table is independently checked against official registry, even when row count is unchanged.
    for name,field,val in [('fake_biome','biome','hot_snow_desert'),('fake_item','key','fake_shrub'),('foreign_feature','anchor','ore_ancient_debris')]:
        corrupted=[dict(x) for x in ROW];corrupted[0][field]=val
        try:check_registry(corrupted)
        except ValueError as ex:failures[name]=str(ex)[:130]
        else:raise ValueError(name+" validation failed")
    dup=[dict(x) for x in ROW];dup[1]['key']=dup[0]['key']
    try:check_registry(dup)
    except ValueError as ex:failures["ambiguous_catalyst"]=str(ex)
    else:raise ValueError("ambiguous within pool")
    return failures
def test_state():
    n=0
    for p,v in POOL.items():
        for s in range(32):
            c=Core(s);d=Core(s); trace=[d.complete(p) for _ in range(3*len(v))]
            for i,want in enumerate(trace):
                before=c.snapshot();need(c.select(p)==want and c.select(p)==want and c.snapshot()==before,"open GUI redraw")
                need(c.complete(p,valid=False) is None and c.snapshot()==before,"taking a failed draw advanced")
                for b in v:need(c.complete(p,IDX[b]['key'])==b and c.snapshot()==before,"lock consumed free draw")
                need(c.complete(p)==want,"wrong sequential draw")
                c=Core.restore(c.snapshot())
                n+=1
            for offset in range(len(v)+1):
                need(set(trace[offset:offset+2*len(v)-1])==set(v),"sliding bag bound failed")
    try:Core(0).select('bloom','netherrack')
    except ValueError:pass
    else:raise ValueError("conflicting item accepted")
    a,b=Core(5),Core(5);p,q='meadow','chasm'
    for _ in range(13):
        a.complete(q); need(a.complete(p)==b.complete(p),"dial A reset on visiting dial B")
    return n
def analyze(args):
    outputs=check_registry();g=goals();es=edges()
    need(set(SLATE.values())=={e['item'] for e in RAW['entries'] if e['table']=='fish'},"baseline changed")
    rel=B['fish_contract']['file']
    # A portable export may be anywhere (even /tmp/clm), and must not crawl unrelated folders.
    expected_depth=("climate-matrix","explorations","frost-v05","docs")
    in_checkout=tuple(reversed(HERE.parts[-4:]))==expected_depth
    repo=args.base if args.base is not None else (HERE.parents[3] if in_checkout else None)
    f=repo/rel if repo is not None else None
    if args.base:need(f.is_file(),"explicit --base missing fishing table")
    if f is not None and f.is_file():
        need(json.loads(f.read_text(encoding="utf-8"))==RAW,"active base fishing material table differs")
    if args.official:
        need(args.reports,"--reports required with --official");need(capture(args.official,args.reports)==R,"official data does not match shipped receipt")
    result={"schema":1,"base":"ac95bc8484df07c4b003132c67dc7824cf63b1d8","status":"research candidate, not a mod","registry":{"version":R['version'],"world_biomes":len(IDX),"noise_rows":sum(v["parameters"] for v in R['biomes'].values()),"item_count":len(R["vanilla_items"]),"excluded":R['excluded']},"counts":{"goals":len(g),"mandatory_named_specialties":len(required()),"declared_harvest_items":len(outputs),"lock_recipes":len(ROW),"distinct_key_items":len({r['key'] for r in ROW}),"pools":len(POOL),"rules":len(es)},"starts":{}}
    witnesses={}
    for key,start in B["start"].items():
        known,parents=closure(start,es);missing=sorted(g-known.keys());need(not missing,key+": "+str(missing))
        open_only,pp=closure(start,[e for e in es if not e.source.startswith("lock:")])
        ungated_goals={x for x in g if not x.startswith("locked:")};need(ungated_goals<=open_only.keys(),"relied on exact lock")
        never={}; rows={}
        for b,r in IDX.items():
            avail,pa=closure(start,nonself(b,[e for e in es if "tool:silk" not in e.gives]));goal=item(r['key'])
            need(goal in avail,f"{key}/{b}: can only obtain catalyst through own biome")
            never[b]=avail[goal];rows[b]={"key":r["key"],"steps":witness(pa,goal)}
        witnesses[key]=rows
        result['starts'][key]={"unreachable":missing,"first_core_round":known["core"],"max_required_round":max(known[x] for x in g),"free_only_unreachable":sorted(ungated_goals-open_only.keys()),"target_excluded_without_any_locks":len(never),"max_nonself_key_round":max(never.values())}
    combos=list(itertools.product(range(4),repeat=3))
    need(all(can_pair(c,1) for c in combos),"three slates plus amethyst can deadlock")
    need(all(not can_pair((i,i),9) for i in range(4)),"spent same slate twice")
    need(sum(not can_pair(c,0) for c in combos)==4,"wrong no-reagent boundary")
    result['bootstrap_counted']={"three_picks_with_one_block":len(combos),"failures":0,"without_reagent_failures":4,"two_same_even_with_reagent_not_sufficient":4,"finite_bound_on_raw_casts":False}
    result['summit']=summit_checks()
    result['constructive_replay']=actual_sequence()
    result['diagnostics']=test_cases(es);result['replayed_patch_commits']=test_state();result['area_time']=trace_settlements()
    result['slate_memberships']=dict(Counter(r['slate'] for r in ROW));result["designs"]=comparison(args.samples)
    if args.witnesses:args.witnesses.write_text(json.dumps(witnesses,ensure_ascii=False,indent=1)+"\n",encoding="utf-8")
    return result
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--base',type=Path);p.add_argument('--official',type=Path);p.add_argument('--reports',type=Path);p.add_argument('--samples',type=int,default=1024);p.add_argument('--json',type=Path);p.add_argument('--witnesses',type=Path)
    a=p.parse_args();need(1<=a.samples<=20000,'--samples must be 1..20000');r=analyze(a)
    for k,v in r['starts'].items():print(f"{k}: {r['counts']['goals']} goals, unreachable={len(v['unreachable'])}; without any locks={len(v['free_only_unreachable'])} missing; nonself keys={v['target_excluded_without_any_locks']}/57")
    print("57/57 vanilla IDs · 4/4 grown (not merely fished) slates · 64/64 three-slate inventories · "+str(len(r['diagnostics']))+" falsification cases · "+str(r['replayed_patch_commits'])+" reload-checked habitat commits")
    print("zero unreachable under documented start, active-growth and eligible-site assumptions")
    if a.json:a.json.write_text(json.dumps(r,ensure_ascii=False,sort_keys=True,indent=2)+"\n",encoding="utf-8")
if __name__=="__main__":main()
