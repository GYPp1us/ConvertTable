"""ConvertTable Frost v0.5 — executable decision candidate; no Minecraft mod loader."""
import csv, hashlib, itertools, json
from collections import Counter, defaultdict
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

HERE=Path(__file__).resolve().parent
def read_json(name): return json.loads((HERE/name).read_text(encoding="utf-8"))
def read_tsv(name):
    with (HERE/name).open(encoding="utf-8",newline="") as f:return list(csv.DictReader(f,delimiter="\t"))
def need(ok,why):
    if not ok: raise ValueError(why)
def item(x):return "item:"+x
def harvest_list(row):
    for word in row["yield"].split(","):
        key,_,tool=word.partition(":")
        yield key,tool
def required():
    return set(" ".join(line.split("#",1)[0] for line in (HERE/"required.txt").read_text(encoding="utf-8").splitlines()).split())
P=read_json("pools.json"); ROW=read_tsv("habitats.tsv"); ORE=read_tsv("geology.tsv")
B=read_json("progression.json"); R=read_json("vanilla-26.4.1.json"); RAW=read_json("fishing-baseline.json")
SLATE={k:v[1] for k,v in P["slates"].items()}
IDX={r["biome"]:r for r in ROW}
POOL={k:tuple(sorted(r["biome"] for r in ROW if r["pool"]==k)) for k in P["pools"]}

def check_registry(rows=None):
    rows=ROW if rows is None else rows; ids=[r["biome"] for r in rows]; ir=set(R['vanilla_items']); bio=R["biomes"]
    need(len(ids)==len(set(ids)) and set(ids)==set(bio),"missing, duplicate or non-overworld habitat: "+repr(set(ids)^set(bio)))
    need(len(bio)==57 and sum(x["parameters"] for x in bio.values())==7595,"wrong release fact count")
    need({r['pool'] for r in rows}==set(P["pools"]),"unused or unknown pool")
    keys=set(); allproducts=set()
    for r in rows:
        p,b=r['pool'],r['biome']; need(r['slate'] in SLATE,"bad slate")
        need(r['key'] in ir,b+": unregistered lock item "+r['key'])
        need((p,r['key']) not in keys,"ambiguous item within "+p); keys.add((p,r['key']))
        need(r['anchor'] in bio[b]['features'] or r['anchor'] in ('natural:sediment','natural:rock','natural:snow'),b+': bad feature anchor '+r['anchor'])
        for i,t in harvest_list(r):
            need(i in ir,b+": unregistered output "+i); allproducts.add(i)
            need(t in ('','shears','stone_pick','iron_pick','silk','fish','shovel'),b+": bad tool "+t)
    for g in ORE:
        need(g['feature'] in bio[g['source']]['features'],"missing actual placed feature "+str(g))
        need(g['harvest'] in ir,"unknown mineral "+g['harvest']);allproducts.add(g['harvest'])
    need(required()<=allproducts,"missing named specialty "+str(required()-allproducts))
    got={e['item'] for e in RAW['entries'] if e['table']=='fish' and e['weight']>0}
    need(got==set(SLATE.values())==set(B['fish_contract']['slates']),"fishing slate IDs disagree with base")
    for op,inputs,outputs in B['actions']:
        for s in inputs+outputs:
            if s.startswith('item:'):need(s[5:] in ir,"non-vanilla material "+s)
    return allproducts

# AND hyperedges; many alternatives to same result are OR. Capabilities mean repeated access,
# never primitive inventory counts. Reforge consumption is checked separately below.
@dataclass(frozen=True)
class Edge:
    needs:frozenset
    gives:tuple
    label:str
    source:str=""
def edge(i,o,label,source=""):return Edge(frozenset(i),tuple(o),label,source)
def edges():
    es=[edge(i,o,label,"action:"+label) for label,i,o in B["actions"]]
    for r in RAW['entries']:
        if r["weight"]<=0:continue
        if r['table']=='fish':
            es.append(edge(["tool:fish"],["catch:"+r['item']],"原始钓鱼奖励 "+r['item'],"fish"))
        elif r['item']=='minecraft:amethyst_shard' and r['table']=='treasure':
            es.append(edge(["open_fishing"],[item("amethyst_shard")],"开阔水域钓鱼宝藏（基线）","fish"))
    es.append(edge(["tool:stone_pick","diggable_strata","tool:iron_pick"],[item("amethyst_shard")],"本地可接近晶洞采成熟紫晶簇（可选）","geode"))
    for i in ("lily_pad","ink_sac","pufferfish"):
        cat=next(c for c in ('fish','junk','treasure') if i in R['fishing'][c])
        es.append(edge(["open_fishing" if cat=='treasure' else "tool:fish"],[item(i)],f"原版钓鱼 {cat}: {i}","fish"))
    for a,b in itertools.combinations(SLATE.values(),2):
        es.append(edge(["catch:"+a,"catch:"+b],["pair"],"各保留一枚不同种类的钓鱼石板","pair"))
    for a in SLATE.values():
        es.append(edge(["catch:"+a,item("amethyst_shard"),"bench","altar","snow_cap","staff"],["pair"],"若全同：留一枚、另外两枚加一块紫水晶重铸；得异种","reforge"))
    for r in ROW:
        p,b,s=r["pool"],r["biome"],r["slate"]; site="site:"+P['pools'][p][3]
        es.append(edge(["core","capacity",site],["pool:"+p],"摆好场地，空触媒选择 "+p,"pool"))
        es.append(edge(["pool:"+p],["free:"+b],f"{p} 无触媒轮次自然演化 → {b}","free:"+b))
        es.append(edge(["pool:"+p,item(r['key'])],["locked:"+b],f"{p} 放入 {r['key']} 精锁 {b}","lock:"+b))
        for mode in ("free","locked"):
            src=mode+":"+b
            for i,t in harvest_list(r):
                es.append(edge([src,"healthy"]+(["tool:"+t] if t else []),[item(i)],f"从 {b} 成熟的可再生床收取 {i}"+(f"（{t}）" if t else ""),"crop:"+b))
            es.append(edge([src,"healthy"],["grown:"+SLATE[s]],f"{b} 健康成熟后凝结 {SLATE[s]}","slate:"+b))
    for g in ORE:
        for mode in ("free","locked"):
            es.append(edge([mode+":"+g["source"],"healthy","bed:"+g['bed'],"tool:"+g["tool"]],[item(g['harvest'])],f"{g['source']} / {g['feature']} 合法高度岩床 → {g['harvest']}","ore:"+g['source']))
    return es

def closure(start, rules=None):
    # Level by level, resolution order cannot turn a dependency cycle into a source.
    known={a:0 for a in start}; parents={}
    es=edges() if rules is None else rules;depth=0
    while True:
        level={}
        for e in es:
            if e.needs <= known.keys():
                for x in e.gives:
                    if x not in known and x not in level:level[x]=e
        if not level:return known,parents
        depth+=1
        for k,e in level.items(): known[k]=depth;parents[k]=e
def witness(parents,target):
    seen=set(); order=[]
    def visit(x):
        if x in seen:return
        seen.add(x)
        if x in parents:
            e=parents[x]
            for k in sorted(e.needs):visit(k)
            order.append({"obtained":x,"action":e.label,"requires":sorted(e.needs)})
        else:order.append({"obtained":x,"action":"场景起点","requires":[]})
    visit(target);return order
def goals():
    return (set("pool:"+p for p in POOL) | {"free:"+b for b in IDX} | {"locked:"+b for b in IDX}
            | {item(r['key']) for r in ROW} | {item(i) for i in check_registry()} | {"grown:"+s for s in SLATE.values()})
def nonself(b,rules):
    excluded={stem+":"+b for stem in ("free","lock","crop","ore","slate")}
    return [e for e in rules if e.source not in excluded and not e.source.startswith("lock:")]

def can_pair(drops,reagent):
    """Finite, consumptive one-altar search for a pair, before any core exists."""
    todo=[(tuple(Counter(drops)[i] for i in range(4)),reagent)]
    visited=set()
    while todo:
        count,blocks=todo.pop()
        if (count,blocks) in visited:continue
        visited.add((count,blocks))
        if sum(n>0 for n in count)>=2:return True
        if blocks:
            for i,v in enumerate(count):
                if v<2:continue
                for other in range(4):
                    if i==other:continue
                    c=list(count);c[i]-=2;c[other]+=1
                    todo.append((tuple(c),blocks-1))
    return False

@lru_cache(maxsize=1024)
def order(seed,pool,cycle):
    # Versioned, length-delimited, no language-specific hash() or random algorithm.
    def rank(b):
        encoded=json.dumps(["frost-deck/1",str(seed),pool,cycle,b],separators=(",",":"),ensure_ascii=True).encode("ascii")
        return hashlib.sha256(encoded).digest(),b
    return sorted(POOL[pool],key=rank)
class Core:
    def __init__(self,seed): self.seed=str(seed);self.steps={};self.credit={k:0 for k in SLATE};self.receipts={k:0 for k in SLATE};self.last_period=-1
    def select(self,pool,key=None):
        need(pool in POOL,"unknown pool")
        if key:
            matches=[x for x in POOL[pool] if IDX[x]['key']==key];need(len(matches)==1,"触媒和当前气候不匹配；保留原设置与物品。")
            return matches[0]
        n=len(POOL[pool]);cycle,i=divmod(self.steps.get(pool,0),n)
        return order(self.seed,pool,cycle)[i]
    def complete(self,pool,key=None,*,valid=True):
        target=self.select(pool,key)
        if not valid:return None   # Waiting for substrate is not a productive draw.
        if not key:self.steps[pool]=self.steps.get(pool,0)+1
        return target
    def settle(self,biome,productive_cells,periods=1,*,healthy=True):
        need(biome in IDX and type(productive_cells)==type(periods)==int and min(productive_cells,periods)>=0,"bad settlement units")
        if not healthy:return 0
        k=IDX[biome]['slate']; self.credit[k]+=productive_cells*periods
        n,self.credit[k]=divmod(self.credit[k],P['economy']['credit_units_per_slate']);self.receipts[k]+=n;return n
    def settle_period(self,period,assignments,*,healthy=True):
        """Commit a single, strictly ordered period per core. Each cell has one current habitat.
        Caller supplies canonical coordinates, e.g. (x,y,z); equal IDs cannot earn twice.
        Duplicate delivery is a no-op even after recovery. Skips are rejected, not multiplied.
        """
        need(type(period)==int and period>=0,"bad period")
        if period<=self.last_period:return dict.fromkeys(SLATE,0)
        need(period==self.last_period+1,"nonconsecutive settlement; replay missing period")
        seen=set();group=Counter()
        for cell,biome in assignments:
            need(cell not in seen and biome in IDX,"duplicate cell or unknown habitat");seen.add(cell);group[biome]+=1
        delta=dict.fromkeys(SLATE,0)
        for biome,n in group.items():delta[IDX[biome]["slate"]]+=self.settle(biome,n,healthy=healthy)
        self.last_period=period;return delta
    def snapshot(self):
        return json.dumps({"v":1,"seed":self.seed,"steps":self.steps,"credit":self.credit,"receipts":self.receipts,"last_period":self.last_period},sort_keys=True)
    @classmethod
    def restore(cls,s):
        v=json.loads(s);need(v['v']==1,"unsupported deck version");obj=cls(v['seed']);obj.last_period=v['last_period'];need(type(obj.last_period)==int and obj.last_period>=-1,'bad period watermark')
        for k in ("steps","credit","receipts"):
            need(all(type(x)==int and x>=0 for x in v[k].values()),"invalid persisted counter")
            setattr(obj,k,dict(v[k]))
        need(set(obj.steps)<=set(POOL) and set(obj.credit)==set(obj.receipts)==set(SLATE),"unknown pool or slate counter")
        need(all(x<P['economy']['credit_units_per_slate'] for x in obj.credit.values()),"uncashed credit")
        return obj
