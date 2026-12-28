"""Portable SVG from saved/recomputed data. No chart package and no decorative sample data."""
from html import escape
from math import hypot

def figure(columns,heights,series):
    out=['<svg xmlns="http://www.w3.org/2000/svg" width="1000" height="372" viewBox="0 0 1000 372" role="img" aria-labelledby="title desc">',
         '<title id="title">Relief and the harvest/recovery experiment</title><desc id="desc">The left map shows bounded local elevation. The right chart tracks health and ashen area after the mine stops at minute 12.</desc>',
         '<rect width="1000" height="372" rx="16" fill="#172026"/>',
         '<g font-family="system-ui,sans-serif" fill="#e3eade">']
    def text(x,y,label,size=15,col=None,extra=''):
        out.append(f'<text x="{x}" y="{y}" font-size="{size}" fill="{col or "#e3eade"}" {extra}>{escape(label)}</text>')
    text(30,35,"01   LOCAL RELIEF",16,"#8dd2bf");text(395,35,"02   MINE → REST",16,"#8dd2bf")
    text(30,63,"Same bed. A maximum two-block cut or fill.")
    text(395,63,"Mine for 12 loaded minutes, then stop.")
    colors={14:"#245966",15:"#4b8d8c",16:"#9fbfa7",17:"#edd592",18:"#ffb57d"}
    for (x,z),y in sorted(heights.items()):
        u=150+x*3.9;v=202+z*3.9
        out.append(f'<rect x="{u:.1f}" y="{v:.1f}" width="14" height="14" rx="2" fill="{colors[y]}"><title>x={x}, z={z}: native {columns[x,z]}; projected {y}</title></rect>')
    text(32,336,"Δ blocks:",14)
    for i,n in enumerate(range(14,19)):
        x=114+i*42;out.append(f'<rect x="{x}" y="323" width="14" height="14" fill="{colors[n]}"/>');text(x+17,335,f"{n-16:+}",11)
    x1,y1=404,283;cw,ch=545,170
    xp=lambda t:x1+cw*t/60
    yp=lambda v:y1-ch*v
    for pct in (0,.25,.5,.75,1):
        y=yp(pct);out.append(f'<path d="M{x1} {y}h{cw}" stroke="#354449" stroke-width="1"/>');text(x1-7,y+4,str(int(pct*100)),10,"#a6b8b4",'text-anchor="end"')
    for t in range(0,61,10):text(xp(t)-6,y1+18,str(t),11,"#a6b8b4")
    x=xp(12);out.append(f'<path d="M{x} {yp(1)}V{y1}" stroke="#b8b2ab" stroke-dasharray="3 4"/>')
    text(x+5,yp(1)+13,"stop",11,"#ecddcb")
    for index,c,divisor,initial in [(2,"#72d5b7",1.,1.),(3,"#e2aa77",256.,0.)]:
        pts=[f"{xp(0):.1f},{yp(initial):.1f}"]+[f"{xp(r[1]):.1f},{yp(r[index]/divisor):.1f}" for r in series if r[0]=='recover' and r[1]<=60]
        out.append(f'<polyline fill="none" stroke="{c}" stroke-width="3" points="{" ".join(pts)}"/>')
    text(405,336,"Health",15,"#72d5b7");text(485,336,"Ash / sealed area",15,"#e2aa77");text(775,336,"Time: loaded minutes",13,"#a6b8b4")
    out.extend(['</g></svg>',''])
    return '\n'.join(out)
