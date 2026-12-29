"""Build the game-scale examples. Game/licensed font and item inputs remain local.

Originals use a fixed logical pixel grid. Each scale composes its own scene,
rendering the shipped Snowline 10/12 px bitmap cells at integer zoom. Vanilla
item art comes from the local client; these proof plates are not live menus.
"""
from pathlib import Path
import argparse, hashlib, io, json, zipfile
from PIL import Image,ImageDraw,ImageColor
from build import ASSET,PROOF
from fonts.runtime import NativeGlyph
NN=Image.Resampling.NEAREST
H=Path(__file__).resolve().parent
class Desk:
    def __init__(self,root,client,uni):
        self.root=root;self.ap=root/ASSET;self.out=root/PROOF
        self.api=json.loads((self.out/'ui_layout_coords.json').read_text())
        self.controls=Image.open(self.ap/'frost_controls.png').convert('RGBA');self.client=zipfile.ZipFile(client)
        self.asset=root/'src/main/resources/assets/convert_table'
        self.log=[];self.book=json.loads((H/'forest_book.json').read_text())
        self.catalog=json.loads((H/'guide-catalog.json').read_text());self.faces={n:NativeGlyph(self.asset,n) for n in (10,12)}
        self.inventory_models=None
    def icon(self,id):
        if id.startswith('v:'):
            from vanilla_icon import render
            return render(self.client,id[2:])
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
        size=12 if (h>=12 and (region=="title" or region=="state" or (self.id=="arcanum_valama" and region!="page_number"))) else 10
        face=self.faces[size];leading=size+2
        for q in strings:
            if self.id=='arcanum_valama' and region in ('caption','body') and face.width(q)>w:
                # Prefer a clause break to leaving e.g. just 雪巅's last glyph
                # on a line. Preserve punctuation, text and the order of actions.
                breaks=[i+1 for i,c in enumerate(q) if c=='，']
                breaks += [i for i,c in enumerate(q) if c=='或' and i>0]
                natural=next(((q[:i],q[i:]) for i in breaks if face.width(q[:i])<=w and face.width(q[i:])<=w),None)
                if natural:
                    lines.extend(natural);continue
            lines+=face.wrap(q,w)
        if (len(lines)-1)*leading+size>h:raise ValueError((self.id,self.state,region,lines,h,size))
        for n,q in enumerate(lines):face.put(self.im,(x,y+leading*n),q,style or spec['rgb'],self.k)
        if self.k==1:self.log.append({'screen':self.id,'state':self.state,'region':region,'lines':lines,'used_width':max(map(face.width,lines)),'room':w,'font_height':size,'x':x,'y':y,'line_height':leading,'rgb':style or spec['rgb']})
    def write_at(self,x,y,word,size=10,width=94,color='#332a24',region='guide_data'):
        face=self.faces[size];assert face.width(word)<=width,(word,size,width,face.width(word))
        face.put(self.im,(x,y),word,color,self.k)
        if self.k==1:self.log.append({'screen':self.id,'state':self.state,'region':region,'lines':[word],'used_width':face.width(word),'room':width,'font_height':size,'x':x,'y':y,'line_height':size,'rgb':color})
    def model_icon(self,id,which):
        if self.inventory_models is None:
            import sys
            sys.path.insert(0,str(H.parent/'blocks'))
            from inventory_study import sprite
            self.inventory_models=(sprite,json.loads(self.client.read('assets/minecraft/models/block/block.json'))['display']['gui'])
        fn,trans=self.inventory_models
        return fn(self.asset/'models/block/frost'/id/(which+'.json'),self.asset,trans)
    def guide_art(self,i):
        if i not in (2,3,4):
            ax,ay,_,_=self.v['anchors']['woodcut'];self.paste(Image.open(self.ap/self.api['woodcuts'][i]),ax,ay);return
        ink=self.v['guide_catalog']['ink']
        if i==2:
            self.write_at(17,39,'能封',10,52,ink,'seals_positive')
            self.write_at(74,39,'不能封',10,55,ink,'seals_negative')
            # Tiny hand-inked marks are secondary to fully legible words.
            stamp=Image.new('RGBA',(8,7));pen=ImageDraw.Draw(stamp)
            pen.line([(0,3),(2,5),(6,0)],fill='#466453');self.paste(stamp,42,41)
            stamp=Image.new('RGBA',(8,7));pen=ImageDraw.Draw(stamp)
            pen.line([(1,0),(6,5)],fill='#744332');pen.line([(6,0),(1,5)],fill='#744332');self.paste(stamp,109,41)
            for k,row in enumerate(self.catalog['seal_examples']):
                col=0 if row['seals'] else 1;j=k%3;x=17+57*col;y=55+22*j
                self.paste(self.icon('v:'+row['id'].split(':')[1]),x,y)
                label=row['label']
                # The icon and its text always occupy separate integer rows.
                self.write_at(x+17,y+3,label,10,40,ink,'actual_seal_example')
            self.field_sketch()
        elif i==3:
            pool=next(r for r in self.catalog['pools'] if r['pool']=='bloom')
            self.write_at(17,40,pool['landform_label']+' · '+pool['title'].replace(' · ',''),10,108,ink,'catalyst_heading')
            for j,r in enumerate(pool['members']):
                y=59+j*32;self.paste(self.icon('v:'+r['key'].split(':')[1]),17,y+2)
                self.write_at(36,y,r['key_label'],10,90,ink,'key_example')
                self.write_at(36,y+11,'→'+r['target'],10,90,ink,'biome_example')
        else:
            for j,r in enumerate(self.catalog['stones']):
                x=18+56*(j%2);y=40+40*(j//2)
                self.paste(self.model_icon(r['id'],r['state']).resize((24,24),NN),x+14,y)
                self.write_at(x+14,y+25,r['verb'],10,42,ink,'stone_verb')
    def field_sketch(self):
        # A print of the same raised-view survey contours, not a second imagined map.
        from survey_overlay import evidence_dir
        v=json.loads((evidence_dir(self.out)/'survey-world.json').read_text())['leaking']['views']['raised']
        small=Image.new('RGBA',(58,25));pen=ImageDraw.Draw(small)
        point=lambda xy:(round((xy[0]-90)*.23),round((xy[1]-100)*.32))
        for i,path in enumerate(v['frontiers']):
            for a,b in path:pen.line([point(a),point(b)],fill=('#6e543c','#765942','#796049')[i])
        for g in v['gaps']:
            xx,yy=point(tuple(sum(p[i] for p in g['corners'])/4 for i in (0,1)))
            for dx,dy in [(-1,-1),(1,1)]:
                pen.line([(xx+2*dx,yy),(xx+2*dx,yy+2*dy),(xx,yy+2*dy)],fill='#783b29')
        self.paste(small,16,127)
        self.write_at(76,126,'三圈边界',10,52,'#332a24','survey_ring_key')
        self.write_at(76,139,'红角是漏口',10,52,'#332a24','survey_gap_key')
    def catalog_page(self,which):
        data=next(r for r in self.catalog['pools'] if r['pool']==which);layout=self.v['guide_catalog'];ink=layout['ink']
        self.text('chapter','触媒对照');self.text('heading',data['landform_label'])
        self.write_at(16,38,data['title'],10,112,ink,'actual_climate_pool')
        self.write_at(149,38,'触媒 → 群系',10,107,ink,'catalog_heading')
        # Keep the original catalog order. A pair has one entry on each leaf;
        # 3,4,5,6 entries split 2+1, 2+2, 3+2 and 3+3 respectively.
        split=(len(data['members'])+1)//2
        assert split<=layout['rows_per_column']
        for j,row in enumerate(data['members']):
            x=layout['two_columns'][j>=split];y=layout['row_y'][j if j<split else j-split]
            self.paste(self.icon('v:'+row['key'].split(':')[1]),x,y+2)
            self.write_at(x+layout['label_x_offset'],y,row['key_label'],10,layout['label_width'],ink,'catalog_key')
            self.write_at(x+layout['label_x_offset'],y+12,row['target'],12,layout['label_width'],ink,'catalog_biome')
        self.write_at(17,143,'先核对场地',10,112)
        self.text('aside','装入对应触媒')
        k=next(j for j,v in enumerate(self.catalog['pools']) if v['pool']==which)
        self.text('page_number',f'{k+1}/16')
        for j,g in enumerate(['hill','escort','rings','globe','stone']):self.a('chapter_'+str(j+1),'tab_'+g+('_selected' if j==3 else '_normal'))
        self.a('previous','page_left_'+('normal' if k else 'disabled'));self.a('next','page_right_'+('normal' if k<15 else 'disabled'))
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
            ready=state=='ready';self.text('title','雪巅仪式');self.text('condition','就绪，持杖启动' if ready else '须天然或人造雪巅')
            self.p('readiness','ready' if ready else 'missing');self.item('left_tablet','boughbound_reverie');self.item('right_tablet','stillwater_palimpsest')
            self.item('offering','v:amethyst_shard')
            if ready:
                self.paste(self.icon('unbroken_cognizance'),148,55)
                self.faces[10].put(self.im,(133,58),'→','#cfdfce',self.k)
            self.bags()
        elif id=='origo_bjorda_gui':
            self.text('title','雪巅气候')
            extra=state=='axes_extra';st='healthy' if state in ('healthy','axes_extra') else state
            self.text('axis_name_0','湿度' if extra else '场地')
            if not extra:self.text('axis_name_1','气候')
            self.text('axis_value_0','温润' if extra else '高地')
            if not extra:self.text('axis_value_1','温凉向阳')
            for i in (range(1) if extra else range(2)):
                for d in ('left','right'):
                    sn='focused' if st=='healthy' and i==1 and d=='right' else 'normal'
                    self.a(f'axis_{i}_{d}',f'axis_{d}_{sn}')
            if extra:
                for name,d,s in [('page_previous','left','normal'),('page_next','right','disabled')]:
                    x,y,_,_=v['actions']['axis_panel'][name];self.paste(self.sprite('axis_'+d+'_'+s),x,y)
            self.text('zone_match','第2页' if extra else '草甸')
            self.text('catalyst','触媒');self.text('health','生态');self.text('output_label','产出')
            locked=st=='healthy';self.p('catalyst_badge','locked' if locked else ('mismatch' if st=='strained' else 'unlocked'))
            self.text('lock_state','锁定' if locked else ('不符' if st=='strained' else '未锁'))
            self.text('target','樱花树林' if locked else '自然演化')
            if st!='withering':self.item('catalyst','v:pink_tulip' if locked else 'v:clay_ball')
            self.p('health_status',st);self.text('health_name',{'healthy':'健康','strained':'紧张','withering':'萎缩'}[st])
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
            self.text('owner','归属东坡');self.text('cost','消耗高' if st=='full' else '消耗低');self.text('state',{'running':'正在收获','paused':'暂停，可恢复','full':'已满，请取走'}[st])
            for i in range({'running':3,'paused':1,'full':9}[st]):self.item('output_'+str(i),'v:sweet_berries')
            self.bags()
        elif id=='arcanum_valama':
            if str(state).startswith('catalog:'):
                self.catalog_page(state.split(':',1)[1]);return self.im
            i=int(state);b=self.book[i]
            for r,kname in [('chapter','title'),('caption','caption'),('heading','heading'),('body','body'),('aside','aside')]:
                if b[kname]:self.text(r,b[kname])
            self.text('page_number',str(i+1)+' / 5')
            self.guide_art(i)
            for j,g in enumerate(['hill','escort','rings','globe','stone']):self.a('chapter_'+str(j+1),'tab_'+g+('_selected' if i==j else '_normal'))
            self.a('previous','page_left_'+('normal' if i else 'disabled'));self.a('next','page_right_'+('normal' if i<4 else 'disabled'))
        else:
            stable=state=='sealed';self.text('condition','无漏口' if stable else '漏口')
            self.text('leaks','' if stable else '2处')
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
        for row in self.catalog['pools']:
            self.screenshot('arcanum_valama','catalog:'+row['pool'],'book-catalog-'+row['pool'],'day')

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
        (self.out/'typesetting.json').write_text(json.dumps({'captures':[list(row) for row in rows],'catalog_captures':self.catalog['pools'],'measurements':self.log},ensure_ascii=False,indent=2)+'\n')
        print(len(rows),'distinct states;',len(self.log),'measured label placements')
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--client',required=True,type=Path);p.add_argument('--unifont',type=Path,help='legacy argument; no external font is used for current proof');p.add_argument('--root',type=Path,default=H.parents[1]);a=p.parse_args()
    for path,expected in [(a.client,'32a48281531d930e37901a7dda4bfa945f4ad92cbd3bd00308bfcc63a52809a1')]:
        if hashlib.sha256(path.read_bytes()).hexdigest()!=expected:raise SystemExit('Resource does not match the known game release: '+path.name)
    Desk(a.root,a.client,a.unifont).make()
