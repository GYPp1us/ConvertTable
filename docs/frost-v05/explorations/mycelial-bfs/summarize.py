"""Generate benchmark tables from instrumented server CSVs and separate Linux simulations."""
from pathlib import Path
import csv,json,math,statistics as st,sys
E=Path(__file__).resolve().parent/'evidence'
def p(a,q):
    a=sorted(a);return a[min(len(a)-1,math.ceil(len(a)*q)-1)]
def f(v,n=2):return f'{v:,.{n}f}'
def emit():
    lines=['# 压测原始数据摘要','',
           '同一基线两次新进程；两次实测值以斜杠分开。真实 MSPT 来自服务器自己的 tickTimesNanos 环，而非函数运行时间。处理 t 的总 tick 耗时由 t+1（必须连续）回读。所有毫秒均非 sleep/目标刻度。','',
           '## Java 25 · 精确 26.4.1 / Loader 0.20.1 / Fabric API 0.170.0+26.4.1','',
           '64³ 中空玻璃壳，单格开口，三个独立环；每种调度各经历 160 个逻辑 tick，轮换先后。统计去掉前 16 tick：每列 144 样本（含无需推进的 tick）。另有每次运行全部 1,572,864 项算法间成员关系比较。','',
           '|传播方案|服务端 P50 MSPT|服务端 P95 MSPT|工作 P95 ms|有效归属 / 工作秒|工作线程累计分配 MiB|',
           '|---|---:|---:|---:|---:|---:|']
    groups={}
    aliases=[('engine',0,'A · 稠密布尔表 + 原生整数 FIFO'),('engine',1,'B · Java BigInteger 区段波前'),('engine',2,'C · 懒分配 512B 区段页 + 原生整数 FIFO'),
             ('phase',0,'空负载对照'),('phase',1,'逐格重建 + 立即群系包'),('phase',2,'区段合并 + 每 4 tick 专包')]
    for d in sorted(E.glob('rep*')):
        for tag,filename in [('phase','myc-ticks.csv'),('engine','myc-frontier-ticks.csv')]:
            rr=list(csv.DictReader((d/filename).open()))
            for r,v in zip(rr,rr[1:]):
                if tag=='phase' and int(r['tick'])<=30 or tag=='engine' and int(r['logical'])<16:continue
                nk='server_tick' if tag=='phase' else 'game_tick'
                if int(v[nk])!=int(r[nk])+1:raise AssertionError('nonconsecutive measured game ticks')
                groups.setdefault((tag,int(r[tag]),d.name),[]).append((float(v['previous_tick_ms']),float(r['work_ms']),int(r.get('payload_bytes',0)),
                    int(r.get('simulated_watcher_packets',0)),int(r.get('growth',0)),int(r.get('allocated_bytes',0))))
    for tag,i,name in aliases:
        if tag=='phase' and i==0:
            lines+=['','每个非空 tick 同一列 16 笔真实服务器 ID 赋值，每局 302 个 tick，前 30 个 JIT 热身不计，最后一条无后继耗时不计。无玩家真实联网；每次发送另用原版编码→解码→另一 LevelChunk，模拟一个观察者的内容和费率。未包含 TCP/framing/压缩/TLS。','',
                      '|群系同步方案|服务端 P50 MSPT|服务端 P95 MSPT|回调 P95 ms|每次实验包数|未压缩编码正文合计 B|','|---|---:|---:|---:|---:|---:|']
        gs=[groups[tag,i,k] for k in ('rep1','rep2')]
        cols=[[p([n[0] for n in g],.5),p([n[0] for n in g],.95),p([n[1] for n in g],.95)] for g in gs]
        for g,col in zip(gs,cols):
            if tag=='engine':
                col.extend([sum(n[4] for n in g)/(sum(n[1] for n in g)/1000),sum(n[5] for n in g)/1048576])
            else:col.extend([sum(n[3] for n in g),sum(n[2] for n in g)])
        fmt=(3,3,3,0,2 if tag=='engine' else 0)
        vals=[]
        for a,b,n in zip(cols[0],cols[1],fmt):
            aa=f(a,n);bb=f(b,n);vals.append(aa if aa==bb else f'{aa} / {bb}')
        lines.append('|'+name+'|'+'|'.join(vals)+'|')
    lines+=['','## Python · 传播与持久化（非 Minecraft MSPT）','',
            '每方案／场景两次独立 Python 进程，顺序反转。下表列两次中位：传播吞吐 = 完成的三环归属数 / 传播段实际墙钟；队列、临时工作、空时钟均计时。堆是同步结束后递归去重的已到达 Python 对象（不是 JVM 或整个进程）；SQLite 是 WAL checkpoint 后磁盘文件实际长度。原始 JSON 另列 P99、最大值、RSS、两种恢复耗时和逐场几何摘要。','',
            '|场景 / 方案|环归属总数|每秒归属|调度 P95 ms|最大 ms|保留堆 MiB|SQLite KiB|完整保存 ms|完整恢复 ms|',
            '|---|---:|---:|---:|---:|---:|---:|---:|---:|']
    js=json.loads((E/'sim.json').read_text());group={}
    for r in js['rows']:group.setdefault((r['scene'],r['kind'],r['budget_ms']),[]).append(r)
    names={'open':'无墙','sealed':'闭壳','leaking':'单格穿壳','two_cores':'双核心＋狭缝','unloaded':'半侧未加载','large_open':'大外溢'}
    for (s,k,b),rows in group.items():
        if len(rows)!=2:raise ValueError('incomplete replicate: '+s)
        med=lambda key:st.median(r[key] for r in rows)
        nm=names[s]+' / '+('逐坐标集合' if k=='voxel' else '区段位图')+(f'，{b}ms 软预算' if b else '')
        lines.append('|'+nm+'|'+'|'.join((f(med('claims'),0),f(med('claims_sec'),0),f(med('simulated_p95'),3),f(med('simulated_max'),3),f(med('retained_bytes')/1048576,3),f(med('sqlite_bytes')/1024,1),f(med('save_ms'),2),f(med('full_restore_ms'),2)))+'|')
    lines+=['','## 独立冷恢复与增量续接','',
            '独立 SQLite 实际读写，打开时只取活跃前沿、封墙夹具、暂停目标；历史内部页首读为 0，之后共享 LRU 64 页。下表是另一次独立测量，不与上表同进程。','',
            '|场景|全量/懒打开 ms|全量堆 / 初始活跃数据 MiB¹|续跑 2 tick 全量/懒页 ms|懒页读盘次数|本次更新历史页|事务 ms|',
            '|---|---:|---:|---:|---:|---:|---:|']
    for x in json.loads((E/'paging.json').read_text()):
        lines.append('|%s|%.2f / %.2f|%.2f / %.2f|%.2f / %.2f|%d|%d|%.2f|' %(names[x['scene']],x['full_open_ms'],x['paged_open_ms'],x['full_owned_heap_B']/1048576,x['initial_live_heap_B']/1048576,x['two_ticks_eager_ms'],x['two_ticks_paged_ms'],x['db_mask_reads'],x['changed_historical_rows'],x['transaction_ms']))
    lines+=['','¹ 全量堆在续跑后读取；懒页为打开时去重活跃记录，未含 sqlite 页缓存、运行时、I/O 线程。两种续跑后的几何摘要逐字一致。','',
            '## 半径与保形 / 独立验证','',
            '同一个根，纯 CPU 单层。射线给出离散格点的最远欧氏距离；分数相近时受不到一个射线步长的量化误差影响。','',
            '|额定半径|几何|体素数|用时 s|X 轴|面对角|体对角|','|---:|---|---:|---:|---:|---:|---:|']
    for r in json.loads((E/'weighted.json').read_text())['rows']:
        v=r['sample_ray_lengths'];lines.append(f"|{r['radius']}|{r['method']}|{r['voxels']:,}|{r['seconds']:.4f}|{v[0]:.2f}|{v[1]:.2f}|{v[2]:.2f}|")
    lines+=['','来源：[两轮服务端 CSV](evidence/rep1/) · [第二轮](evidence/rep2/) · [模拟全量](evidence/sim.json) · [冷分页](evidence/paging.json) · [角向误差](evidence/weighted.json) · [单元／反例日志](evidence/unit.txt)。','']
    return '\n'.join(lines)
if __name__=='__main__':Path(sys.argv[1] if len(sys.argv)>1 else 'RESULTS.md').write_text(emit())
