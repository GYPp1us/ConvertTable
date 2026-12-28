"""Small cold-start contract candidate; not vanilla freezing and not a new production recipe."""
from dataclasses import dataclass,field
from climate import B,need
SPEC=B["summit_candidate"]
@dataclass
class Priming:
    # event IDs are eight fixed pads reserved explicitly for this ritual, NOT arbitrary nearby player blocks.
    used:set=field(default_factory=set)
    snow:set=field(default_factory=set)
    def pulse(self,*,y,sky,water,unlit,bed,empty):
        if not(unlit and y>=SPEC["minimum_y"] and sky and water):return None
        available=[i for i in range(8) if i not in self.used and i in empty and bed.get(i)==SPEC["cold_bed"]]
        if not available:return None
        i=min(available);self.used.add(i);self.snow.add(i);return i
    def remove_bound_frost(self,i):
        # Bound ritual snow is a visible altar state, not a harvestable vanilla snow layer.
        self.snow.discard(i)
        return () # no items
    def restart(self,paid_fresh_water):
        if not paid_fresh_water:return False
        self.snow.clear();self.used.clear();return True
    def qualified(self,*,natural_cold_snow=False):
        return natural_cold_snow or len(self.snow)==SPEC["snow_layers_required"]
def summit_checks():
    p=Priming();b={i:"minecraft:diorite" for i in range(8)};e=set(b)
    opts=dict(y=192,sky=True,water=True,unlit=True,bed=b,empty=e)
    need(p.qualified(natural_cold_snow=True) and not p.qualified(),"natural vs artificial split")
    for key,value in [('sky',False),('y',191),('water',False),('unlit',False),('empty',set())]:
        need(p.pulse(**(opts|{key:value})) is None,"invalid warm-world snow")
    for _ in range(8):need(p.pulse(**opts) is not None,"warm summit did not progress")
    need(p.qualified() and p.pulse(**opts) is None,"uncapped first snow")
    need(p.remove_bound_frost(0)==(),"printed ordinary snow");need(not p.qualified() and p.pulse(**opts) is None,"snow farming by clearing a ring pad")
    need(not p.restart(False) and p.restart(True) and not p.snow and not p.used,"cannot recover damaged ritual")
    for _ in range(8):p.pulse(**opts)
    need(p.qualified(),"paid restart did not recover")
    return {"candidate_min_y":192,"no_imported_snow":True,"accepted_warm_summit_pads":8,"no_preexisting_snow_recipe":True,"low_or_covered_or_dry_or_lit_or_occupied":"no charge","player_break_after_pulse":"not replenished by this ritual; abandon/reset ritual costs supplied input"}
