"""Package a private, dependency-free viewer: actual computed masks, not artist mockups."""
import base64,html,json,re
from pathlib import Path
from wave import Engine,World
HERE=Path(__file__).resolve().parent
def frames():
    data={}
    for name,sealed,two in [('closed',True,False),('gap',False,False),('two',False,True)]:
        w=World();hole=(7,0,0);w.box((-10,-7,-7),hole[:1]+(7,7),[] if sealed else [hole])
        roots={1:(-4,0,0)}
        if two:roots[2]=(15,0,0)
        e=Engine('section',w,roots);log=[]
        for t in (10,20,35,50,65,80,100):
            e.run(t-e.tick);pixels=[]
            for y in range(13,-14,-1):
                for x in range(-21,22):
                    p=(x,y,0);col=0
                    for ring in range(3):
                        owner=e.members(ring,p)
                        if owner is not None:col=1+ring+3*(owner-1)
                    if w.wall(p):col=7
                    if p in roots.values():col=8
                    pixels.append(col)
            log.append({'t':t,'grid':base64.b64encode(bytes(pixels)).decode(),'counts':[r.count() for r in e.rings],
                        'beyond':[e.members(i,(8,0,0)) for i in range(3)]})
        data[name]=log
    return data
def tables():
    lines=(HERE/'RESULTS.md').read_text().splitlines();groups=[];cur=[]
    for ln in lines+['']:
        if ln.startswith('|'):
            if not ln.startswith('|---'):cur.append([html.escape(v.strip()) for v in ln.strip('|').split('|')])
        elif cur:
            head,*body=cur;groups.append('<div class="scroll"><table><thead><tr>'+''.join('<th>'+v+'</th>' for v in head)+'</tr></thead><tbody>'+''.join('<tr>'+''.join('<td>'+v+'</td>' for v in row)+'</tr>' for row in body)+'</tbody></table></div>');cur=[]
    return groups
def build():
    t=tables();s=(HERE/'viewer.template').read_text().replace('@@DATA@@',json.dumps(frames(),separators=(',',':')))
    for i,b in enumerate(t):s=s.replace('@@TABLE'+str(i)+'@@',b)
    (HERE/'delivery/index.html').write_text(s)
if __name__=='__main__':build()
