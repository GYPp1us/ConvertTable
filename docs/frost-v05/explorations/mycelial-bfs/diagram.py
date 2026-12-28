"""Generate the README's scientific figure directly from real 3D reachability, z=0 slice."""
import sys
from pathlib import Path
from wave import Engine,World
from aperture import diagnose

def diagram():
    size=5; nx,ny=43,27
    out=['<svg xmlns="http://www.w3.org/2000/svg" width="936" height="227" viewBox="0 0 936 227" role="img" aria-labelledby="title desc">','<title id="title">Three independent waves in a glass room</title><desc id="desc">Computed z=0 slices of four three-dimensional simulations: sealed, leak, later leak, and two cores.</desc>',
         '<rect width="100%" height="100%" fill="#101d24"/><g font-family="system-ui,sans-serif" fill="#e4eee9">']
    scenes=[('Sealed',True,100,False),('One block open',False,47,False),
            ('Same hole, later',False,82,False),('Two roots',False,78,True)]
    for panel,(title,sealed,ticks,two) in enumerate(scenes):
        w=World();wallx=7;gap=(7,0,0);w.box((-10,-7,-7),(wallx,7,7),[] if sealed else [gap])
        roots={1:(-4,0,0)}
        if two:roots[2]=(15,0,0)
        e=Engine('section',w,roots);e.run(ticks)
        bx=12+panel*232;by=49
        out.append(f'<text x="{bx}" y="25" font-size="15">{title}</text><text x="{bx}" y="41" fill="#a8bac3" font-size="11">logical tick {ticks} · z=0</text>')
        for py in range(ny):
            colors=[]
            for px in range(nx):
                p=(px-21,13-py,0);color='#20323b'
                for ring,tint in enumerate(('#a6cbb4','#5b9b87','#216658')):
                    c=e.members(ring,p)
                    if c:color=tint if c==1 else ('#c9bcd5','#a88aaf','#7c5b8a')[ring]
                if w.wall(p):color='#e7eee7'
                if p in roots.values():color='#ffcd5a'
                colors.append(color)
            from itertools import groupby
            offset=0
            for col,run in groupby(colors):
                width=sum(1 for _ in run)*size
                out.append(f'<rect x="{bx+offset}" y="{by+py*size}" width="{width}" height="5" fill="{col}"/>')
                offset+=width
        if not sealed:
            x=bx+(gap[0]+21)*size;y=by+(13-gap[1])*size
            out.append(f'<rect x="{x-1}" y="{y-1}" width="7" height="7" rx="1" fill="none" stroke="#ff715d" stroke-width="2"/>')
    out.append('<text x="12" y="205" font-size="12" fill="#c9d8d7">Pale → dark: outer ID / middle substitution / inner terrain permission. White: glass. Amber: root. Red outline: aperture. Purple: competing root.</text></g></svg>')
    return ''.join(out)
if __name__=='__main__':Path(sys.argv[1]).write_text(diagram())
