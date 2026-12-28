"""Measure projected negative silhouette around the actual stable slate.
The camera matches the shipped block proof: yaw 32°, elevation 27°, orthographic
scale 1.66, 520 square. Project the actual baked face extents, not labels or
manually chosen 2D regions. The three other states contain no crown.
"""
from pathlib import Path
import argparse,hashlib,json,math
import numpy as np
from PIL import Image,ImageDraw
from scipy.ndimage import distance_transform_edt,label
H=Path(__file__).resolve().parent;ROOT=H.parents[3]
def calculate(root):
    p=root/'src/main/resources/assets/convert_table/models/block/frost/parts/origo_bjorda/stable'
    def view(az,el,scale=1.66):
        az,el=map(math.radians,(az,el));back=np.array([math.sin(az)*math.cos(el),math.cos(az)*math.cos(el),math.sin(el)])
        right=np.cross([0,0,1],back);right/=np.linalg.norm(right);up=np.cross(back,right)
        def project(v):
            x,y,z=v;w=np.array([(x-8)/16,(8-z)/16,y/16-.5]);return (round(260+520/scale*(w@right)),round(260-520/scale*(w@up)))
        def hull(lo,hi):
            verts=sorted(set(project([x,y,z]) for x in (lo[0],hi[0]) for y in (lo[1],hi[1]) for z in (lo[2],hi[2])))
            def cross(o,a,b):return (a[0]-o[0])*(b[1]-o[1])-(a[1]-o[1])*(b[0]-o[0])
            lower=[];upper=[]
            for v in verts:
                while len(lower)>=2 and cross(lower[-2],lower[-1],v)<=0:lower.pop()
                lower.append(v)
            for v in verts[::-1]:
                while len(upper)>=2 and cross(upper[-2],upper[-1],v)<=0:upper.pop()
                upper.append(v)
            return lower[:-1]+upper[:-1]
        body=Image.new('1',(520,520));crown=Image.new('1',(520,520))
        for src in p.glob('*.json'):
            d=ImageDraw.Draw(crown if src.stem=='crown' else body)
            for e in json.loads(src.read_text())['elements']:
                polygon=hull(e['from'],e['to'])
                if len(polygon)>=3:d.polygon(polygon,fill=1)
        b,k=np.array(body),np.array(crown);separation=float(distance_transform_edt(~b)[k].min());return {'azimuth':math.degrees(az),'elevation':math.degrees(el),'overlap_pixels':int((b&k).sum()),'minimum_separation_px':round(separation,3),'crown_visible_pixels':int(k.sum())}
    first=view(32,27);second=view(12,25)
    # The visible reference views contain an actual clear background gap,
    # not merely a differently colored face on the ring.
    assert first['overlap_pixels']==0 and first['minimum_separation_px']>=8,first
    assert second['overlap_pixels']==0 and second['minimum_separation_px']>=4,second
    raw=root/'docs/frost-v05/reviews/art-assets/evidence/third-stable-day.png'
    alpha=np.array(Image.open(raw).convert('RGBA'))[:,:,3]>128;comps,n=label(alpha,np.ones((3,3)))
    blobs=[]
    for i in range(1,n+1):
        yy,xx=np.where(comps==i)
        if len(xx)>300:blobs.append((len(xx),int(yy.min()),i))
    assert len(blobs)==2,blobs
    top=min(blobs,key=lambda x:x[1]);distance=float(distance_transform_edt(~(alpha&(comps!=top[2])))[comps==top[2]].min())
    assert distance>=10,distance
    rendered={'actual_alpha_components':len(blobs),'crown_pixels':top[0],'real_render_background_gap_px':round(distance,3),'render_sha256':hashlib.sha256(raw.read_bytes()).hexdigest()}
    return {'rendered_silhouette':rendered,'views':[first,second],'actual_crown_model_sha256':hashlib.sha256((p/'crown.json').read_bytes()).hexdigest(),'unit':'520px native block render','not_a_subjective_score':True}
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--out',type=Path);a=p.parse_args();r=calculate(ROOT)
    if a.out:a.out.write_text(json.dumps(r,indent=2)+'\n')
    print(json.dumps(r,indent=2))
