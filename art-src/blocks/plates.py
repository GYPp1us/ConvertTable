"""Lay out unretouched transparent Cycles frames at native review resolution."""
import argparse,json
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont
REP={'limen_buvega':'ready','origo_bjorda':'expanding_cold','litura_andasa':'0','lux_liosa':'on','recessus_flota':'frozen','vallum_herma':'active','venatus_vidima':'working','arcanum_valama':'open'}
MODES={'limen_buvega':['quiet','ready'],'origo_bjorda':['idle','expanding_cold','stable','withering'],'litura_andasa':['0','1','2','3'],'lux_liosa':['off','on'],'recessus_flota':['off','slow','frozen'],'vallum_herma':['inactive','active'],'venatus_vidima':['idle','working','paused'],'arcanum_valama':['open']}
NAMES={'quiet':'Resting','ready':'Snow ready','idle':'Dormant','expanding_cold':'Expanding · glacial','stable':'Mature','withering':'Withering','0':'I','1':'II','2':'III','3':'IV','off':'Unlit','on':'Active','slow':'Slowing','frozen':'Frozen','inactive':'Resting','active':'Holding','working':'Harvesting','paused':'Paused','open':'Open','expanding_temperate':'Temperate','expanding_hot':'Warm'}
FONT=Path('/usr/share/fonts/truetype/dejavu')
def font(size,serif=False):return ImageFont.truetype(str(FONT/('DejaVuSerif.ttf' if serif else 'DejaVuSans.ttf')),size)
PAPER='#e5e8e4';DUST='#cbd1cc';DARK='#17272d';COLOR='#192c2a';DIM='#425551'
def label(dr,xy,t,n=23,ink=COLOR,serif=False):dr.text(xy,t,font=font(n,serif),fill=ink)
def place(canvas,image,box):
    x,y,w,h=box;im=Image.open(image).convert('RGBA');im.thumbnail((w,h),Image.Resampling.LANCZOS)
    canvas.paste(im,(round(x+(w-im.width)/2),round(y+(h-im.height)/2)),im)
def title(name):return ' '.join(w.capitalize() for w in name.split('_'))
def overview(raw,out,angle,heading,night):
    bg=DARK if night else PAPER;fg='#e8eeea' if night else COLOR;dim='#aec3c0' if night else DIM
    img=Image.new('RGB',(2280,1380),bg);d=ImageDraw.Draw(img)
    label(d,(72,42),heading,68,fg,True);label(d,(75,132),'Snow summit  /  ConvertTable',27,dim)
    d.line((75,194,2210,194),fill='#526765' if night else DUST,width=2)
    for i,(name,state) in enumerate(REP.items()):
        x=65+(i%4)*542;y=218+(i//4)*566
        place(img,raw/(name+'--'+state+'--'+angle+'.png'),(x,y,520,490));label(d,(x+40,y+491),title(name),30,fg,True)
    img.save(out/('collection-'+angle+'.png'),optimize=False)
def states(raw,out,name,keys,sub=None):
    cell=530;left=78;right=52;w=max(1310,len(keys)*cell+left+right);margin=(w-cell*len(keys))//2
    img=Image.new('RGB',(w,1400),PAPER);d=ImageDraw.Draw(img);label(d,(70,36),title(name),66,COLOR,True);label(d,(73,125),sub or 'Changing forms',27,DIM)
    for r,(v,bg,fg) in enumerate((('day',PAPER,COLOR),('night',DARK,'#e5ece9'))):
        y=184+r*605;d.rectangle((0,y,w,y+605),fill=bg);label(d,(32,y+19),'Day' if v=='day' else 'Night',21,fg)
        for i,k in enumerate(keys):
            x=margin+i*cell;place(img,raw/(name+'--'+k+'--'+v+'.png'),(x,y+43,cell,490));label(d,(x+49,y+533),NAMES[k],27,fg)
    img.save(out/('states-'+name+('-climates' if sub else '')+'.png'),optimize=False)
def rotations(raw,out):
    canvas=Image.new('RGB',(2230,1750),PAPER);d=ImageDraw.Draw(canvas);label(d,(70,35),'Holding direction',64,COLOR,True)
    names=['arcanum_valama','venatus_vidima','litura_andasa']
    for row,name in enumerate(names):
        y=142+row*530;label(d,(74,y+2),title(name),31,DIM,True)
        for i,k in enumerate(('north','east','south','west')):
            x=64+i*535;place(canvas,raw/('turn--'+name+'--'+k+'.png'),(x,y+35,505,425))
            label(d,(x+49,y+467),title(k) if row<2 else 'I II III IV'.split()[i],23,DIM)
    canvas.save(out/'facing-and-fracture.png')
def heritage(raw,out):
    img=Image.new('RGB',(1720,1792),PAPER);d=ImageDraw.Draw(img);label(d,(66,37),'Material kinship',68,COLOR,True)
    label(d,(70,129),'Origo Bjorda   /   Limen Buvega   /   Black-gold conversion table',27,DIM)
    for i,(v,bg,fg) in enumerate((('day',PAPER,COLOR),('night',DARK,'#e4eeea'))):
        y=191+i*799;d.rectangle([0,y,1720,y+799],fill=bg)
        place(img,raw/('three-works--study--'+v+'.png'),(45,y+24,1630,700));label(d,(72,y+735),'Day' if not i else 'Night',25,fg)
    img.save(out/'comparison-three-works.png')
def material_card(repo,out):
    td=repo/'src/main/resources/assets/convert_table/textures/block/frost'
    files=sorted(p for p in td.glob('*.png') if not p.stem.endswith(('_s','_n')))
    ncol=5;w=1780;h=230+((len(files)+ncol-1)//ncol)*170;im=Image.new('RGB',(w,h),PAPER);d=ImageDraw.Draw(im)
    label(d,(58,29),'Surface register',64,COLOR,True)
    label(d,(62,123),'Albedo    /    normal XY + AO    /    material channels    /    emission',25,DIM)
    for j,p in enumerate(files):
        x=60+(j%ncol)*335;y=208+(j//ncol)*170
        al=Image.open(p).convert('RGB');nm=Image.open(p.with_name(p.stem+'_n.png'));sp=Image.open(p.with_name(p.stem+'_s.png'))
        chips=[al,nm.convert('RGB'),sp.convert('RGB'),sp.getchannel('A').convert('RGB')]
        for i,c in enumerate(chips):im.paste(c.resize((64,64),Image.Resampling.NEAREST),(x+i*69,y))
        label(d,(x,y+80),p.stem.replace('_',' '),21,DIM)
    im.save(out/'surface-register.png')
def main(r,o,repo):
    o.mkdir(parents=True,exist_ok=True)
    for view,head,n in [('day','Daylight',False),('night','After dark',True),('rear','The reverse',False),('rake','A second angle',True)]:overview(r,o,view,head,n)
    for name,keys in MODES.items():
        if len(keys)>1:states(r,o,name,keys)
    states(r,o,'origo_bjorda',['expanding_cold','expanding_temperate','expanding_hot'],'Expansion climates')
    rotations(r,o);heritage(r,o);technical=repo/"docs/frost-v05/reviews/art-assets/evidence";technical.mkdir(parents=True,exist_ok=True);material_card(repo,technical)
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--raw',type=Path,required=True);p.add_argument('--out',type=Path,required=True);p.add_argument('--repo',type=Path,default=Path(__file__).resolve().parents[2]);args=p.parse_args()
    main(args.raw,args.out,args.repo)
