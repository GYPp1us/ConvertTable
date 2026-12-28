"""Build the game-scale examples. Game/licensed font and item inputs remain local.

Original PNGs are a fixed number of logical pixels. The paired 2x samples draw
glyphs at native Unifont 16 px before composition, as opposed to enlarging the
finished GUI. A sample state is never a claim that a Minecraft menu is wired.
"""
from pathlib import Path
import argparse, hashlib, io, json, zipfile
from PIL import Image,ImageDraw,ImageColor
from build import ASSET,PROOF
NN=Image.Resampling.NEAREST
H=Path(__file__).resolve().parent
class Glyphs:
    def __init__(self,uni):
        with zipfile.ZipFile(uni) as z:
            lines=z.read(next(s for s in z.namelist() if s.endswith('.hex'))).decode().splitlines()
        self.bits=dict(l.split(':',1) for l in lines if ':' in l);self.cache={}
    def one(self,c):
        if c in self.cache:return self.cache[c]
        bits=bytes.fromhex(self.bits[f'{ord(c):04X}'])
        im=Image.frombytes('1',(len(bits)//2,16),bits).convert('L')
        b=im.getbbox()
        if not b:return None,8
        im=im.crop((b[0],0,b[2],16))
        self.cache[c]=(im,im.width+2);return self.cache[c]
    def width(self,s):return sum(self.one(c)[1] for c in s)/2
    def wrap(self,s,w):
        lines=['']
        for c in s:
            prev=lines[-1]
            if prev and self.width(prev+c)>w:lines.append('')
            lines[-1]+=c
        return lines
    def bookmask(self,c,height=10):
        mask,adv=self.one(c)
        if mask is None:return None,4
        size=(max(1,round(mask.width*height/16)),height)
        # Retain whole texels with at least half the native stroke coverage.
        # The discrete book face has one clear pixel between glyph cells.
        tiny=mask.resize(size,Image.Resampling.BOX).point([0 if v<112 else 255 for v in range(256)])
        return tiny,tiny.width+1
    def bookwidth(self,s):return sum(self.bookmask(c)[1] for c in s)
    def bookwrap(self,s,w):
        rows=['']
        for c in s:
            if rows[-1] and self.bookwidth(rows[-1]+c)>w:rows.append('')
            rows[-1]+=c
        return rows
    def bookput(self,im,xy,s,col,scale):
        mask=Image.new('L',(max(1,self.bookwidth(s)*scale),10*scale));x=0
        for c in s:
            glyph,adv=self.bookmask(c)
            if glyph:
                if scale==2:
                    # Redraw the source face directly at the 20px display
                    # grid instead of enlarging the reduced 10px version.
                    original,_=self.one(c)
                    glyph=original.resize(((adv-1)*2,20),NN)
                mask.paste(glyph,(x,0))
            x+=adv*scale
        sheet=Image.new('RGBA',mask.size,ImageColor.getrgb(col)+(255,));sheet.putalpha(mask)
        im.alpha_composite(sheet,tuple(int(k*scale) for k in xy))
    def put(self,im,xy,s,col,scale):
        # One canonical native mask per line; one downsample for a 1x capture.
        src=Image.new('L',(max(1,round(self.width(s)*2)),16))
        x=0
        for c in s:
            mask,adv=self.one(c)
            if mask:src.paste(mask,(x,0))
            x+=adv
        if scale==1:
            # Minecraft's 8-pixel logical font needs solid ink coverage, not an
            # averaged 16-pixel mask whose 1px strokes turn translucent.
            src=src.resize((max(1,(src.width+1)//2),8),Image.Resampling.BOX)
            src=src.point([0 if a<128 else 255 for a in range(256)])
        sheet=Image.new('RGBA',src.size,ImageColor.getrgb(col)+(255,));sheet.putalpha(src)
        im.alpha_composite(sheet,tuple(int(k*scale) for k in xy))
class Desk:
    def __init__(self,root,client,uni):
        self.root=root;self.ap=root/ASSET;self.out=root/PROOF
        self.api=json.loads((self.out/'ui_layout_coords.json').read_text());self.g=Glyphs(uni)
        self.controls=Image.open(self.ap/'frost_controls.png').convert('RGBA');self.client=zipfile.ZipFile(client)
        self.asset=root/'src/main/resources/assets/convert_table'
        self.log=[];self.book=json.loads((H/'forest_book.json').read_text())
    def icon(self,id):
        if id.startswith('v:'):
            name=id[2:]
            ref=next((f'assets/minecraft/textures/{k}/{name}.png' for k in ('item','block') if f'assets/minecraft/textures/{k}/{name}.png' in self.client.NameToInfo),None)
            if ref is None:raise ValueError('unknown native texture: '+name)
            return Image.open(io.BytesIO(self.client.read(ref))).convert('RGBA').crop((0,0,16,16))
        model=json.loads((self.asset/'models/item'/(id+'.json')).read_text())
        path=model['textures']['layer0'].split(':')[1]+'.png'
        src=Image.open(self.asset/'textures'/path).convert('RGBA')
        item=json.loads((self.asset/'items'/(id+'.json')).read_text())['model']
        tint=item.get('tints',[{}])[0].get('value')
        if isinstance(tint,int):
            rgb=[(tint>>n)&255 for n in (16,8,0)];raw=src.tobytes();r=bytearray(raw)
            for i in range(0,len(raw),4):
                for j in range(3):r[i+j]=(raw[i+j]*rgb[j]+127)//255
            src=Image.frombytes('RGBA',src.size,bytes(r))
        return src
    def sprite(self,key):
        x,y,w,h=self.api['states']['cells'][key];return self.controls.crop((x,y,x+w,y+h))
    def set(self,id,state,k=2):
        self.id=id;self.v=self.api['screens'][id];self.state=state;self.k=k
        self.im=Image.open(self.ap/(id+'.png')).convert('RGBA').resize(tuple(n*k for n in self.v['size']),NN)
    def paste(self,im,x,y):
        if self.k!=1:im=im.resize((im.width*self.k,im.height*self.k),NN)
        self.im.alpha_composite(im,(x*self.k,y*self.k))
    def p(self,anchor,key):
        x,y,w,h=self.v['anchors'][anchor];im=self.sprite(key)
        if im.width>w or im.height>h:raise ValueError((self.id,anchor,key,im.size,[w,h]))
        self.paste(im,x,y)
    def a(self,anchor,key):
        x,y,w,h=self.v['actions'][anchor]['box'];im=self.sprite(key)
        if im.size!=(w,h):raise ValueError(('control target',anchor,key))
        self.paste(im,x,y)
    def text(self,region,strings,style=None,leading=10):
        if isinstance(strings,str):strings=[strings]
        spec=self.v['text'][region];x,y,w,h=spec['box'];lines=[]
        book=self.id=='arcanum_valama' and region not in ('page_number',)
        wrap=self.g.bookwrap if book else self.g.wrap
        width=self.g.bookwidth if book else self.g.width
        put=self.g.bookput if book else self.g.put
        leading=12 if book else leading;height=10 if book else 8
        for s in strings:lines+=wrap(s,w)
        if (len(lines)-1)*leading+height>h:raise ValueError((self.id,region,lines,h))
        for n,s in enumerate(lines):
            put(self.im,(x,y+leading*n),s,style or spec['rgb'],self.k)
        if self.k==1:self.log.append({'screen':self.id,'state':self.state,'region':region,'lines':lines,'used_width':max(map(width,lines)),'room':w,'font_height':height})
    def item(self,slot,id):
        item=next(s for s in self.v['slots'] if s['id']==slot)['item']
        self.paste(self.icon(id),item[0],item[1])
    def bags(self):
        defaults={0:'connection_rod',1:'v:iron_pickaxe',2:'v:snowball',3:'v:bread',7:'v:flint',9:'v:stick',10:'v:leather',12:'v:spruce_sapling',18:'v:amethyst_shard',26:'boughbound_reverie'}
        for i,id in defaults.items():self.item('player_'+str(i),id)
        self.text('inventory','物品栏')
    def draw(self,id,state,k):
        self.set(id,state,k);v=self.v
        if id=='limen_buvega_gui':
            ready=state=='ready';self.text('title','雪线仪式');self.text('condition','雪巅已就绪' if ready else '需要天然或人造雪巅')
            self.p('readiness','ready' if ready else 'missing');self.item('left_tablet','boughbound_reverie');self.item('right_tablet','stillwater_palimpsest')
            self.item('offering','v:amethyst_shard')
            if ready:
                self.paste(self.icon('unbroken_cognizance'),148,55)
                self.g.put(self.im,(135,59),'→','#cfdfce',self.k)
            self.bags()
        elif id=='origo_bjorda_gui':
            self.text('title','雪巅气候')
            extra=state=='axes_extra';st='healthy' if state in ('healthy','axes_extra') else state
            self.text('axis_name_0','湿度' if extra else '场地')
            if not extra:self.text('axis_name_1','气候')
            self.text('axis_value_0','温润' if extra else '高地')
            if not extra:self.text('axis_value_1','温凉·向阳')
            for i in (range(1) if extra else range(2)):
                for d in ('left','right'):
                    sn='focused' if st=='healthy' and i==1 and d=='right' else 'normal'
                    self.a(f'axis_{i}_{d}',f'axis_{d}_{sn}')
            if extra:
                for name,d,s in [('page_previous','left','normal'),('page_next','right','disabled')]:
                    x,y,_,_=v['actions']['axis_panel'][name];self.paste(self.sprite('axis_'+d+'_'+s),x,y)
            self.text('zone_match','第2页' if extra else '花甸')
            self.text('catalyst','触媒');self.text('health','生态');self.text('output_label','产出')
            locked=st=='healthy';self.p('catalyst_badge','locked' if locked else ('mismatch' if st=='strained' else 'unlocked'))
            self.text('lock_state','锁定' if locked else ('不符' if st=='strained' else '未锁'))
            self.text('target','樱花树林' if locked else '自然演化')
            if st!='withering':self.item('catalyst','v:pink_tulip' if locked else 'v:clay_ball')
            self.p('health_status',st);self.text('health_name',{'healthy':'健康','strained':'吃紧','withering':'萎缩'}[st])
            self.p('rings','map_sealed' if locked else 'map_leaking')
            n={'healthy':38,'strained':21,'withering':8}[st];x,y,_,_=v['anchors']['health_fill'];self.paste(self.sprite('bar_'+st).crop((0,0,n,4)),x,y)
            for i,g in enumerate(('sunstone','slowstone','wardstone','gatherstone')):
                is_on=i in ({0,2} if st=='healthy' else {1,2} if st=='strained' else {1})
                self.p('stela_'+g,g+('_active' if is_on else '_inactive'))
            if locked:self.item('condensate','unbroken_cognizance')
            self.bags()
        elif id=='venatus_vidima_gui':
            self.text('title','自动收获');self.text('sample_label','样本');self.text('outputs','收获物')
            self.item('sample','v:sweet_berries');self.p('sample_badge','locked')
            st=state;self.p('operation',st);self.p('load','load')
            self.text('owner','归属：东坡');self.text('cost','消耗：高' if st=='full' else '消耗：低');self.text('state',{'running':'正在收获','paused':'已暂停','full':'收获栏已满，取走产物'}[st])
            for i in range({'running':3,'paused':1,'full':9}[st]):self.item('output_'+str(i),'v:sweet_berries')
            self.bags()
        elif id=='arcanum_valama':
            i=int(state);b=self.book[i]
            for r,kname in [('chapter','title'),('caption','caption'),('heading','heading'),('body','body'),('aside','aside')]:self.text(r,b[kname])
            self.text('page_number',str(i+1)+' / 5')
            ax,ay,_,_=v['anchors']['woodcut'];self.paste(Image.open(self.ap/self.api['woodcuts'][i]),ax,ay)
            for j,g in enumerate(['hill','escort','rings','globe','stone']):self.a('chapter_'+str(j+1),'tab_'+g+('_selected' if i==j else '_normal'))
            self.a('previous','page_left_'+('normal' if i else 'disabled'));self.a('next','page_right_'+('normal' if i<4 else 'disabled'))
        else:
            stable=state=='sealed';self.text('condition','无漏口' if stable else '漏口')
            self.text('leaks','' if stable else '2')
            self.p('condition','healthy' if stable else 'withering');self.p('seams','sealed' if stable else 'leak')
            x,y,w,h=v['anchors']['gauge'];self.paste(self.sprite('bar_'+('healthy' if stable else 'withering')).crop((0,0,24 if stable else 8,h)),x,y)
        return self.im
    def screenshot(self,id,s,slug,bg):
        for k in (1,2):
            im=self.draw(id,s,k);size=(440*k,250*k)
            if id=='intuitus_oguna_hud':
                from survey_overlay import observation
                field=observation(self.out, 'sealed' if s=='sealed' else 'leaking', 'held', k)
            else:
                field=Image.open(self.out/'field'/(bg+'.png')).convert('RGBA').resize(size,Image.Resampling.BOX)
            if id!='intuitus_oguna_hud':
                field.alpha_composite(Image.new('RGBA',size,(11,15,18,112)));x=(440-self.v['size'][0])//2;y=(250-self.v['size'][1])//2
            else:x,y=7,7
            field.alpha_composite(im,(x*k,y*k))
            # Only the texture crop / overlaid UI was generated, not a playable game screenshot.
            name=slug+('' if k==1 else '-2x')+'.png'
            rgb=field.convert('RGB');rgb.info.clear();rgb.save(self.out/'plates'/name,optimize=True)
    def make(self):
        (self.out/'plates').mkdir(exist_ok=True);rows=[
          ('limen_buvega_gui','ready','rite-ready','day'),('limen_buvega_gui','missing','rite-missing','day'),
          ('origo_bjorda_gui','healthy','climate-healthy','day'),('origo_bjorda_gui','strained','climate-strained','overlook'),
          ('origo_bjorda_gui','withering','climate-withering','night'),('origo_bjorda_gui','axes_extra','axis-overflow','day'),
          ('venatus_vidima_gui','running','harvest-working','day'),('venatus_vidima_gui','paused','harvest-paused','night'),
          ('venatus_vidima_gui','full','harvest-full','overlook'),
          *[('arcanum_valama',str(i),'book-'+str(i+1),['day','night','overlook','day','night'][i]) for i in range(5)],
          ('intuitus_oguna_hud','sealed','survey-sealed','day'),('intuitus_oguna_hud','leaking','survey-leak','night')]
        for id,state,slug,bg in rows:self.screenshot(id,state,slug,bg)
        from survey_overlay import observation
        for state in ('leaking','sealed'):
            for mode in ('stowed','raised'):
                for k in (1,2):
                    field=observation(self.out,state,mode,k)
                    if mode=='raised':
                        field.alpha_composite(self.draw('intuitus_oguna_hud',state,k),(7*k,7*k))
                        # Same world camera. A faint rim of the held optics sits at
                        # the edge, not over the wall gaps; no screen-sized prompt.
                    name='survey-'+('leak' if state=='leaking' else 'sealed')+'-'+mode+('' if k==1 else '-2x')+'.png'
                    field.convert('RGB').save(self.out/'plates'/name,optimize=True)
        (self.out/'typesetting.json').write_text(json.dumps({'captures':[list(row) for row in rows],'measurements':self.log},ensure_ascii=False,indent=2)+'\n')
        print(len(rows),'distinct states;',len(self.log),'measured label placements')
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--client',required=True,type=Path);p.add_argument('--unifont',required=True,type=Path);p.add_argument('--root',type=Path,default=H.parents[1]);a=p.parse_args()
    for path,expected in [(a.client,'32a48281531d930e37901a7dda4bfa945f4ad92cbd3bd00308bfcc63a52809a1'),(a.unifont,'aea3e9918b0d31de6f94623080f04c31c8c16a5b1a2e8d99ab39f1acdddd30f7')]:
        if hashlib.sha256(path.read_bytes()).hexdigest()!=expected:raise SystemExit('Resource does not match the known game release: '+path.name)
    Desk(a.root,a.client,a.unifont).make()
