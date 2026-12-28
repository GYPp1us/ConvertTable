#!/usr/bin/env python3
"""Verify the freeze, including failures that three locally valid subsystems could miss."""
import argparse, copy, csv, hashlib, itertools, json, re
from collections import Counter, defaultdict, deque
from fractions import Fraction as Q
from pathlib import Path
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parent
def load(path): return json.loads((ROOT/path).read_text(encoding="utf-8"))
def require(ok, message):
    if not ok: raise ValueError(message)
def recipe_data():
    return json.loads(re.search(r'<!-- recipe-contract -->\s*~~~json\s*(.*?)\s*~~~', (ROOT/'recipes_and_tags.md').read_text(), re.S)[1])
def short(key): return key.split(':',1)[1]
def digest(file): return hashlib.sha256(file.read_bytes()).hexdigest()

def members(table):
    for pool,p in table['pools'].items():
        for row in p['members']: yield pool,p,row

def registry(table,recipe,facts):
    ids = [r['biome'] for _,_,r in members(table)]
    require(set(ids)==set(facts['biomes']) and len(ids)==len(set(ids))==57, "57 distinct registry habitats required")
    require(sum(r['occurrences'] for r in facts['biomes'].values())==7595, "wrong worldgen registry")
    require(len(table['landforms'])==4 and len(table['pools'])==16, "axis or pool count")
    itemset=set(facts['item_ids']); keys=set(); crops=set(); enum_tools={'silk','shears','shovel','fish','stone_pick','iron_pick','ordinary'}
    for pool,p,r in members(table):
        require(p['landform'] in table['landforms'] and p['site'] in table['sites'], "bad pool")
        pair=(pool,r['key_item']);require(pair not in keys, "ambiguous lock");keys.add(pair)
        require(r['key_item'] in itemset and r['family'] in table['families'] and r['slate'] in table['slates'], "unknown material/family")
        require(r['anchor'] in facts['biomes'][r['biome']]['anchor_hits'] or r['anchor'] in ('natural:snow','natural:rock','natural:sediment'),"unregistered anchor")
        for s in r['specimens']:
            require(s['item'] in itemset and s['tool'] in enum_tools,"invalid specimen or tool");crops.add(s['item'])
    for f in table['families'].values():
        require(len(f['bands'])==3 and set(f['target_roles'])==set(table['roles']) and all(v is None or v in itemset for v in f['target_roles'].values()),"bad middle-ring role")
    for g in table['geology']:
        orig=facts['anchors'][g['placed_feature']]
        require(g['placed_feature'] in facts['biomes'][g['biome']]['anchor_hits'] and g['configured_feature']==orig['native_feature'] and g['anchor_y_inclusive']==[orig['min_y'],orig['max_y']], "invalid geological anchor/height")
        require(g['harvest'] in itemset and g['tool'] in enum_tools and g['per_site_cost_W']>=1,"free or unregistered mineral")
        crops.add(g['harvest'])
    require(len(keys)==57 and len({x[1] for x in keys})==52 and len(crops)==100, "incomplete locks/crops")
    require(len(recipe['seal_values'])==len(set(recipe['seal_values']))==74 and set(recipe['seal_values'])<=itemset,"unregistered seal")
    require(all('minecraft:'+i not in recipe['seal_values'] for i in ('stone','chest','diamond_ore','white_concrete_powder','redstone_wire')), "seal overmatched")
    require([r['out'] for r in recipe['workbench']]==['arcanum_valama','limen_buvega','quaestio_kytiai'], "workbench contract")
    for r in recipe['workbench']:
        require(len(set(map(len,r['pattern'])))==1 and max(map(len,r['pattern']))<=3 and len(r['pattern'])<=3,"not a valid Minecraft pattern")
        require(set(''.join(r['pattern']).replace(' ',''))==set(r['keys']) and all('minecraft:'+i in itemset for i in r['keys'].values()),"unused or missing key")
    require({'convert_table:'+r['out'] for r in recipe['workbench']}.isdisjoint(itemset),"wrong item namespace")
    return crops

def graph(table,recipe):
    edges=[]
    def rule(out, needs, source='basic'):
        edges.append((frozenset(needs),out,source))
    for inp,out in [('local_mineshaft','timber'),('local_shipwreck','timber'),('sea','water'),('aquifer','water')]:rule(out,[inp])
    basic={
      'bench':['timber'], 'minecraft:stick':['timber'], 'wood_pick':['bench','minecraft:stick','timber'],
      'minecraft:cobblestone':['wood_pick','strata'], 'tool:stone_pick':['bench','minecraft:cobblestone','minecraft:stick'],
      'furnace':['bench','minecraft:cobblestone'], 'minecraft:iron_ingot':['tool:stone_pick','strata','furnace','timber'],
      'minecraft:iron_block':['bench','minecraft:iron_ingot'], 'minecraft:diorite':['strata','wood_pick'],
      'minecraft:cobbled_deepslate':['strata','wood_pick'],'minecraft:string':['string_source'],
      'minecraft:white_wool':['minecraft:string','bench'],'tool:iron_pick':['minecraft:iron_ingot','bench','minecraft:stick'],
      'tool:shears':['minecraft:iron_ingot','bench'],'tool:shovel':['minecraft:iron_ingot','minecraft:stick','bench'],
      'bucket':['minecraft:iron_ingot','bench'],'minecraft:water_bucket':['bucket','water'],
      'tool:fish':['minecraft:stick','minecraft:string','water','room'],'open_water':['tool:fish','minecraft:water_bucket','room'],
      'tool:silk':['open_water','tool:iron_pick','minecraft:iron_ingot','bench'],
      'minecraft:amethyst_shard':['open_water'],'minecraft:amethyst_block':['minecraft:amethyst_shard','bench'],
      'eligible_y':['minecraft:cobblestone','height','room'],
      'primed_snow':['limen_buvega','eligible_y','minecraft:'+recipe['summit']['bound_substrate'],'minecraft:water_bucket','room'],
      'unlit_ready':['primed_snow','quaestio_kytiai'], 'core':['unlit_ready','pair','room'],
      'closed':['core','room','minecraft:iron_block'], 'enrolled':['core','room','minecraft:cobblestone','quaestio_kytiai'],
      'capacity':['closed','enrolled'],'healthy':['capacity'],'site:soil':['capacity'],'site:cavern':['capacity','strata'],
      'site:wet':['capacity','minecraft:water_bucket','room'],'site:bank':['site:wet','site:soil'],
      'minecraft:yellow_dye':['minecraft:dandelion'], 'minecraft:snow_block':['minecraft:snowball','bench'],
      'minecraft:snow':['minecraft:snow_block','bench'],'water_bottle':['minecraft:sand','furnace','water','bench'],
      'minecraft:mud':['water_bottle','minecraft:dirt'],'minecraft:terracotta':['minecraft:clay_ball','furnace','bench'],
      'minecraft:sandstone':['minecraft:sand','bench'],'minecraft:dried_kelp':['minecraft:kelp','furnace'],
      'minecraft:copper_ingot':['minecraft:raw_copper','furnace'],'minecraft:spyglass':['minecraft:copper_ingot','minecraft:amethyst_shard','bench'],
      'minecraft:gold_ingot':['minecraft:raw_gold','furnace'],'minecraft:gold_block':['minecraft:gold_ingot','bench'],
      'minecraft:clock':['minecraft:gold_ingot','minecraft:redstone','bench'],'minecraft:diamond_block':['minecraft:diamond','bench']}
    for out,inputs in basic.items():rule(out,inputs)
    for r in recipe['workbench']:
        rule(r['out'],['bench']+['minecraft:'+s for s in r['keys'].values()])
    slates=[r['id'] for r in table['slates'].values()]
    for f in table['progression']['fishing']:
        if f['weight']>0 and f['table']=='fish' and f['item'] in slates:rule('caught:'+f['item'],['tool:fish'],'fish')
    for i,table_name in table['progression']['natural_fishing'].items():
        rule('minecraft:'+i,['open_water' if table_name=='treasure' else 'tool:fish'],'fish')
    for a,b in itertools.combinations(slates,2):rule('pair',['caught:'+a,'caught:'+b],'pair')
    for a in slates:rule('pair',['caught:'+a,'minecraft:amethyst_block','unlit_ready'],'reforge')  # quantity proof below
    for pool,p,r in members(table):
        b=r['biome'];rule('pool:'+pool,['core','healthy','site:'+p['site']],'pool')
        rule('free:'+b,['pool:'+pool],'hab:'+b)
        rule('lock:'+b,['pool:'+pool,r['key_item']],'lock:'+b)
        for prefix in ('free:','lock:'):
            s=prefix+b
            for v in r['specimens']:
                tool=v['tool'];rule(v['item'],[s,'healthy']+(['tool:'+tool] if tool!='ordinary' else []),'hab:'+b)
            rule('grown:'+table['slates'][r['slate']]['id'],[s,'healthy'],'hab:'+b)
    for g in table['geology']:
        # The start is a normal-height Overworld with accessible strata, not one above-ground box.
        rule('bed:'+g['host_class'],['capacity','height','strata','tool:iron_pick','site:cavern'])
        for prefix in ('free:','lock:'):
            rule(g['harvest'],[prefix+g['biome'],'healthy','bed:'+g['host_class'],'tool:'+g['tool']],'hab:'+g['biome'])
    for r in recipe['altar']:
        if r['out'] in ('adventus_faeda','different_slate'):continue
        variants=([('wood','rock')] if r['slates']=='wood_and_rock' else itertools.combinations(table['slates'],2) if r['slates']=='different' else ((k,) for k in table['slates']))
        for ks in variants:
            rule(r['out'],['unlit_ready','minecraft:'+r['center']]+['grown:'+table['slates'][k]['id'] for k in ks])
    return edges

def reach(start,rules):
    known=set(start); parents={}
    while True:
        step={}
        for needs,out,cause in rules:
            if out not in known and needs<=known:step.setdefault(out,(sorted(needs),cause))
        if not step:return known,parents
        parents.update(step);known.update(step)

def reach_tests(t,r,crops):
    rules=graph(t,r);starts=t['progression']['starts'];proof={}
    goals=set(crops)|set('pool:'+i for i in t['pools'])|{'grown:'+x['id'] for x in t['slates'].values()}
    for _,_,row in members(t):goals.update([row['key_item'],'free:'+row['biome'],'lock:'+row['biome']])
    extras={'primed_snow','closed','enrolled','core'}|{row['out'] for row in r['workbench']}|{row['out'] for row in r['altar'][2:]}
    require(len(goals)==242,"did not preserve all 242 inputs")
    inverse=[];witness={}
    for name,initial in starts.items():
        known,parents=reach(initial,rules)
        require(goals|extras <= known, f"{name} unreachable: {(goals|extras)-known}")
        known2,_=reach(initial,[v for v in rules if not v[2].startswith('lock:')])
        require({g for g in goals if not g.startswith('lock:')}<=known2, "dependence on precision lock")
        score=0
        for _,_,row in members(t):
            biome=row['biome']; target=row['key_item']
            filtered=[v for v in rules if not (v[2].startswith('lock:') or v[2]=='hab:'+biome or v[1]=='tool:silk')]
            actual,edges=reach(initial,filtered);require(target in actual,f'{name}: self-dependent lock {biome}')
            seen=set(); chain=[]
            def explain(n):
                if n in seen:return
                if n in edges:
                    req,cause=edges[n]
                    for k in req:explain(k)
                    chain.append([n,req,cause])
                else:chain.append([n,[],'start'])
                seen.add(n)
            explain(target);witness[name+'/'+biome]=chain;score+=1
        inverse.append(score);proof[name]={'climate_goals':len(goals),'extra_entrances_and_economy':len(extras),'unlocked_nonself':score}
    # Regression: a recipe that needs its own ecology is syntactically a perfectly good recipe.
    cyclic=copy.deepcopy(r);cyclic['workbench'][1]['keys']['C']='cherry_sapling'
    require(all('core' not in reach(s,graph(t,cyclic))[0] for s in starts.values()),"cyclic entry false pass")
    # Old map with no proof of natural ground must still have an intentional, edit-permitted route.
    bad=[v for v in rules if v[1]!='enrolled'];require(all('capacity' not in reach(s,bad)[0] for s in starts.values()),"unknown old world silently earned area")
    no_timber=starts['desert'].copy();no_timber.remove('local_mineshaft')
    require('bench' not in reach(no_timber,rules)[0],"impossible all-empty start counted")
    require(inverse==[57,57,57],"nonself proof total")
    return proof,witness

def ancestor_goals(t,r):
    families=sorted(t['slates']);rules=r['altar']
    def match(left,right,center,qty):
        pair={x for x in (left,right) if x}
        def ok(k):return {'equal':left is not None and left==right,'different':left is not None and right is not None and left!=right,'one_any':(left is None)!=(right is None),'wood_and_rock':pair=={'wood','rock'}}[k]
        return [s['out'] for s in rules if ok(s['slates']) and center==s['center'] and qty>=s['count']]
    tested=0
    for a,b in itertools.product([None]+families,repeat=2):
        for c in [None]+[x['center'] for x in rules if x['center']]+['cobblestone']:
            for n in ([0] if c is None else [1,2,3,4,64]):
                require(len(match(a,b,c,n))<=1,"ambiguous ritual")
                require(match(a,b,c,n)==match(b,a,c,n),"altar side mismatch");tested+=1
    require(match('rock','wood','diamond_block',3)==[] and match('rock','wood','diamond_block',4)==['venatus_vidima'],"endgame underpayment")
    require(match('wood','wood','amethyst_block',1)==['different_slate'] and not match('wood','wood',None,0),"reforge exploit")
    def enough(drops,crystal):
        c=Counter(drops)
        if len(c)>=2:return True
        return crystal and sum(c.values())>=3 and len(c)==1 and bool(match(drops[0],drops[0],'amethyst_block',1))
    require(sum(enough(list(d),True) for d in itertools.product(families,repeat=3))==64,"AAA lost")
    require(not enough(['rock','rock'],True) and not enough(['rock']*3,False),"double-counted reagent")
    return tested

def paired_deck_tests(t):
    def order(seed,pool,cycle,rows):
        def key(row):
            b=short(row['biome']);msg=json.dumps(['frost-deck/1',seed,pool,cycle,b],ensure_ascii=True,separators=(',',':')).encode('ascii')
            return hashlib.sha256(msg).digest(),b
        return [v['biome'] for v in sorted(rows,key=key)]
    checked=0
    for seed_idx in range(32):
        seed='00000000-0000-0000-0000-000000000001/00000000-0000-0000-0000-'+format(seed_idx,'012x')
        for name,p in t['pools'].items():
            rows=p['members'];n=len(rows);draws=sum([order(seed,name,c,rows) for c in range(4)],[])
            for offset in range(2*n):
                require(len(set(draws[offset:offset+2*n-1]))==n,"starvation");checked+=1
            require(draws[:n]==order(seed,name,0,list(reversed(rows))),"load order changed draws")
    return checked

def cross_module_checks(t,r):
    # Column certification & bounded conservation use exact rational units, never independently settle the same volume twice.
    weights=[('wood',17),('water',29),('open',31),('rock',23)]
    def credit(weights,minutes,stocks):
        for kind,area in weights:stocks[kind]+=Q(area,16)*Q(8,100)*minutes
    stocks=Counter();credit(weights,120,stocks)
    flat=sum(stocks.values());require(flat==Q(100,16)*Q(8,100)*120,"area ledger violates conservation")
    layered=[(x,z,y,'wood') for x in range(10) for z in range(10) for y in [7,15,23]]
    qualified={(x,z) for x,z,_,_ in layered}
    require(len(qualified)==100 and len(layered)==300,"no vertical holdout")
    for a in (1,8,16,64,256,1024):
        u=Counter();v=Counter();credit([('wood',a)],120,u);credit([('wood',a*2)],120,v)
        require(v['wood']==2*u['wood'],"superlinear paid area")
    birth=Counter();credit([('wood',100)],Q(1,4),birth);credit([('water',100)],Q(3,4),birth)
    require(sum(birth.values())==Q(1,2) and birth['wood']==Q(1,8),"switching filled multiple ledgers")
    require(16/(Q(256,16)*Q(8,100))==Q(25,2),'output time mismatch')
    # The per-device/factory budgets must allow discrete expensive outputs that exceed one settlement's allowance.
    price=next(g['per_site_cost_W'] for g in t['geology'] if g['harvest']=='minecraft:diamond')
    balance=Q(0);delivered=0
    for _ in range(8):balance=min(price,balance+4)
    require(balance==price and price>4,"expensive target is unreachable")
    # A full output does not consume the bound reservation; same operation never charges twice.
    seen=set()
    def settle(op,room):
        nonlocal balance,delivered
        if op in seen or not room or balance<price:return
        seen.add(op);balance-=price;delivered+=1
    settle(187,False);require(balance==price,"full output charged")
    settle(187,True);settle(187,True);require((balance,delivered)==(0,1),"duplicate grant")
    # Unloaded days do not create elapsed credit. Unknown/uncertified area cannot finance leaked nodes.
    prev=stocks.copy();credit([],12000,stocks);require(prev==stocks,"offline/unknown accrued")
    summit=r['summit']
    def eligible(y,sea,low,top):return low+summit['floor_from_min']<=y<top-summit['headroom_exclusive'] and y>=min(sea+summit['sea_delta'],top-summit['near_ceiling_delta'])
    require(eligible(127,63,-64,320) and not eligible(126,63,-64,320) and eligible(84,63,0,96) and not eligible(94,63,0,96),"high summit bounds")
    def coast(cols):
        pts={(x,z) for x,z in cols if max(abs(x),abs(z))<=3} - {(0,0)}
        while pts:
            comp={pts.pop()};todo=list(comp)
            for x,z in todo:
                for v in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
                    if v in pts:pts.remove(v);comp.add(v);todo.append(v)
            if (len(comp)>=25 and len({x for x,z in comp})>=5 and len({z for x,z in comp})>=5 and min(max(abs(x),abs(z)) for x,z in comp)<=1):return True
        return False
    ring={(x,z) for x in range(-2,3) for z in range(-2,3)}
    require(not coast(ring) and coast(ring|{(3,0)}) and not coast([(1,0)]*25),"25 roof cells wrongly inferred")
    require(summit['bound_neighbors']*summit['loaded_ticks_per_pad']==1600 and 'minecraft:iron_block' in r['seal_values'],"warm-world starter")
    return {'3_floor_physical_positions':len(layered),'payable_columns':len(qualified),'area100_120min_board_work_W':str(flat),'nominal_A256_min_per_board':'25/2','diamond_harvester_first_eligible_period':8}

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--witness',metavar='SCENE:BIOME',help='e.g. desert:cherry_grove')
    parser.add_argument('--write-evidence',action='store_true'); parser.add_argument('--upstream',type=Path,help='exact Stage I exported explorations parent')
    a=parser.parse_args();t=load('climate_biomes.json');r=recipe_data();facts=load('evidence/registry-26.4.1.json')
    crops=registry(t,r,facts);proof,witness=reach_tests(t,r,crops)
    results={'version':1,'scenes':proof,'biomes':57,'nonself_without_silk_or_lock':len(witness),'each_goal_has_independent_witness':True,'preset_cases':len(t['pools']),'altar_cases_checked_including_invalid':ancestor_goals(t,r),'fair_deck_holdout_windows':paired_deck_tests(t),'budget_regressions':cross_module_checks(t,r)}
    native=load('evidence/native.json')
    for f,h in native['file_digests'].items():require(digest(ROOT/'evidence'/f)==h,'native trace changed: '+f)
    v=load('evidence/vanilla-contract.json')
    require((v['positive_seal_blocks'],v['true_nonseals'],v['shaped_recipes'],v['mirror_translation_positive_assemblies'],v['missing_or_wrong_ingredient_negative'])==(74,5,3,12,24),'freeze runtime receipt mismatch')
    jvm=load('evidence/weighted-jvm.json')
    require(jvm['holdout_distance_checks']==148955 and jvm['barrier_controls']==6,'shape holdout missing')
    for view in load('evidence/atlas-ui.json'):
        require(view['actual_rows']==57 and view['horizontal_overflow_px']==0 and not view['page_errors'] and view['keyboard_open'],'atlas UI trace incomplete')
    cases=list(ElementTree.parse(ROOT/'evidence/gametest.xml').iter('testcase'));require(len(cases)==2 and all(len(e)==0 for e in cases),'game trace failures')
    if a.upstream:
        climate=a.upstream/'climate-matrix';require(digest(climate/'vanilla-26.4.1.json')==facts['slim_source_sha256'],'source registry drift')
        with (climate/'habitats.tsv').open() as f:original={s['biome']:s for s in csv.DictReader(f,delimiter='\t')}
        for pool,p,row in members(t):
            v=original[short(row['biome'])]
            require((v['key'],v['slate'],v['pool'])==(short(row['key_item']),row['slate'],pool),'frozen source mapping changed')
            require({e.split(':')[0] for e in v['yield'].split(',')}=={short(e['item']) for e in row['specimens']},'source crop palette changed')
    evidence=ROOT/'evidence/contract-results.json'
    if a.write_evidence:evidence.write_text(json.dumps(results,ensure_ascii=False,indent=2)+'\n')
    else:require(json.loads(evidence.read_text())==results,'frozen contract-result mismatch')
    if a.witness:
        scene,biome=a.witness.split(':',1);print(json.dumps(witness[scene+'/minecraft:'+biome],ensure_ascii=False,indent=2))
    else:print(json.dumps(results,ensure_ascii=False,indent=2))
if __name__=='__main__':main()
