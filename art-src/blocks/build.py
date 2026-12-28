"""Deterministic source → grouped Blockbench projects and exterior-only Java models."""
import argparse, base64, json, uuid
from pathlib import Path
import numpy as np
from forms import catalog
from textiles import write as write_tiles

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[1]
ASSETS=ROOT/'src/main/resources/assets/convert_table'
TEXTURES=ASSETS/'textures/block/frost'
MODELS=ASSETS/'models/block/frost'
STATES=ASSETS/'blockstates/frost'
SOURCES=HERE/'sources'
NS="convert_table:block/frost/"
FACES=("west","east","down","up","north","south")
AXES={"west":(0,-1),"east":(0,1),"down":(1,-1),"up":(1,1),"north":(2,-1),"south":(2,1)}
def dump(path,data,pretty=False):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(data,ensure_ascii=False,indent=2 if pretty else None,separators=None if pretty else (",",":"))+"\n")
def world_uv(face,lo,hi):
    x,y,z=lo;X,Y,Z=hi
    uv={"down":[x,16-Z,X,16-z],"up":[x,z,X,Z],
        "north":[16-X,16-Y,16-x,16-y],"south":[x,16-Y,X,16-y],
        "west":[z,16-Y,Z,16-y],"east":[16-Z,16-Y,16-z,16-y]}[face]
    # All dimensions at most one tile. Seams crossing Y=16 are split by geometry.
    for i in (0,1):
        if uv[i]<0 or uv[i]>=16:
            k=16*(uv[i]//16);uv[i]-=k;uv[i+2]-=k
    return uv
def identifier(project,part):
    return str(uuid.uuid5(uuid.NAMESPACE_URL,"convert-table:frost/"+project+"/"+str(part)))
def resources(forms):
    return sorted({m for b in forms for m in (b.material,*b.faces.values())})
def bb(name,boxes):
    materials=resources(boxes)
    textures=[]
    for idx,m in enumerate(materials):
        data=(TEXTURES/(m+".png")).read_bytes()
        textures.append(dict(name=m+".png",id=str(idx),uuid=identifier(name,"texture/"+m),width=16,height=16,
                             uv_width=16,uv_height=16,namespace="convert_table",folder="block/frost",
                             mode="bitmap",visible=True,saved=True,source="data:image/png;base64,"+base64.b64encode(data).decode()))
    elements=[];groups={}
    for i,b in enumerate(boxes):
        key=identifier(name,i);lo,hi=list(b.xyz[:3]),list(b.xyz[3:])
        elements.append({"name":b.group+"."+str(i+1),"box_uv":False,"type":"cube","uuid":key,"from":lo,"to":hi,"origin":[8,8,8],
                         "faces":{f:{"uv":world_uv(f,lo,hi),"texture":materials.index(b.faces.get(f,b.material))} for f in FACES}})
        groups.setdefault(b.group,[]).append(key)
    out=[]
    for group,kids in groups.items():
        out.append({"name":group,"origin":[8,8,8],"color":0,"uuid":identifier(name,"group/"+group),"children":kids,"isOpen":False})
    return {"meta":{"format_version":"4.10","model_format":"java_block","box_uv":False},"name":name,
            "resolution":{"width":16,"height":16},"elements":elements,"outliner":out,"textures":textures}

def greedy(mask):
    """Merge identical face pixels into rectangles in lexicographic order."""
    mask=mask.copy()
    for a,b in np.ndindex(mask.shape):
        value=mask[a,b]
        if not value:continue
        end=b+1
        while end<mask.shape[1] and mask[a,end]==value:end+=1
        stop=a+1
        while stop<mask.shape[0] and np.all(mask[stop,b:end]==value):stop+=1
        mask[a:stop,b:end]=0
        yield a,b,stop,end,value

def native(boxes, bounds_cull=True):
    grid=np.zeros((32,40,32),dtype=np.int16)
    for i,b in enumerate(boxes,1):
        x,y,z,X,Y,Z=(int(c*2) for c in b.xyz)
        assert all(float(c*2).is_integer() for c in b.xyz)
        grid[x:X,y:Y,z:Z]=i
    materials=resources(boxes);palette={m:i+1 for i,m in enumerate(materials)}
    elements=[]
    for f in FACES:
        axis,sgn=AXES[f]; rest=[a for a in range(3) if a!=axis];g=np.moveaxis(grid,axis,0)
        by_material=np.array([0,*[palette[b.faces.get(f,b.material)] for b in boxes]],dtype=np.int16)
        for idx,layer in enumerate(g):
            nei=idx+sgn
            surf=np.where(g[nei]==0,layer,0) if 0<=nei<len(g) else layer
            if not surf.any():continue
            p=(idx+(sgn>0))*.5
            for a,b,A,B,tag in greedy(by_material[surf]):
                lo=[0,0,0];hi=[0,0,0];lo[axis]=hi[axis]=p
                lo[rest[0]]=a*.5;hi[rest[0]]=A*.5;lo[rest[1]]=b*.5;hi[rest[1]]=B*.5
                # Large vertical faces crossing the top of the block must wrap cleanly
                # rather than sample a neighboring atlas sprite.
                intervals=[(lo,hi)]
                if axis!=1 and lo[1]<16<hi[1]:
                    a1=hi.copy();a1[1]=16;b1=lo.copy();b1[1]=16;intervals=[(lo,a1),(b1,hi)]
                for start,end in intervals:
                    tex=materials[int(tag)-1]
                    face={"uv":world_uv(f,start,end),"texture":"#"+tex}
                    if bounds_cull and ((sgn<0 and p==0) or (sgn>0 and p==16)):face["cullface"]=f
                    elements.append({"from":start,"to":end,"faces":{f:face}})
    slots={m:NS+m for m in materials};slots["particle"]="#"+boxes[0].material
    return {"parent":"minecraft:block/block","ambientocclusion":True,"textures":slots,"elements":elements}
def blockstate(name,modes):
    def ref(k,rot=0):
        v={"model":NS+name+"/"+k}
        if rot:v["y"]=rot
        return v
    D={}
    if name=="litura_andasa":
        D[""]=[dict(**ref(k,i*90),weight=1) for i,k in enumerate(modes)]
    elif name=="arcanum_valama":
        D={"facing="+f:ref("open",i*90) for i,f in enumerate(("north","east","south","west"))}
    elif name=="origo_bjorda":
        for m in modes:
            key=("phase=expanding,climate="+m.split('_',1)[1]) if m.startswith("expanding_") else "phase="+m
            D[key]=ref(m)
    elif name in ("lux_liosa","vallum_herma","limen_buvega"):
        prop={"lux_liosa":"active","vallum_herma":"active","limen_buvega":"ready"}[name]
        D={prop+"="+val:ref(k) for val,k in zip(("false","true"),modes)}
    elif name=="venatus_vidima":
        D={"phase="+k+",facing="+f:ref(k,i*90) for k in modes for i,f in enumerate(("north","east","south","west"))}
    else:
        D={"phase="+k:ref(k) for k in modes}
    return {"variants":D}
def build():
    write_tiles(TEXTURES)
    for name,modes in catalog().items():
        for k,sculpt in modes.items():
            stem=name+"_"+k
            dump(SOURCES/name/(k+".bbmodel"),bb(stem,sculpt.boxes))
            dump(MODELS/name/(k+".json"),native(sculpt.boxes))
            if name=="origo_bjorda":
                for group in ("body","outer_ring","meridian","crystal","crown"):
                    boxes=[b for b in sculpt.boxes if (b.group in ("stonework",) if group=="body" else b.group==group)]
                    if boxes:dump(MODELS/"parts"/name/k/(group+".json"),native(boxes,False))
        dump(STATES/(name+".json"),blockstate(name,modes),True)
if __name__=="__main__":build()
