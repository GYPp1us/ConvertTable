"""Editable, grouped cuboids in Java block coordinates (+Y up, north = -Z)."""
from dataclasses import dataclass,field
from itertools import pairwise

@dataclass
class Box:
    xyz: tuple
    material: str
    group: str
    faces: dict=field(default_factory=dict)
@dataclass
class Sculpture:
    boxes: list=field(default_factory=list)
    group: str="stonework"
    def box(self,x0,y0,z0,x1,y1,z1,m,**faces):
        assert x0<x1 and y0<y1 and z0<z1
        if y0<16<y1:
            self.box(x0,y0,z0,x1,16,z1,m,**faces)
            self.box(x0,16,z0,x1,y1,z1,m,**faces)
            return
        self.boxes.append(Box((x0,y0,z0,x1,y1,z1),m,self.group,faces))
    def oct(self,x,z,size,y0,y1,m,cut=2,**faces):
        # Pixel-clipped corners, visible from all four directions. No overlapping strips.
        for dz in range(size):
            trim=max(0,cut-min(dz,size-1-dz))
            self.box(x+trim,y0,z+dz,x+size-trim,y1,z+dz+1,m,**faces)
    def ring(self,x,z,size,y0,y1,m,cut=2):
        for dz in range(size):
            for dx in range(size):
                def inside(a,b):
                    return 0<=a<size and 0<=b<size and min(a,size-1-a)+min(b,size-1-b)>=cut
                if inside(dx,dz) and not all(inside(dx+i,dz+j) for i,j in ((0,1),(0,-1),(1,0),(-1,0))):
                    self.box(x+dx,y0,z+dz,x+dx+1,y1,z+dz+1,m)
    def loop(self,points,m):
        seen=set()
        for start,end in pairwise([*points,points[0]]):
            n=max(abs(a-b) for a,b in zip(start,end))
            for i in range(n+1):
                key=tuple(round(a+(b-a)*i/max(n,1)) for a,b in zip(start,end))
                if i and prev!=key:
                    # Orthogonal treads keep a diagonal wire physically continuous.
                    walk=list(prev)
                    for axis in sorted(range(3),key=lambda q:abs(end[q]-start[q]),reverse=True):
                        step=key[axis]-walk[axis]
                        if step:
                            walk[axis]+=step
                            q=tuple(walk)
                            if q not in seen:
                                seen.add(q);x,y,z=q;self.box(x,y,z,x+1,y+1,z+1,m)
                if key not in seen:
                    seen.add(key);x,y,z=key;self.box(x,y,z,x+1,y+1,z+1,m)
                prev=key

def limen(phase):
    s=Sculpture();b=s.box
    s.oct(0,0,16,0,2,"shale",2);s.oct(1,1,14,2,5,"shale",2)
    # The warm old metal is exposed only at the break between two stone courses.
    s.oct(1,1,14,5,6,"bronze",2);s.oct(0,0,16,6,9,"shale",2)
    s.oct(1,1,14,9,10,"chalk",2); s.oct(0,0,16,10,12,"chalk",2)
    s.group="recesses"
    for x in (2,10):
        # Dark stone sits a pixel below the surrounding lip, physically recessed.
        b(x,11,5,x+4,12,11,"socket");b(x-1,12,4,x+5,13,5,"chalk");b(x-1,12,11,x+5,13,12,"chalk")
        b(x-1,12,5,x,13,11,"chalk");b(x+4,12,5,x+5,13,11,"chalk")
    s.group="silver_seal"
    b(7,12,6,9,13,10,"bronze");b(6,12,7,10,13,9,"bronze")
    b(7,13,6,9,14,10,"silver",up="seal_"+phase);b(6,13,7,10,14,9,"silver",up="seal_"+phase)
    s.group="weather_ears"
    for x in (1,13):
        for z in (1,13):
            b(x,8,z,x+2,12,z+2,"bronze")
            b(x,10,z,x+2,13,z+2,"verdigris")
            cx=x+(1 if x<8 else 0);cz=z+(1 if z<8 else 0)
            b(cx,12,cz,cx+1,14,cz+1,"silver")
    # Weathered bell loops sit just below the four ledge corners rather than standing
    # above it as four identical lights. Each has daylight through a real opening.
    for x in (1,12):
        for z in (0,15):
            b(x,7,z,x+1,10,z+1,"verdigris");b(x+2,7,z,x+3,10,z+1,"verdigris")
            b(x,6,z,x+3,7,z+1,"bronze");b(x+1,5,z,x+2,6,z+1,"silver")
    for z in (1,14):
        b(4,3,z,7,4,z+1,"shale");b(9,3,z,12,4,z+1,"shale")
    # A cut brass clasp marks the front, unlike the back.
    b(5,7,0,11,10,1,"bronze");b(6,8,0,10,9,1,"socket" if phase=="quiet" else "ice");b(7,9,0,9,10,1,"bronze")
    return s

def origo(phase,climate="cold"):
    s=Sculpture();b=s.box
    s.oct(0,0,16,0,2,"shale",2);s.oct(1,1,14,2,3,"bronze",2);s.oct(2,2,12,3,4,"shale",2)
    s.oct(4,4,8,4,5,"verdigris",2);s.oct(5,5,6,5,6,"shale",1)
    for x in (1,13):
        for z in (1,13):
            b(x,2,z,x+2,7,z+2,"shale");b(x,7,z,x+2,8,z+2,"verdigris")
            # Gimbal sockets step inward above the four half-height buttresses.
            xx=x+(1 if x<8 else 0);zz=z+(1 if z<8 else 0)
            b(xx,8,z,xx+1,10,z+2,"shale");b(x,8,zz,x+2,10,zz+1,"shale")
            b(xx,10,zz,xx+1,11,zz+1,"bronze");b(xx,11,zz,xx+1,12,zz+1,"silver")
    s.group="outer_ring"
    # 1-texel wire; anchors leave empty silhouette, no fictitious translucent cage.
    lift={"idle":2,"expanding":0,"stable":1,"withering":-3}[phase]
    plan=[(4,4),(7,3),(10,3),(13,6),(13,9),(10,12),(7,13),(4,12),(2,9),(2,7)]
    s.loop([(x,9+round(lift*(x-7)/5),z) for x,z in plan],"verdigris" if phase=="withering" else "bronze")
    s.group="meridian"
    curve=[(7,3),(10,4),(12,7),(12,10),(10,13),(8,15),(6,15),(4,13),(3,10),(3,7),(5,4)]
    if phase=="stable":curve=[(x,round(3+(y-3)*.68)) for x,y in curve]
    s.loop([(x,y,7+(round((y-8)*.35) if phase=="withering" else round((x-7)*.35))) for x,y in curve],"bronze" if phase=="withering" else "silver")
    s.group="crystal"
    crystal={"idle":"ice_low","expanding":{"cold":"ice","temperate":"green_ice","hot":"amber_ice"}[climate],"stable":"steady_ice","withering":"cinder_ice"}[phase]
    # A 4 x 6 x 4 suspended faceted crystal. Endcaps and facets have different areas.
    b(7.5,6,7.5,8.5,6.5,8.5,crystal);b(7,6.5,7,9,7.5,9,crystal)
    b(6.5,7.5,6.5,9.5,8,9.5,crystal);s.oct(6,6,4,8,10,crystal,1)
    b(6.5,10,6.5,9.5,10.5,9.5,crystal);b(7,10.5,7,9,11.5,9,crystal);b(7.5,11.5,7.5,8.5,12,8.5,crystal)
    s.group="crown"
    if phase=="stable":
        b(5.5,14,13,11.5,16,14,"silver");b(6.5,14.5,12.5,10.5,15.5,13,"indigo");b(7.5,14.5,12,9.5,15.5,12.5,"steady_ice")
    elif phase=="withering":
        b(4,3,8,6,4,10,"ash");b(5,4,8,6,5,9,"lith_1")
    return s

def litura(variant):
    s=Sculpture();s.box(0,0,0,16,16,16,"lith_"+str(variant),north="lith_"+str((variant+1)%4),south="lith_"+str((variant+2)%4),east="lith_"+str((variant+3)%4))
    return s

def plate(kind,phase):
    s=Sculpture();b=s.box
    m="chalk" if kind=="sun" else "shale"
    s.oct(1,1,14,0,1,"shale",3);s.oct(1,1,14,1,2,"bronze" if kind=="sun" else "indigo",3)
    s.oct(1,1,14,2,3,m,3,up=kind+"_"+phase)
    if kind=="sun":
        for x,z in [(3,3),(12,3),(3,12),(12,12)]:
            b(x,2,z,x+1,3,z+1,"bronze")
        # A tiny rivet indexes the eastern tip of the device.
        b(13,2,7,15,3,9,"gold_lit" if phase=="on" else "verdigris")
    elif phase=="frozen":
        # Stone rim interrupted by short, pale static frost fingers. Same hit envelope.
        for x,z,w,d in [(5,1,4,1),(10,13,2,1),(2,5,1,3),(13,8,1,4),(4,12,1,1)]:
            b(x,2,z,x+w,3,z+d,"steady_ice")
    return s

def vallum(phase):
    s=Sculpture();b=s.box
    s.oct(1,1,14,0,2,"shale",2);s.oct(2,2,12,2,4,"chalk",2)
    s.oct(3,3,10,4,13,"ridge_wall",1)
    s.oct(2,2,12,4,6,"verdigris",1);s.oct(2,2,12,12,14,"bronze",1)
    s.oct(1,1,14,14,15,"shale",2);s.oct(2,2,12,15,16,"chalk",2)
    s.group="relief"
    # Four carved mountain profiles. Real steps cast their own one-pixel shadows.
    heights=[0,1,2,4,5,3,2,3,2,0]
    for i,h in enumerate(heights):
        if not h:continue
        for face in range(4):
            if face==0: coords=(3+i,6,2,4+i,6+h,3)
            if face==1: coords=(12-i,6,13,13-i,6+h,14)
            if face==2: coords=(2,6,12-i,3,6+h,13-i)
            if face==3: coords=(13,6,3+i,14,6+h,4+i)
            b(*coords,"chalk")
    s.group="keystone"
    for x,z in [(7,2),(7,13),(2,7),(13,7)]:
        b(x,10,z,x+1,12,z+1,"ice" if phase=="active" else "verdigris")
    s.oct(6,6,4,15,16,"shale",1);b(7,15,7,9,16,9,"steady_ice" if phase=="active" else "verdigris")
    return s

def venatus(phase,sample=False):
    s=Sculpture();b=s.box
    s.oct(1,1,14,0,2,"shale",2);s.oct(2,2,12,2,3,"bronze",1);s.oct(2,2,12,3,5,"shale",1)
    s.group="sample_window"
    for x in (2,11):
        for z in (3,11):
            b(x,5,z,x+3,13,z+2,"shale");b(x,5,z,x+3,6,z+2,"verdigris");b(x,11,z,x+3,12,z+2,"bronze")
    # Front is truly open, a clear 6x6 view backed by a recessed wall and tray.
    b(4,5,11,12,12,13,"shale");b(5,5,5,11,6,11,"silver");b(5,9,12,11,10,13,"bronze")
    b(4,12,2,12,13,4,"bronze");b(2,12,4,4,13,12,"bronze");b(12,12,4,14,13,12,"bronze")
    s.oct(2,2,12,13,14,"shale",2);s.oct(3,3,10,14,15,"bronze",2);s.oct(4,4,8,15,16,"shale",2)
    s.group="prism"
    tint={"idle":"ice_low","working":"ice","paused":"amber_ice"}[phase]
    b(7,16,7,9,17,9,"verdigris");b(6,17,7,10,18,9,tint);b(7,17,6,9,19,10,tint);b(7,18,7,10,19,9,tint);b(7,19,7,9,20,9,tint)
    s.group="claws"
    for x,z in [(5,7),(10,8),(8,10),(7,5)]:
        b(x,15,z,x+1,17,z+1,"bronze")
    s.group="tell_tales"
    if phase=="working":
        b(4,7,3,5,9,4,"gold_lit");b(11,7,3,12,9,4,"bronze")
        if sample:
            s.group="sample_berry"
            b(6,6,5,8,8,7,"cinder_ice");b(8,6,6,10,8,8,"cinder_ice");b(7,7,5.5,9,9,7.5,"cinder_ice");b(7.5,9,6.5,8.5,10,7.5,"verdigris");b(8,9,6.5,10,10,7.5,"verdigris")
    elif phase=="paused":
        b(5,9,3,7,10,4,"verdigris");b(9,9,3,11,10,4,"verdigris")
        if sample:
            s.group="sample_berry"
            b(6,6,5,8,8,7,"cinder_ice");b(8,6,6,10,8,8,"cinder_ice");b(7,7,5.5,9,9,7.5,"cinder_ice");b(7.5,9,6.5,8.5,10,7.5,"verdigris");b(8,9,6.5,10,10,7.5,"verdigris")
    return s

def arcanum():
    s=Sculpture();b=s.box
    # No metal book plate. Split margins stagger the vellum at its loose corners.
    b(2,0,2,14,.5,14,"vellum_edge")
    b(3,0,1,13,.5,2,"vellum_edge");b(3,0,14,13,.5,15,"vellum_edge")
    b(2,.5,2,14,1,14,"vellum",up="star_chart")
    b(3,.5,1,13,1,2,"vellum",up="star_chart");b(3,.5,14,13,1,15,"vellum",up="star_chart")
    b(3,1,1,6,1.5,2,"vellum",up="star_chart");b(10,1,14,13,1.5,15,"vellum",up="star_chart")
    b(2,1,1,3,1.5,15,"vellum",up="star_chart");b(13,1,1,14,1.5,15,"vellum",up="star_chart")
    b(7,1,2,8,1.5,14,"vellum",up="star_chart");b(8,1,2,9,1.5,14,"vellum",up="star_chart")
    s.group="paperweights"
    for x in (2,12):
        for z in (1,13):
            b(x,1,z,x+2,1.5,z+2,"bronze");b(x+.5,1.5,z+.5,x+1.5,2,z+1.5,"verdigris")
    return s

def catalog():
    def stage(prefix,names,fn):return {n:fn(n) for n in names}
    return {
        "limen_buvega":stage("limen",["quiet","ready"],limen),
        "origo_bjorda":{"idle":origo("idle"),**{"expanding_"+k:origo("expanding",k) for k in ("cold","temperate","hot")},"stable":origo("stable"),"withering":origo("withering")},
        "litura_andasa":{str(k):litura(k) for k in range(4)},
        "lux_liosa":stage("lux",["off","on"],lambda p:plate("sun",p)),
        "recessus_flota":stage("recessus",["off","slow","frozen"],lambda p:plate("tide",p)),
        "vallum_herma":stage("vallum",["inactive","active"],vallum),
        "venatus_vidima":stage("venatus",["idle","working","paused"],venatus),
        "arcanum_valama":{"open":arcanum()},
    }
