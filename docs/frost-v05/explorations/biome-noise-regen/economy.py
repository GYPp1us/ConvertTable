"""One step = one simulated, loaded server minute; units are *work*, not item count."""
from dataclasses import dataclass, asdict
from math import floor, isclose

COST = {"leaf": 1.0, "rock": 1.0, "ore": 4.0, "slab": 16.0}


@dataclass(frozen=True)
class Stones:
    lux: int = 0
    brake: str = "advance"       # expansion only
    guard: int = 0
    harvesters: int = 0

    @property
    def light(self):
        return min(max(self.lux, 0), 3)

    @property
    def front(self):
        return (1 + 0.15*self.light) * {"advance": 1., "slow": .35, "freeze": 0.}[self.brake]


@dataclass
class Eco:
    area: int                    # unique maintained, sealed horizontal land (not sum of levels)
    stones: Stones
    stock: float                 # weighted *physically available* harvest
    credit: float                # stress buffer; never item stock
    ash: float = 0.
    slab_work: float = 0.
    dormant: bool = False
    quiet: int = 0
    minute: int = 0
    total_take: float = 0.
    total_regen: float = 0.
    total_boards: int = 0

    @property
    def base(self):
        return self.area/16

    @property
    def buffer(self):
        return self.base * (8 + 4*int(self.stones.guard > 0))

    @property
    def maxstock(self):
        return 16*self.base

    @classmethod
    def mature(cls, area, stones=None):
        if area <= 0:
            raise ValueError("No paid area: do not tick/create a productive ledger")
        m = cls(area, stones or Stones(), 0., 0.)
        m.stock, m.credit = m.maxstock, m.buffer
        return m

    def step(self, manual=0., automated=False, free_output=0., loaded=True, protect_young=True):
        if min(manual, free_output) < 0:
            raise ValueError("negative harvest")
        # Idle/unloaded time grants no cumulative work or queued deliveries.
        if not loaded:
            return {"manual": 0., "auto": 0., "regen": 0., "slabs": 0, "budget": 0.}
        self.minute += 1
        # Finite physically present stock. free_output is insertable work-equivalent for this sample.
        # A manual event is debited whether its item was collected or destroyed.
        picked = min(manual, self.stock)
        auto = min(4*max(0,self.stones.harvesters), self.stock-picked, free_output) if automated else 0.
        spend = picked + auto
        self.stock -= spend
        self.total_take += spend
        self.quiet = 0 if spend > 1.e-10 else self.quiet+1
        base = self.base
        # Three Lux max; each raises gross 15% but costs 5%. Hysteresis uses net throughput.
        net = base*(1 + .10*self.stones.light)
        healthy_share = max(0.,1-self.ash/self.area)
        budget = net*healthy_share
        regen = slab_input = repaired = 0.
        if self.dormant:
            # No products while dormant. Recovery is paid by intact SEALED footprint, not
            # living area: a fully black plot is recoverable. No banking undelivered items.
            self.credit = max(0., min(self.buffer,self.credit+(net*.35 if not spend else -spend)))
            if spend:
                self.ash = min(self.area,self.ash + min(self.area-self.ash,base*(.75 if self.stones.guard else 1.5)))
            if self.quiet >= 6 and self.credit >= .60*self.buffer:
                self.dormant = False  # next minute may produce
        else:
            # First charge actual demand, before minting anything. Retire damaged surface first.
            # Picking the last shoots is observed depletion, not a penalty for merely clicking.
            low_stock = max(0.,1-self.stock/(.30*self.maxstock))
            juvenile_loss = min(spend,.9*base)*low_stock if protect_young else 0.
            self.credit = max(0.,min(self.buffer,self.credit + budget - spend - juvenile_loss))
            if self.credit <= .25*self.buffer:
                self.dormant=True
                self.quiet=0
                self.ash=min(self.area,self.ash+base*(.75 if self.stones.guard else 1.5))
            else:
                # Restoration uses a bounded share of *sealed* area work even if live area is zero.
                repair_budget=min(.25*net,self.ash)
                repaired=repair_budget
                self.ash -= repaired
                usable=min(max(0.,net-repaired),budget)
                if self.credit >= .70*self.buffer and self.stock >= .25*self.maxstock:
                    slab_input=.08*usable
                    self.slab_work += slab_input
                regen=min(self.maxstock-self.stock,usable-slab_input)
                self.stock+=regen
                self.total_regen+=regen
        slabs=floor((self.slab_work+1e-10)/COST["slab"])
        self.slab_work=max(0.,self.slab_work-slabs*COST["slab"])
        self.total_boards+=slabs
        assert -1e-8<=self.stock<=self.maxstock+1e-8 and 0<=self.ash<=self.area
        assert regen+slab_input+repaired <= net+1e-8
        return {"manual": picked,"auto": auto,"regen": regen,"slabs": slabs,"budget": net}

    def save(self):
        return asdict(self)

    @classmethod
    def restore(cls, blob):
        obj=dict(blob)
        obj["stones"]=Stones(**obj["stones"])
        return cls(**obj)


def simulate(name, steps=120, area=256, protect_young=True):
    configs = {"gentle":Stones(), "mine":Stones(), "recover":Stones(), "auto_full":Stones(harvesters=12),
               "output_full":Stones(harvesters=12), "guarded":Stones(guard=1),
               "lux":Stones(lux=2), "slow":Stones(brake="slow"), "freeze":Stones(brake="freeze")}
    e=Eco.mature(area,configs[name]); rows=[]; first=exit_min=None; ash_max=0.
    for t in range(1,steps+1):
        mining = (name in {"mine","guarded"}) or (name=="recover" and t<=12)
        manual=e.base*(4.0 if mining else (.55 if name in {"gentle","lux","slow","freeze"} else 0))
        before=e.dormant
        # The full-capacity case has an output sink; a physically full chest is a separate control.
        d=e.step(manual,name in {"auto_full","output_full"},0 if name=="output_full" else 1e9,protect_young=protect_young)
        if first is None and e.dormant and not before:first=t
        if exit_min is None and not e.dormant and before:exit_min=t
        ash_max=max(ash_max,e.ash)
        rows.append([name,t,round(e.credit/e.buffer,4),round(e.ash,4),round(e.stock,4),e.dormant,
                     round(d["manual"],4),round(d["auto"],4),round(d["regen"],4),d["slabs"]])
    return rows, dict(name=name,area=area,minutes=steps,first_recession=first,first_recovery=exit_min,
                      ash_peak=round(ash_max,4),end_ash=round(e.ash,4),end_health=round(e.credit/e.buffer,4),
                      harvest_work=round(e.total_take,4),regrowth_work=round(e.total_regen,4),
                      slabs=e.total_boards,front_multiplier=e.stones.front)


def earning_area(core_claims):
    """No vertical multiplication, no overlapping-core multiplication, sort-independent."""
    owned={}
    for core, columns in core_claims:
        for p in columns:
            owned[p]=min(owned.get(p,core),core)
    return {core:sum(x==core for x in owned.values()) for core,_ in core_claims}


def artificial_summit(y, sea, low, high, snow_columns, natural_cold=False):
    # Input columns have verified connected-to-altar candidate material and sky exposure;
    # count projected 4-neighbor connected columns, not stack height, separate from BFS ring layout.
    if natural_cold:return True
    if not low+8 <= y < high-2:return False
    if y < min(sea+64, high-12):return False
    points={(x,z) for x,z in snow_columns if abs(x)<=3 and abs(z)<=3}
    for start in tuple(points):
        if start not in points: continue
        component={start}; points.remove(start); todo=[start]
        while todo:
            x,z=todo.pop()
            for k in ((x-1,z),(x+1,z),(x,z-1),(x,z+1)):
                if k in points:
                    points.remove(k);component.add(k);todo.append(k)
        if (len(component)>=25 and len({p[0] for p in component})>=5 and
            len({p[1] for p in component})>=5 and min(max(abs(x),abs(z)) for x,z in component)<=1):
            return True
    return False


class HarvestBook:
    """One logical game-thread commit for the actually transferred items, not attempts."""
    def __init__(self):
        self.available={}
        self.handled={}
        self.debit=0

    def finish(self, position, nonce, kind, quantity=1, inserted=True, auto=False):
        event=(position,nonce)
        if event in self.handled or (auto and not inserted):
            return 0
        if quantity!=1 or self.available.get(position)!=(nonce,kind):
            return 0                      # not managed, stale sample or block placed back
        del self.available[position]
        self.handled[event]=True
        units=COST[kind]*quantity
        self.debit+=units
        return units


def prime_summit(y,sea,low,high,water_columns,night_minutes,explicitly_started):
    """Optional cold-start design: mineral-free water tray, one eligible column frosted per minute.
    Input is prefiltered, player-built, open-air source water within the altar's 7x7 apron.
    The ritual actually sees snow on the final columns, not a synthetic cold-biome flag.
    """
    if not explicitly_started or not artificial_summit(y,sea,low,high,water_columns):return set()
    corridor=sorted(set(water_columns),key=lambda p:(max(abs(p[0]),abs(p[1])),abs(p[0])+abs(p[1]),p))
    return {q for q in corridor if max(abs(q[0]),abs(q[1]))<=3} if night_minutes>=len(corridor) else set(corridor[:max(0,night_minutes)])


def snowball_probability(golems,needed):
    counts=[1]
    for _ in range(golems):
        new=[0]*(len(counts)+15)
        for i,count in enumerate(counts):
            for drop in range(16):new[i+drop]+=count
        counts=new
    return sum(counts[needed:])/16**golems
