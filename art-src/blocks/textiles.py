"""Sixteen-pixel hand-patterned material tiles; all LabPBR channels share one source."""
from dataclasses import dataclass
from math import sqrt
from pathlib import Path
from PIL import Image, ImageDraw

@dataclass(frozen=True)
class Material:
    steps: tuple
    smooth: tuple
    metal: int
    pore: int
    glow: int = 0

def mat(colors, smooth, metal, pore, glow=0):
    return Material(tuple(tuple(bytes.fromhex(h)) for h in colors.split()), smooth, metal, pore, glow)

M = {
    "shale": mat("1e2228 252a31 2c3239 343a42 3c424a", (85,115),16,20),
    "chalk": mat("b9c3cd c2ccd6 cdd6dd d9dfe5 e4e8ec", (95,125),12,40),
    "bronze": mat("544636 65543c 796446 8a734e aa8f5e", (172,202),234,0),
    "verdigris": mat("476965 537771 618880 6e9c94 87afa3",(170,200),234,0),
    "silver": mat("8194a0 94a7b2 aabdc7 c4d0da d9e3e7",(177,210),237,0),
    "ice": mat("2b9eb3 3eafc2 52c4d5 65d4e2 7ce8f5",(220,240),24,0,88),
    "ice_low": mat("3b535d 475f6c 526e7b 61818b 78989c",(220,236),24,0,14),
    "green_ice": mat("3b8c82 44a295 59beae 74d4c0 8bdfd0",(220,240),24,0,85),
    "amber_ice": mat("996533 b07940 c69751 dcb56b eccb90",(220,240),24,0,85),
    "steady_ice": mat("6a9da7 87b6bd a5ced3 bddde0 d3e9e9",(220,240),24,0,86),
    "cinder_ice": mat("363033 483734 55403a 694638 80523c",(96,137),14,42,19),
    "indigo": mat("424a61 505e79 62748a 849daf 9fb4c0",(197,231),24,0,0),
    "indigo_lit": mat("536782 637c98 8098af 98b6cb b9d8e1",(220,240),24,0,63),
    "gold_lit": mat("90754b ab8e55 c6a56b d7b87d e2c994",(173,209),234,0,63),
    "ash": mat("1c1d21 23262a 2a2e33 33383e 3b4248",(25,40),4,180),
    "ember": mat("382b29 49302b 59382b 6b3c25 7a4224",(26,39),4,168,34),
    # Dry ochre and soot are reserved for the parchment; reflective verdigris is separate.
    "vellum": mat("938063 ad9976 c2ae85 d1bf98 e1d2ab",(63,93),12,68),
    "ink": mat("534a40 655948 786850 837359 928267",(58,75),12,67),
}
# Designed clusters: short broken bedding planes, mineral veins, burnished streaks.
BEDS=[(0,2,3),(4,1,3),(9,4,4),(13,3,3),(2,7,5),(8,6,2),(11,10,4),(0,12,3),(4,11,2),(6,15,4),(14,14,1)]
LENSES=[(1,5,3),(3,4,2),(8,1,3),(10,0,2),(13,7,2),(14,6,2),(4,11,3),(5,10,2),(8,15,3),(11,14,2)]
PATINA=[(1,3,3),(2,4,3),(2,5,1),(12,1,2),(9,10,3),(10,11,3),(10,12,1),(3,14,2)]
JEWEL=[(1,0,4),(2,3,3),(3,6,4),(4,8,4),(8,0,4),(9,4,4),(10,8,4),(11,12,4),(14,1,3)]
# Each texel is material, shade 0..4, relief; shapes are edited as pixels, not noise.
class Tile:
    def __init__(self, base, grade=2):
        self.pix=[[(base,grade,0) for x in range(16)] for y in range(16)]
    def put(self,x,y,m,k,h=0):
        if 0<=x<16 and 0<=y<16: self.pix[y][x]=(m,k,h)
    def line(self,pts,m,k,h=0):
        mask=Image.new("1",(16,16)); ImageDraw.Draw(mask).line(pts,fill=1)
        for y in range(16):
            for x in range(16):
                if mask.getpixel((x,y)): self.put(x,y,m,k,h)
    def clusters(self,coords,m,k,h=0,delta=(0,0),vertical=False):
        for x,y,n in coords:
            for i in range(n):
                xx,yy=(x,y+i) if vertical else (x+i,y)
                self.put((xx+delta[0])%16,(yy+delta[1])%16,m,k,h)
    def images(self):
        color=Image.new('RGB',(16,16)); spec=Image.new('RGBA',(16,16)); normal=Image.new('RGBA',(16,16))
        for y in range(16):
            for x in range(16):
                name,k,h=self.pix[y][x]; m=M[name]
                color.putpixel((x,y),m.steps[k]); sm=round(m.smooth[0]+(m.smooth[1]-m.smooth[0])*k/4)
                glow=min(140,max(0,m.glow+((k-2)*3 if m.glow else 0)))
                spec.putpixel((x,y),(sm,m.metal,m.pore,glow))
                def z(dx,dy):
                    _,grade,relief=self.pix[(y+dy)%16][(x+dx)%16]
                    return 7*relief+2*grade
                nx=(z(-1,0)-z(1,0))*.009; ny=(z(0,-1)-z(0,1))*.009
                s=sqrt(1+nx*nx+ny*ny)
                normal.putpixel((x,y),(round(127.5+127.5*nx/s),round(127.5+127.5*ny/s),max(0,251+min(h,0)*12),max(0,min(255,238+z(0,0)))))
        return color, normal, spec

def plain(name):
    t=Tile(name)
    if name in ("shale","ash"):
        t.clusters(BEDS,name,1,-1); t.clusters(BEDS,name,3,0,(2,-1));t.clusters([(0,2,2),(10,10,2),(6,15,3)],name,0,-1)
    elif name=="chalk":
        t.clusters(LENSES,name,1,-1); t.clusters(LENSES,name,3,1,(0,-1));t.clusters([(3,4,2),(11,14,2)],name,0,-1);t.clusters([(2,2,2),(9,7,3)],name,4)
    elif name=="vellum":
        t.clusters(BEDS,name,3);t.clusters([(1,1,2),(4,10,1),(10,7,2),(14,14,2)],name,1)
    elif "ice" in name or "indigo" in name:
        t.clusters(JEWEL,name,3,1,vertical=True);t.clusters(JEWEL,name,1,-1,delta=(3,2),vertical=True)
        t.clusters([(2,1,3),(10,6,2),(14,12,2)],name,4,1,vertical=True)
    else:
        t.clusters(BEDS,name,3); t.clusters(BEDS,name,1,-1,(3,2));t.clusters([(2,4,3),(7,12,2)],name,4,1)
        if name=="bronze":
            t.clusters(PATINA,"verdigris",1,0);t.clusters([(2,4,2),(10,11,2)],"verdigris",3,0)
    return t
def line(t,pts,mat,grade=3,relief=-1):t.line(pts,mat,grade,relief)
def tiles():
    out={name:plain(name) for name in M if name not in ("ember","ink","indigo_lit")}
    # Honed receiving surfaces and weather markers are not globally emissive.
    q=plain("shale")
    for x in (2,6,11):
        line(q,[(x,4),(x,10)],"shale",0,-2);line(q,[(x+1,5),(x+1,10)],"shale",3)
    out["socket"]=q
    t=plain("shale")
    for p in [[(2,10),(4,8),(5,8),(7,6),(8,6)],[(8,6),(11,9),(13,7)],[(3,12),(5,10),(7,10)]]:
        line(t,p,"shale",0,-2)
    out["ridge_wall"]=t
    t=plain("vellum");t.clusters(BEDS,"ink",4,-1);out["vellum_edge"]=t
    for state in ("quiet","ready"):
        t=plain("silver")
        line(t,[(6,8),(8,6),(10,8),(8,10),(6,8)],"shale",2,-2)
        t.put(8,8,"ice" if state=="ready" else "verdigris",3,0);out["seal_"+state]=t
    for state in ("off","on"):
        t=plain("chalk")
        warmth="gold_lit" if state=="on" else "bronze"
        # One asymmetric rising-sun device, not a border of neon.
        for p in [[(4,10),(6,8),(7,8),(9,6),(11,6)],[(5,12),(7,10),(9,10)],[(6,5),(7,6)],[(9,3),(9,4)],[(11,4),(10,5)]]:
            line(t,p,"bronze" if state=="on" else warmth,1,0);line(t,p,warmth,1,0)
        out["sun_"+state]=t
    for state in ("off","slow","frozen"):
        t=plain("shale");m="indigo" if state=="off" else "indigo_lit"
        for p in [[(4,5),(7,8),(4,11)],[(8,5),(11,8),(8,11)]]:line(t,p,m,1 if state=="off" else 3,0)
        if state=="frozen":
            for p in [[(11,5),(12,5)],[(11,11),(12,11)],[(12,6),(12,10)]]:line(t,p,"steady_ice",3)
        out["tide_"+state]=t
    # Four non-equivalent fracture topologies, with very sparse cooling seams.
    fissures=[
        ([(0,5),(3,5),(6,8),(9,8),(10,9),(14,9)],[(6,8),(6,11),(8,13)],[(5,7),(6,8),(7,8),(8,8)]),
        ([(3,0),(3,3),(5,5),(5,8),(2,11),(2,15)],[(5,6),(8,6),(10,4)],[(5,5),(5,6),(5,7)]),
        ([(0,11),(3,11),(6,8),(9,8),(13,4),(15,4)],[(8,8),(10,10),(13,10)],[(8,8),(9,8),(10,7),(11,6)]),
        ([(10,0),(9,1),(9,4),(6,7),(6,11),(4,13),(4,15)],[(6,8),(4,8),(2,6)],[(6,7),(6,8),(6,9)])]
    for i,(path,branch,hot) in enumerate(fissures):
        t=plain("ash");t.clusters(LENSES,"ash",3,0,(i*3,i*2));line(t,path,"ash",0,-2);line(t,branch,"ash",0,-2)
        for j,(x,y) in enumerate(hot):t.put(x,y,"ember",1+(j+1)%4,-2)
        for x,y in [path[1],branch[-1]]:t.put(x+1,y+1,"ash",4,1)
        out["lith_"+str(i)]=t
    t=plain("vellum")
    # Paired small star charts; torn/bound margins and intentional breathing room.
    line(t,[(3,4),(5,7),(4,10),(6,11),(9,8),(11,5),(12,8),(11,10)],"ink",1)
    for x,y in [(3,4),(5,7),(4,10),(9,8),(11,5),(11,10)]:t.put(x,y,"ink",0,-1)
    for x,y,n in [(4,11,2),(10,11,3),(10,12,2),(4,3,2)]:
        line(t,[(x,y),(x+n-1,y)],"ink",4)
    out["star_chart"]=t
    return out

def write(root):
    root.mkdir(parents=True,exist_ok=True)
    for name,t in tiles().items():
        for suffix,img in zip(("", "_n","_s"),t.images()):img.save(root/(name+suffix+".png"),compress_level=9)
