"""Player/decision entry point. Example: python field.py seek cherry_grove --start desert"""
import argparse
from climate import *
from terrarium import Terrarium
NAMES={r['biome']:r['label'] for r in read_tsv("names.tsv")}
def main():
    p=argparse.ArgumentParser(description=__doc__)
    s=p.add_subparsers(dest="cmd",required=True)
    s.add_parser("list",help="list habitats by landscape and climate")
    a=s.add_parser("seek",help="independent source for a lock item");a.add_argument("biome",choices=sorted(IDX));a.add_argument("--start",choices=sorted(B['start']),default="plains")
    a=s.add_parser("walk",help="play free succession and funded healthy patches");a.add_argument("pool",choices=list(POOL));a.add_argument("--steps",type=int,default=6);a.add_argument("--seed",default="mine");a.add_argument("--lock",help="use bare vanilla item ID");a.add_argument("--cells",default=40,type=int)
    a=p.parse_args()
    if a.cmd=="list":
        for pool,members in POOL.items():
            zone,climate,_,_=P['pools'][pool];print(f"{P['zones'][zone]} / {climate} [{pool}]  "+'、'.join(NAMES[b] for b in members))
    elif a.cmd=="seek":
        r=IDX[a.biome];_,parents=closure(B['start'][a.start],nonself(a.biome,edges()));got=item(r['key'])
        print(NAMES[a.biome],"·",a.biome,"|",P['pools'][r['pool']][1],"|",r['why'])
        print("在禁用该目标、禁用所有精锁时，仍然存在下列取触媒路径：")
        for step in witness(parents,got):print(f"  {step['obtained']:<24s}  {step['action']}")
        print(f"将 minecraft:{r['key']} 放入 {r['pool']} 的单个触媒槽；移出即继续原自然轮次。")
    else:
        need(0<a.steps<=500 and 0<=a.cells<=1000000,"steps must be 1..500; nonnegative bounded cells")
        t=Terrarium(a.seed);print("原型事件（不是游戏实拍）：")
        for i in range(a.steps):
            v=t.tick(a.pool,key=a.lock);t.core.settle(v['biome'],a.cells);print(i+1,NAMES[v['biome']],"/",v["sample"],v["tool"])
        print("累计成熟石板",t.core.receipts,"尚未凑满的生长量",t.core.credit)
if __name__=="__main__":main()
