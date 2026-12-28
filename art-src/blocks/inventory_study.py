"""1:1 equipment-slot study; no game registrations or GUI textures are overridden."""
import argparse,io,itertools,json,math,zipfile
from pathlib import Path
import numpy as np
from PIL import Image,ImageDraw,ImageFont
REP=[("limen_buvega","quiet"),("origo_bjorda","stable"),("litura_andasa","0"),("lux_liosa","on"),("recessus_flota","frozen"),("vallum_herma","active"),("venatus_vidima","working"),("arcanum_valama","open")]
def corners(f,lo,hi):
 x,y,z=lo;X,Y,Z=hi
 return {"north":[(X,Y,z),(x,Y,z),(x,y,z),(X,y,z)],"south":[(x,Y,Z),(X,Y,Z),(X,y,Z),(x,y,Z)],"east":[(X,Y,Z),(X,Y,z),(X,y,z),(X,y,Z)],"west":[(x,Y,z),(x,Y,Z),(x,y,Z),(x,y,z)],"up":[(x,Y,z),(X,Y,z),(X,Y,Z),(x,Y,Z)],"down":[(x,y,Z),(X,y,Z),(X,y,z),(x,y,z)]}[f]
def sprite(model,assets,transform):
 d=json.loads(model.read_text());images={};zbuf=np.full((16,16),-100.);rgba=np.zeros((16,16,4),dtype='uint8')
 a,b,c=np.deg2rad(transform['rotation']); ca,sa,cb,sb=np.cos(a),np.sin(a),np.cos(b),np.sin(b)
 rot=np.array([[1,0,0],[0,ca,-sa],[0,sa,ca]])@np.array([[cb,0,sb],[0,1,0],[-sb,0,cb]])
 scale=np.array(transform['scale']);travel=np.array(transform['translation']);shade={"up":1,"down":.52,"north":.82,"south":.82,"west":.69,"east":.69}
 for e in d['elements']:
  for face,fd in e['faces'].items():
   name=fd['texture']
   while name.startswith('#'):name=d['textures'][name[1:]]
   if name not in images:
    path=assets/'textures'/(name.split(':')[-1]+'.png');images[name]=np.asarray(Image.open(path).convert('RGBA'))
   pts=np.array(corners(face,e['from'],e['to']));world=((pts-8)@rot.T)*scale+travel
   points=np.stack((8+world[:,0],8-world[:,1]),axis=1)
   # Local projection basis spans one textured planar quad.
   basis=np.stack((points[1]-points[0],points[3]-points[0]),axis=1)
   if abs(np.linalg.det(basis))<1e-6:continue
   start=np.maximum(np.floor(points.min(axis=0)).astype(int),[0,0]);end=np.minimum(np.ceil(points.max(axis=0)).astype(int),[16,16])
   if np.any(end<=start):continue
   u,v,U,V=fd['uv'];uv=[(u,v),(U,v),(U,V),(u,V)];t=fd.get('rotation',0)//90
   if t:uv=uv[-t:]+uv[:-t]
   uv=np.array(uv)
   inverse=np.linalg.inv(basis)
   for sy in range(start[1],end[1]):
    for sx in range(start[0],end[0]):
     i,j=inverse@(np.array([sx+.5,sy+.5])-points[0])
     if i<0 or j<0 or i>=1 or j>=1:continue
     z=world[0,2]+i*(world[1,2]-world[0,2])+j*(world[3,2]-world[0,2])
     if z<=zbuf[sy,sx]:continue
     u1,v1=np.clip(np.floor(uv[0]+i*(uv[1]-uv[0])+j*(uv[3]-uv[0])),0,15).astype(int)
     color=images[name][v1,u1]
     if not color[3]:continue
     rgba[sy,sx,:3]=np.rint(color[:3]*shade[face]).astype('uint8');rgba[sy,sx,3]=color[3];zbuf[sy,sx]=z
 return Image.fromarray(rgba)
def main(jar,root,base,out):
 A='src/main/resources/assets/convert_table';assets=root/A;old=base/A
 with zipfile.ZipFile(jar) as z:
  basegui=json.loads(z.read('assets/minecraft/models/block/block.json'))['display']['gui']
  hot=Image.open(io.BytesIO(z.read('assets/minecraft/textures/gui/sprites/hud/hotbar.png'))).convert('RGBA')
 assert hot.size==(182,22)
 for i,(id,k) in enumerate(REP):
  pic=sprite(assets/'models/block/frost'/id/(k+'.json'),assets,basegui);hot.alpha_composite(pic,(3+i*20,3))
 hot.alpha_composite(sprite(old/'models/block/black_gold.json',old,basegui),(3+8*20,3))
 out.mkdir(parents=True,exist_ok=True);hot.save(out/'hotbar-native-1x.png')
 bg=Image.new('RGB',(1736,480),'#e5e8e4');dr=ImageDraw.Draw(bg)
 font=lambda n:ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',n)
 dr.text((56,39),'Inventory scale',fill='#202b2a',font=font(48));dr.text((57,108),'Eight new forms, beside the existing black-gold conversion table.',fill='#344440',font=font(23))
 for xy,s in [((60,180),1),((60,244),8)]:
  im=hot.resize((182*s,22*s),Image.Resampling.NEAREST);bg.paste(im,xy,im)
 dr.text((276,175),'1:1',fill='#344440',font=font(20));dr.text((1555,318),'8×',fill='#344440',font=font(20));bg.save(out/'inventory-scale.png')
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--client-jar',type=Path,required=True);p.add_argument('--repo',type=Path,required=True);p.add_argument('--legacy-repo',type=Path);p.add_argument('--out',type=Path,required=True);a=p.parse_args()
 main(a.client_jar,a.repo,a.legacy_repo or a.repo,a.out)
