"""Generate a private, completely offline field guide; every encoded route comes from the proof."""
import html, json
from climate import *
from field import NAMES
from terrarium import Terrarium
H=html.escape
def guides():
    es=edges();data=[]
    for b,r in IDX.items():
        fresh=['core','capacity','healthy','open_fishing','tool:fish','site:soil','site:wet','site:bank','site:cavern','tool:stone_pick','tool:iron_pick','tool:shears','shovel','tool:shovel','bench','water_source','item:water_bucket','furnace','string_supply','item:white_wool','item:cobbled_deepslate']
        path=witness(closure(fresh,nonself(b,es))[1],item(r['key']))
        route=[s['action'] for s in path if s['requires']]
        if not route:route=['普通生存进入本阶段时已可取得。详见完整冷启动查询。']
        data.append({"id":b,"name":NAMES[b],"pool":r['pool'],"zone":P['pools'][r['pool']][0],"key":r['key'],"clue":r['why'],"slate":P['slates'][r['slate']],"source":route,"products":[i for i,t in harvest_list(r)]+[g['harvest'] for g in ORE if g['source']==b],"rawFeature":r['anchor']})
    return data
def main():
    bio=guides();pools=P['pools'];metrics=read_json('results.json')
    seed=f'''<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>雪线以内 · 人工生态野外手册</title><style>
:root{{--ink:#142a27;--accent:#125f52;--paper:#f8f6ed;--border:#bac9bc;--sans:system-ui,"Microsoft Yahei",sans-serif;--mono:ui-monospace,monospace}}*{{box-sizing:border-box}}html{{color-scheme:light}}body{{margin:0;background:var(--paper);color:var(--ink);font:16px/1.65 var(--sans)}}main{{width:min(1160px,100%);margin:auto;padding:clamp(18px,4vw,48px)}}h1,h2,h3,p{{margin:0}}h1{{font-size:clamp(2.2rem,7vw,6rem);line-height:1.07;letter-spacing:-.065em}}h2{{font-size:clamp(1.55rem,4vw,2.6rem);line-height:1.18}}h3{{font-size:1.05rem;margin:.7em 0 .25em}}.label,code,small{{font-family:var(--mono);font-size:.77rem}}.label{{letter-spacing:.13em;color:#41645a;text-transform:uppercase;font-weight:650}}code{{overflow-wrap:anywhere}}header{{padding-bottom:1.5rem;border-bottom:2px solid var(--ink)}}.subtitle{{color:#40564e;max-width:45em;margin:.7rem 0}}.controls{{display:grid;grid-template-columns:1fr 1fr 1.5fr;gap:16px;margin:1.4rem 0}}label{{display:flex;flex-direction:column;gap:.25rem;font-weight:700;font-size:.82rem}}select,input{{font:inherit;padding:9px;color:var(--ink);background:#fffefa;border:1px solid var(--border);border-radius:3px;min-width:0}}.field{{display:grid;grid-template-columns:minmax(17rem,.9fr) minmax(20rem,1.1fr);gap:clamp(18px,4vw,48px);align-items:start}}.list{{display:grid;grid-template-columns:1fr 1fr;gap:5px;max-height:62vh;overflow:auto;padding:3px}}button{{font:inherit;text-align:left;color:var(--ink);padding:.55em .65em;border:1px solid var(--border);background:#fffefa;border-radius:3px;cursor:pointer;font-size:.9rem}}button[aria-current=true]{{background:#174a40;color:white}}:focus-visible{{outline:3px solid #d18b31;outline-offset:2px}}.card{{min-width:0;border:1px solid #90aa9b;border-top:5px solid var(--accent);background:#fefdfa;padding:clamp(16px,3vw,30px)}}.hint{{font-size:.9rem;color:#465e54}}.tag{{display:inline-block;border-bottom:1px solid #93ab9d;padding:1px 2px;margin-right:5px;overflow-wrap:anywhere}}footer{{border-top:1px solid var(--border);margin-top:2rem;padding-top:1rem}}details{{margin-top:.7rem}}summary{{cursor:pointer;font-weight:700}}ul,ol{{margin:.3em 0;padding-left:1.3em}}a{{color:var(--accent)}}.trail{{color:#41645a}}@media(max-width:690px){{.controls{{grid-template-columns:1fr 1fr;gap:9px}}.controls label:last-child{{grid-column:1/-1}}.field{{grid-template-columns:1fr}}.list{{max-height:23vh;grid-template-columns:repeat(3,minmax(0,1fr))}}button{{font-size:.8rem}}}}</style>
<main><header><p class="label">ConvertTable / FIELD NOTES 05 / 26.4.1</p><h1>雪线以内</h1><p class="subtitle">人工生态野外手册 · 看一株樱花怎样从别处的粉花开始。先选场地和气候，留空触媒槽也会演化。每个选择都可以查到独立于目标群系的取材路径。</p><p class="label">57 HABITATS &nbsp;·&nbsp; 16 CLIMATES &nbsp;·&nbsp; 4 SLATES</p></header>
<div class="controls"><label>场地<select id="zone"><option value="">全部场地</option>{''.join(f'<option value="{H(k)}">{H(v)}</option>' for k,v in P['zones'].items())}</select></label><label>气候<select id="pool"></select></label><label>查群系或触媒<input id="q" placeholder="樱花 / cherry / pink_tulip" type="search"></label></div>
<div class="field"><section><p class="label" id="count"></p><nav class="list" id="list" aria-label="群系索引"></nav></section><article class="card" id="detail" aria-live="polite"></article></div>
<footer><p><b>原型与实证分开看。</b> 这是供玩法裁决的静态手册，未装入模组。图论闭包覆盖三种起点，每种 242 个目标；真实游戏的测试是注册 ID、物品与代表性掉落读回。完整生存旅程、自然生成等待时长与美术尚未实机验证。</p><details><summary>没有木头的沙漠也能开局吗？</summary><p>沙漠样本使用同一群系内可到达的废弃矿井取木，海岛样本使用本地沉船。若把区域锁到完全无木、无结构、无初始工具，原版连工作台都造不了，不能按本证明开局。热沙漠另需未点燃雪坛的人工覆雪方案，不能指望普通水在高处结冰。</p></details><details><summary>等待多久，石板会不会偏科？</summary><p>首次进入一个空触媒气候池，最多六次成功生长会遍历整个池；这不是六个游戏刻。健康度、空间和水陆条件不达标时不推进。等面积、等健康时间，四种石板消耗相同生长量；采掉基底、反复切换或重新进世界不会白送。</p></details></footer>
<noscript><h2>可离线阅读的全量索引</h2>{''.join(f'<p>{H(x["name"])} · {H(pools[x["pool"]][1])} · <code>{H(x["key"])}</code> · {H(x["clue"])}</p>' for x in bio)}</noscript></main>'''
    js=r"""
const xs=F.biomes,pools=F.pools,zones=F.zones;const $=s=>document.getElementById(s);
const make=(t,v)=>{const e=document.createElement(t);e.textContent=v;return e},P=(parent,t,v)=>{const e=make(t,v);parent.append(e);return e};
let chosen=xs.some(x=>x.id===location.hash.slice(1))?location.hash.slice(1):'cherry_grove';
function controls(){const sel=$('pool');sel.replaceChildren(new Option('全部气候',''));for(const [id,v] of Object.entries(pools))if(!$('zone').value||$('zone').value===v[0])sel.add(new Option(v[1],id))}
function draw(){const q=$('q').value.trim().toLowerCase(),z=$('zone').value,p=$('pool').value,arr=xs.filter(x=>(!z||x.zone===z)&&(!p||x.pool===p)&&(!q||[x.name,x.id,x.key,x.clue,...x.products].some(i=>i.toLowerCase().includes(q))));
const nav=$('list'),c=$('detail');nav.replaceChildren();c.replaceChildren();$('count').textContent=arr.length+' 项 · 选择一处生态';if(!arr.length){P(c,'h2','没有匹配的生态');P(c,'p','清空搜索或改选场地。');return}if(!arr.some(x=>x.id===chosen))chosen=arr[0].id;const x=xs.find(e=>e.id===chosen),kk=pools[x.pool];
arr.forEach(r=>{const btn=make('button',r.name);btn.type='button';btn.setAttribute('aria-current',String(r.id===chosen));btn.onclick=()=>{chosen=r.id;history.replaceState(null,'','#'+r.id);draw();nav.querySelector('[aria-current=true]').focus({preventScroll:true})};nav.append(btn)});
P(c,'p',zones[x.zone]+' / '+kk[1]).className='label';P(c,'h2',x.name);P(c,'code','minecraft:'+x.id);P(c,'h3','单个精锁触媒');P(c,'code','minecraft:'+x.key);P(c,'p',x.clue+'。');const d=P(c,'details','');d.open=true;P(d,'summary','没去过这里，触媒从哪来？');const ol=P(d,'ol','');x.source.filter(s=>!s.startsWith('摆好场地')).forEach(s=>P(ol,'li',s));
P(c,'h3','成熟后可观察或采集');const mat=P(c,'p','');x.products.forEach(m=>P(mat,'code',m).className='tag');P(c,'h3','核心反哺');P(c,'p',x.slate[0]);P(c,'code',x.slate[1]);P(c,'p',F.sites[kk[3]]).className='hint';
}
$('zone').onchange=()=>{controls();draw()};$('pool').onchange=draw;$('q').oninput=draw;window.onhashchange=()=>{const id=location.hash.slice(1);if(xs.some(x=>x.id===id)){chosen=id;$('zone').value='';controls();$('q').value='';draw()}};controls();draw();
"""
    payload=json.dumps({"biomes":bio,"pools":pools,"zones":P['zones'],"sites":P['site_contract']},ensure_ascii=False,separators=(',',':')).replace('<','\\u003c')
    (HERE/'index.html').write_text(seed+'<script>const F='+payload+';\n'+js+'</script></html>\n',encoding='utf-8')
if __name__=='__main__':main()
