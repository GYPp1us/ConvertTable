"""Produce the blind gallery based on native generated pixels, real Cycles frames, and the installed game's assets.
No game fonts, executables or vanilla source textures are copied into the portable pack.
"""
from pathlib import Path
import argparse,base64,io,json,zipfile,sys
from PIL import Image,ImageDraw,ImageFont,ImageOps,ImageEnhance
from build import BASE,STYLE,STAFF,LENS,SCROLL,SPIRIT,pixels
H=Path(__file__).resolve().parent
NN=Image.Resampling.NEAREST
CAPS={'forge_ember':'炉火余烬','frost_shard':'破霜','geode_spall':'晶屑','phase_chip':'相移','rite_flake':'寒花','soul_wick':'灵焰','willow_leaf':'垂柳','cinder_drift':'炭烬','golden_ascent':'白日照临','indigo_still':'声形渐远','harvest_glint':'逐猎无终','silver_trail':'银霜尾迹'}
def nine(im,w,h,b=9):
    sw,sh=im.size;out=Image.new('RGBA',(w,h));lx=min(b,w//2);ty=min(b,h//2)
    xs=(0,b,sw-b,sw);ys=(0,b,sh-b,sh);X=(0,lx,w-lx,w);Y=(0,ty,h-ty,h)
    for i in range(3):
        for j in range(3):
            W=X[i+1]-X[i];H=Y[j+1]-Y[j]
            if W<=0 or H<=0:continue
            p=im.crop((xs[i],ys[j],xs[i+1],ys[j+1])).resize((W,H),NN)
            out.paste(p,(X[i],Y[j]))
    return out
def font(size,serif=False):
    preferred=Path('/usr/share/fonts/opentype/noto')/('NotoSerifCJK-Regular.ttc' if serif else 'NotoSansCJK-Regular.ttc')
    return ImageFont.truetype(str(preferred),size,index=2)
def slab(im,txt,size=18,offset=(16,12),col=(222,230,232)):
    ImageDraw.Draw(im).text(offset,txt,font=font(size),fill=col)
def webp(im,p):im.convert('RGB').save(p,format='WEBP',quality=94,method=4)
def particles(res,out):
    W=1264;row=58;l=220;H=68+row*len(CAPS)+22;im=Image.new('RGB',(W,H),'#172027');d=ImageDraw.Draw(im)
    d.rectangle((l,0,733,H),fill='#222c35');d.rectangle((734,0,W,H),fill='#d8d9d1')
    d.text((30,20),'雪巅 · 微粒',font=font(22,True),fill='#e0e5df')
    d.text((l+27,23),'弱光',font=font(17),fill='#c3cdd1');d.text((734+26,23),'日照',font=font(17),fill='#343d3d')
    for k,(id,cn) in enumerate(CAPS.items()):
        y=59+k*row;d.text((30,y+9),cn,font=font(18),fill='#c8d2d3')
        frames=[s.split(':')[1] for s in json.loads((res/'particles'/(id+'.json')).read_text())['textures']]
        for base in (l,734):
            for i,fr in enumerate(frames):
                q=Image.open(res/'textures/particle'/(fr+'.png')).convert('RGBA')
                # Both halves contain identical non-composited source frames and native colours.
                q=q.resize((40,40),NN);x=base+53+i*111;im.paste(q,(x,y+3),q.getchannel('A'))
    im.save(out/'05-sequences.png',optimize=True)
    native={}
    for id,title in CAPS.items():
        inputs=json.loads((res/'particles'/(id+'.json')).read_text())['textures'];native[id]={'label':title,'frames':[base64.b64encode(Image.open(res/'textures/particle'/(k.split(':')[1]+'.png')).convert('RGBA').tobytes()).decode('ascii') for k in inputs]}
    (out/'motion.js').write_text('window.frostNativeFrames='+json.dumps(native,ensure_ascii=False,separators=(',',':'))+';\n'+(Path(__file__).resolve().parent/'motion-player.js').read_text(),encoding='utf-8')
def sga(z):
    grid=Image.open(io.BytesIO(z.read('assets/minecraft/textures/font/ascii_sga.png'))).convert('RGBA');meta=json.loads(z.read('assets/minecraft/font/alt.json'));chars=next(t['chars'] for t in meta['providers'] if t.get('type')=='bitmap');glyph={}
    w=grid.width//16;h=grid.height//16
    for yy,row in enumerate(chars):
        for xx,c in enumerate(row):
            if c=='\0':continue
            a=grid.crop((xx*w,yy*h,(xx+1)*w,(yy+1)*h)).getchannel('A');bb=a.getbbox()
            if bb:glyph[c]=a.crop((0,0,bb[2],h))
    return glyph
class Text:
    def __init__(self,client,uni):
        self.sga=sga(client);ft=zipfile.ZipFile(uni);k=next(n for n in ft.namelist() if n.endswith('.hex'));self.hex=dict(l.rstrip('\r\n').split(':') for l in ft.read(k).decode('ascii').splitlines() if ':' in l)
    def uni(self,c):
        bits=bytes.fromhex(self.hex[f'{ord(c):04X}']);w=len(bits)//2
        im=Image.frombytes('1',(w,16),bits).convert('L');return im
    def text(self,im,xy,s,*,rune=False,color=(204,218,226),with_shadow=True):
        x,y=[i*2 for i in xy]
        for c in s:
            if c==' ':x+=7 if rune else 8;continue
            mask=(self.sga[c].resize((self.sga[c].width*2,16),NN) if rune else self.uni(c))
            b=mask.getbbox()
            if not rune and b:mask=mask.crop((b[0],0,b[2],16))
            shadow=Image.new('RGBA',mask.size,(16,20,25,255));shadow.putalpha(mask)
            if with_shadow: im.alpha_composite(shadow,(x+1,y+1))
            letter=Image.new('RGBA',mask.size,tuple(color)+(255,));letter.putalpha(mask);im.alpha_composite(letter,(x,y));x+=mask.width+2
        return (x-xy[0]*2)/2
    def width(self,s):
        return sum((8 if c==' ' else self.uni(c).getbbox()[2]-self.uni(c).getbbox()[0]+2) for c in s)/2
    def wrap(self,s,limit):
        lines=['']
        for c in s:
            if lines[-1] and self.width(lines[-1]+c)>limit:lines.append('')
            lines[-1]+=c
        return lines
def tooltip(res,base,out,client,uni,world):
    z=zipfile.ZipFile(client);J=Text(z,uni);inv=Image.open(io.BytesIO(z.read('assets/minecraft/textures/gui/container/shulker_box.png'))).convert('RGBA').crop((0,0,176,166))
    W,H=386,194
    def slot_image(id):
        if id in (STAFF,LENS,SCROLL):return Image.open(res/'textures/item'/(id+'.png')).convert('RGBA')
        # Exact existing texture; a four-slab registry alias must not replace the old icon.
        model=json.loads((base/'models/item'/(id+'.json')).read_text());tex=model['textures']['layer0'].split(':')[1];im=Image.open(base/'textures'/(tex+'.png')).convert('RGBA')
        itemdef=json.loads((base/'items'/(id+'.json')).read_text())['model']
        tint=itemdef.get('tints',[{}])[0].get('value')
        if isinstance(tint,int):
            mul=((tint>>16)&255,(tint>>8)&255,tint&255);im.putdata([tuple((c*m+127)//255 for c,m in zip(px,mul))+(px[3],) for px in pixels(im)])
        return im
    bg=Image.open(res/'textures/gui/sprites/tooltip'/(STYLE+'_background.png')).convert('RGBA');fg=Image.open(res/'textures/gui/sprites/tooltip'/(STYLE+'_frame.png')).convert('RGBA')
    root=res.parents[4]
    fixtures={r['id']:r for r in json.loads((root/'docs/frost-v05/reviews/art-assets/presentation-fixtures.json').read_text())}
    panels=[]
    for idx,(item,selected) in enumerate([('quaestio_kytiai',0),('unbroken_cognizance',3)]):
        fixture=fixtures[item];title=fixture['title']['text'];clause=fixture['lore'][0]['text'];action=fixture['lore'][2]['text']
        backdrop=ImageOps.fit(world,(W,H),method=Image.Resampling.LANCZOS);backdrop=ImageEnhance.Brightness(backdrop).enhance(.48);scene=backdrop.convert('RGBA').resize((W*2,H*2),NN)
        def put(obj,x,y):scene.alpha_composite(obj.resize((obj.width*2,obj.height*2),NN),(x*2,y*2))
        gx,gy=14,14;put(inv,gx,gy)
        J.text(scene,(gx+8,gy+6),'潜影盒',color=(61,61,61),with_shadow=False);J.text(scene,(gx+8,gy+73),'物品栏',color=(61,61,61),with_shadow=False)
        for i,old in enumerate(['boughbound_reverie','stillwater_palimpsest','unbroken_cognizance','unwrought_facet']):put(slot_image(old),gx+8+i*18,gy+18)
        for i,id in enumerate([STAFF,LENS,SCROLL,'unbroken_cognizance']):
            put(slot_image(id),gx+8+18*i,gy+84)
        hx=gx+8+18*selected;hy=gy+84
        trans=Image.new('RGBA',(16,16),(255,255,255,58));put(trans,hx,hy)
        lines=[line for part in action.split('；') for line in J.wrap(part,191)] if idx==0 else J.wrap(action,191);width=max(151,int(J.width(clause))+24,max(map(lambda s:int(J.width(s)),lines))+24)
        height=54+len(lines)*10;xx=hx+18;yy=hy-18 if idx==0 else hy-13
        # Both texture layers share the exact same world-to-GUI rectangle; frame has clear centre.
        q=nine(bg,width,height);q.alpha_composite(nine(fg,width,height));put(q,xx,yy)
        J.text(scene,(xx+12,yy+11),title,rune=True,color=(186,215,226))
        J.text(scene,(xx+12,yy+24),clause,color=(222,225,218))
        for i,s in enumerate(lines):J.text(scene,(xx+12,yy+42+i*10),s,color=(175,194,202))
        panels.append(scene.convert('RGB'))
    sheet=Image.new('RGB',(W*4,H*2+48),'#1d272e');sheet.paste(panels[0],(0,48));sheet.paste(panels[1],(W*2,48))
    slab(sheet,'雪祀寻途',18,(18,9));slab(sheet,'不绝灵智',18,(W*2+18,9));sheet.save(out/'04-hover.png',optimize=True)
def optics(res,out,world):
    # The lens is shown in the same real illustrated enclosure with
    # precisely two omitted wall cells. No static product still in the lens.
    plates=out.parent/'ui/plates'
    if (plates/'survey-leak-raised-2x.png').is_file():
        paths=['survey-leak-stowed-2x.png','survey-leak-2x.png','survey-leak-raised-2x.png']
        W,H=660,375;img=Image.new('RGB',(W*3,H+46),'#1d272e')
        for i,(name,caption) in enumerate(zip(paths,['收镜','手持','举起'])):
            frame=Image.open(plates/name).convert('RGB').resize((W,H),Image.Resampling.LANCZOS)
            img.paste(frame,(i*W,46));slab(img,caption,16,(i*W+16,8))
        webp(img,out/'06-sight.webp');return
    W,H=660,402;before=ImageOps.fit(world,(W,H),method=Image.Resampling.LANCZOS).convert('RGBA');after=before.copy()
    overlay=Image.new('RGBA',(W,H),(15,19,24,244));x=(W-H)//2;overlay.paste(Image.open(res/'textures/item/optics/intuitus_oguna_aperture.png').convert('RGBA').resize((H,H),NN),(x,0));after.alpha_composite(overlay)
    img=Image.new('RGB',(W*2,H+46),'#1d272e');img.paste(before,(0,46));img.paste(after,(W,46))
    slab(img,'手持',16,(16,8));slab(img,'举起',16,(W+16,8));webp(img,out/'06-sight.webp')
def grid_icons(res,out):
    bg=['#252e35','#d5d7cf'];q=Image.new('RGB',(720,244));names=[STAFF,LENS,SCROLL]
    for row,col in enumerate(bg):
        ImageDraw.Draw(q).rectangle((0,row*122,720,row*122+121),fill=col)
        for i,n in enumerate(names):
            tx=Image.open(res/'textures/item'/(n+'.png')).convert('RGBA');native=tx.resize((96,96),NN)
            x=54+i*240;y=14+row*122;q.paste(native,(x,y),native.getchannel('A'));q.paste(tx,(x+116,y+42),tx.getchannel('A'))
    q.save(out/'07-inventory.png')
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--root',type=Path,default=H.parents[1]);p.add_argument('--base',type=Path);p.add_argument('--passes',type=Path,required=True);p.add_argument('--client',type=Path,required=True);p.add_argument('--unifont',type=Path,required=True);p.add_argument('--tooltip-only',action='store_true');args=p.parse_args()
    res=args.root/BASE;base=(args.base or args.root)/BASE;out=args.root/'docs/frost-v05/art-previews/renders/items';out.mkdir(parents=True,exist_ok=True)
    f=lambda n:Image.open(args.passes/(n+'.png')).convert('RGB')
    hero=f('family')
    if args.tooltip_only:
        tooltip(res,base,out,args.client,args.unifont,hero);return
    webp(hero,out/'01-family.webp');grid_icons(res,out);optics(res,out,hero);particles(res,out);tooltip(res,base,out,args.client,args.unifont,hero)
    def plate(target,names,captions):
        W=750 if len(names)==2 else 550;H=W*3//4;scene=Image.new('RGB',(W*len(names),H+46),'#1d272e')
        for i,n in enumerate(names):
            scene.paste(f(n).resize((W,H),Image.Resampling.LANCZOS),(i*W,46));slab(scene,captions[i],17,(i*W+14,8))
        webp(scene,out/target)
    plate('02-held.webp',['staff_hand','scope_hand'],['雪祀寻途','幽暗所觅'])
    plate('03-escort.webp',['spirit_sun','spirit_moon','spirit_return'],['日照','入夜','回身'])
if __name__=='__main__':main()
