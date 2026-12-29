"""Check what was actually printed, including custom catalog labels outside named UI regions.

Only original renders are used. Contrast is measured at adjacent observed foreground/paper
pixels, also against the untouched substrate under every actual stroke. This is not a font
color-token audit. The frozen parent can be measured with the same procedure.
"""
from pathlib import Path
from functools import lru_cache
import argparse,csv,hashlib,io,json,subprocess,zipfile
from collections import Counter,defaultdict
import numpy as np
from PIL import Image,ImageColor

HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[3];PARENT='aa7cda8e79baa4d3b5d76bdc5c1728cad6f83fd7';BIO='c0bd756cf2b3f989a26f85c19d6d2efb904e28c8'
UI='docs/frost-v05/art-previews/renders/ui/';D='docs/frost-v05/reviews/art-assets/';A='src/main/resources/assets/convert_table/';BOOK='arcanum_valama'

def L(c):
    v=np.asarray(c,float)/255;return np.sum(np.where(v<=.04045,v/12.92,((v+.055)/1.055)**2.4)*[.2126,.7152,.0722],axis=-1)
def cr(a,b):
    a,b=L(a),L(b);return (np.maximum(a,b)+.05)/(np.minimum(a,b)+.05)
def req(b,msg):
    if not b:raise ValueError(msg)
def rgb(p):return '#%02X%02X%02X'%tuple(p)
def gh(root,rev,path):return subprocess.check_output(['git','-C',str(root),'show',rev+':'+path])
class Edition:
    def __init__(self,root,rev=None):
        self.root=root;self.rev=rev;self.cards=self.js(D+'evidence/plates.json');self.types=self.js(UI+'typesetting.json');self.layout=self.js(UI+'ui_layout_coords.json')['screens'][BOOK];self.catalog=self.js('art-src/ui/guide-catalog.json');self.book=self.js('art-src/ui/forest_book.json');self.paper=self.im(A+'textures/gui/frost/arcanum_valama.png','RGBA');self.faces={};self.frames={}
        for size in (10,12):
            p=self.js(A+f'font/snowline_{size}.json')['providers'];f=p[1];atlas=self.im(A+'textures/'+f['file'].split(':')[1],'RGBA')[:,:,3];cells={}
            for y,row in enumerate(f['chars']):
                for x,c in enumerate(row):
                    if c=='\0':continue
                    g=atlas[y*size:(y+1)*size,x*size:(x+1)*size]!=0;adv=np.nonzero(g)[1].max()+2;cells[c]=(g[:,:adv-1],int(adv))
            self.faces[size]=(p[0]['advances'],cells)
    def read(self,path):return gh(self.root,self.rev,path) if self.rev else (self.root/path).read_bytes()
    def js(self,p):return json.loads(self.read(p))
    def im(self,path,mode='RGB'):return np.asarray(Image.open(io.BytesIO(self.read(path))).convert(mode))
    def mask(self,s,n):
        gaps,letters=self.faces[n];pieces=[]
        for ch in s:
            if ch in gaps:pieces.append(np.zeros((n,gaps[ch]),bool));continue
            m,adv=letters[ch];pieces.append(np.pad(m,((0,0),(0,adv-m.shape[1]))))
        return np.concatenate(pieces,axis=1)
    def all_lines(self,strict=True,corrupt=False):
        slugs={s:slug for typ,s,slug,_ in self.types['captures'] if typ==BOOK};slugs.update({'catalog:'+r['pool']:'book-catalog-'+r['pool'] for r in self.catalog['pools']});ids={c['url']:int(c['id']) for c in self.cards};seen=set();printed=[];used={}
        ox,oy=(440-self.layout['size'][0])//2,(250-self.layout['size'][1])//2
        for row in self.types['measurements']:
            if row['screen']!=BOOK:continue
            key=(row['state'],row['region'],row['x'],row['y'],tuple(row['lines']))
            if key in seen:continue
            seen.add(key)
            for i,word in enumerate(row['lines']):
                if not word:continue
                m=self.mask(word,row['font_height']);x=row['x'];y=row['y']+row['line_height']*i;h,w=m.shape;req(m.any(),'empty ink: '+word)
                # Downstream proof tests every pixel of both native 1x and independently rendered 2x.
                for sc in (1,2):
                    file='ui/plates/'+slugs[row['state']]+('' if sc==1 else '-2x')+'.png';cid=ids[file]
                    if cid not in self.frames:self.frames[cid]=self.im('docs/frost-v05/art-previews/renders/'+file)
                    frame=self.frames[cid];mask=m.repeat(sc,0).repeat(sc,1);X=(x+ox)*sc;Y=(y+oy)*sc;hh,ww=mask.shape
                    cut=frame[Y:Y+hh,X:X+ww].copy();fg=np.array(ImageColor.getrgb(row['rgb']));ink=cut[mask];
                    if corrupt and row['region']=='catalog_biome' and row['state']=='catalog:bloom' and sc==1:
                        # Simulate an accidental shared style regression including matching measurement metadata.
                        fg=np.array((56,98,86));cut[mask]=fg;ink=cut[mask]
                    req(np.all(ink==fg),f'clipped, covered, substituted or mismatched glyph: #{cid} {word}')
                    occupancy=used.setdefault(cid,np.zeros((250*sc,440*sc),dtype=bool));req(not occupancy[Y:Y+hh,X:X+ww][mask].any(),f'overlapping words #{cid}: {word}');occupancy[Y:Y+hh,X:X+ww]|=mask
                    base=self.paper[y:y+h,x:x+w].repeat(sc,0).repeat(sc,1);req((base[:,:,3][mask]==255).all(),'translucent paper under text');under=float(cr(ink,base[:,:,:3][mask]).min());yy,xx=np.where(mask);worst=100;sample=None;edges=0
                    for dx,dy in [(sc,0),(-sc,0),(0,sc),(0,-sc)]:
                        ex=X+xx+dx;ey=Y+yy+dy;paper=frame[ey,ex];behind=self.paper[ey//sc-oy,ex//sc-ox,:3];ok=np.all(paper==behind,axis=1);idx=np.where(ok)[0]
                        if not len(idx):continue
                        ratios=cr(ink[idx],paper[idx]);mn=float(ratios.min());edges+=len(idx)
                        if mn<worst:
                            t=idx[int(np.argmin(ratios))];worst=mn;sample=[int(X+xx[t]),int(Y+yy[t]),int(ex[t]),int(ey[t]),rgb(ink[t]),rgb(paper[t])]
                    req(edges and sample,f'no observed adjacent paper #{cid} {word}')
                    if strict:req(min(worst,under)>=4.5,f'observed paper contrast #{cid} {word}: {min(worst,under):.3f}')
                    printed.append({'plate':cid,'state':row['state'],'scale':sc,'role':row['region'],'word':word,'line':i,'native_x':x,'native_y':y,'ink_px':int(mask.sum()),'observed_edges':int(edges),'contrast':worst,'under_ink':under,'sample':sample})
        req(len(set(r['plate'] for r in printed))==42,'not every chapter/index at both scales');return printed

def named_spots(records,catalog):
    # Locate by the reader's actual word, not by the obsolete three-rows-on-the-left coordinates.
    selected=[]
    for scale in (1,2):
        def find(st,role,word):
            hit=[r for r in records if r['state']==st and r['role']==role and r['word']==word and r['scale']==scale];req(len(hit)==1,'not a unique printed line: '+word);selected.extend(hit)
        find('2','seals_positive','能封');find('2','seals_negative','不能封');find('3','biome_example','→草甸')
        for pool in catalog['pools']:
            rows=pool['members'];st='catalog:'+pool['pool'];find(st,'catalog_biome',rows[0]['target']);
            if len(rows)>3:find(st,'catalog_biome',rows[3]['target'])
    req(len(selected)==54,'54 previously failing samples');return sorted(selected,key=lambda r:(r['plate'],r['word']))

def semantics(data,records,truth):
    def words(state,role):return [r for r in records if r['state']==state and r['role']==role and r['scale']==1]
    d=data.catalog;fixture_pools={r['pool']:r for r in d['pools']};req(d['source_commit']==BIO and len(d['pools'])==16 and d['members']==57,'unbound canonical catalog')
    counts=[]
    for k,p in truth['pools'].items():
        v=fixture_pools[k];expected=[(r['key_item'],r['biome'],r['label']) for r in p['members']];actual=[(r['key'],r['biome'],r['target']) for r in v['members']];req(actual==expected and p['landform']==v['landform'] and p['title']==v['title'],'frozen mapping mismatch '+k)
        keys=words('catalog:'+k,'catalog_key');targets=words('catalog:'+k,'catalog_biome');req([r['word'] for r in targets]==[r['label'] for r in p['members']] and [r['word'] for r in keys]==[r['key_label'] for r in v['members']],'painted pairs mismatch '+k)
        cols=Counter(r['native_x'] for r in keys);req(len(cols)==2 and max(cols.values())-min(cols.values())<=1,'empty or unbalanced leaf '+k)
        for a,b in zip(keys,targets):req(a['native_x']==b['native_x'] and 10<=b['native_y']-a['native_y']<=14,'unpaired rows '+k)
        counts.append({'pool':k,'members':len(keys),'columns':[cols[x] for x in sorted(cols)]})
    pool=truth['pools']['bloom'];p=fixture_pools['bloom'];expected=[(r['key_label'],'→'+r['target']) for r in p['members']]
    actual=list(zip([r['word'] for r in words('3','key_example')],[r['word'] for r in words('3','biome_example')],strict=True));req(actual==expected,'intro includes a cross-pool or wrong catalyst');req(words('3','catalyst_heading')[0]['word']==truth['landforms'][pool['landform']]+' · '+pool['title'].replace(' · ',''),'intro omits the real conditions')
    warning='潜行右键拆核，不返还核心。';body=words('1','body');req(any(body[i]['word']=='潜行右键拆核，' and body[i+1]['word']=='不返还核心。' and body[i+1]['native_y']-body[i]['native_y']==14 for i in range(len(body)-1)),'action and cost not adjacent, or split mid-word');req(''.join(data.book[1]['body']).endswith(warning),'missing complete warning in guide source')
    staff=next(x for x in data.js(D+'presentation-fixtures.json') if x['id']=='quaestio_kytiai');req(staff['lore'][2]['text'].endswith(warning),'missing action and cost in item component');return {'conditions':words('3','catalyst_heading')[0]['word'],'pairs':actual,'index':counts,'warning':warning}

def tooltip(root,zipfont,require_cost=True,blank=False):
    # Independent original game unihex masks. Match the entire printed action/cost line, not OCR or a data-file search.
    path=root/'docs/frost-v05/art-previews/renders/items/04-hover.png';frame=np.array(Image.open(path).convert('RGB'));warn='潜行右键拆核，不返还核心。';z=zipfile.ZipFile(zipfont);raw=dict(row.split(':') for row in z.read(next(s for s in z.namelist() if s.endswith('.hex'))).decode('ascii').splitlines() if ':' in row);parts=[]
    for c in warn:
        bits=bytes.fromhex(raw[f'{ord(c):04X}']);im=Image.frombytes('1',(len(bits)//2,16),bits);left,_,right,_=im.getbbox();m=np.array(im.crop((left,0,right,16))).astype(bool);parts.append(np.pad(m,((0,0),(0,2))))
    m=np.concatenate(parts,1);target=np.array((175,194,202));zone=frame[:,:frame.shape[1]//2].copy();
    if blank:zone[300:,0:600]=0
    # Determine location from the pixels. Search every row in the visible first tooltip for vector-shaped ink.
    yy,xx=np.where(m);h,w=m.shape;fg=np.all(zone==target,axis=2);candidates=np.ones_like(fg)
    for k in np.linspace(0,len(xx)-1,min(90,len(xx)),dtype=int):candidates &= np.roll(fg,(-yy[k],-xx[k]),axis=(0,1))
    matches=[]
    for y,x in zip(*np.where(candidates)):
        if y+h<=fg.shape[0] and x+w<=fg.shape[1] and np.array_equal(fg[y:y+h,x:x+w],m):matches.append([int(x),int(y)])
    if require_cost:req(len(matches)==1,'irreversible-cost line absent from actual tooltip pixels');return {'text':warn,'start_xy':matches[0],'pixels':int(m.sum()),'font_sha256':hashlib.sha256(Path(zipfont).read_bytes()).hexdigest()}
    return matches

def diff_out(old,new):
    oldmap={r['url']:r for r in old.cards};changed=[];same=[];visual_same_files=[]
    for r in new.cards:
        p='docs/frost-v05/art-previews/renders/'+r['url'];actual=new.read(p);req(hashlib.sha256(actual).hexdigest()==r['sha256'],'wrong advertised original '+p);prev=oldmap[r['url']];req((prev['width'],prev['height'])==(r['width'],r['height']),'resized original '+p)
        if prev['sha256']==r['sha256']:same.append(int(r['id']));continue
        a=np.asarray(Image.open(io.BytesIO(old.read(p))).convert('RGB'));b=np.asarray(Image.open(io.BytesIO(actual)).convert('RGB'));m=np.any(a!=b,axis=2);y,x=np.where(m)
        if len(x):changed.append({'n':int(r['id']),'rgb_pixels_changed':len(x),'bbox':[int(min(x)),int(min(y)),int(max(x))+1,int(max(y))+1]})
        else:visual_same_files.append(int(r['id']))
    req(len(oldmap)==len(new.cards)==102,'incomplete candidate');return {'exact_original_ids':same,'same_decoded_different_encoding':visual_same_files,'changed':changed}

def run(root,unifont=None):
    old=Edition(root,PARENT);new=Edition(root);previous=old.all_lines(strict=False);current=new.all_lines();before=named_spots(previous,old.catalog);after=named_spots(current,new.catalog);req(all(r['contrast']<4.5 for r in before),'frozen parent must fail the original spots')
    cols=('plate','role','word','native_x','native_y','ink_px','observed_edges','contrast','under_ink','sample');tsv=io.StringIO();w=csv.writer(tsv,delimiter='\t',lineterminator='\n');w.writerow(cols)
    for row in current:w.writerow([round(row[v],5) if v in ('contrast','under_ink') else row[v] for v in cols]);
    spots=io.StringIO();w=csv.writer(spots,delimiter='\t',lineterminator='\n');w.writerow(['plate','actual text','old ink xy/paper xy/colors','old ratio','new ink xy/paper xy/colors','new ratio']);
    for a,b in zip(before,after,strict=True):
        req((a['plate'],a['word'])==(b['plate'],b['word']),'spot identity changed');w.writerow([a['plate'],a['word'],a['sample'],round(a['contrast'],5),b['sample'],round(b['contrast'],5)])
    raw=(root/(D+'evidence/fin-climate-source.json')).read_bytes()
    req(hashlib.sha256(raw).hexdigest()==new.catalog['climate_sha256']=='311d90fddeafed46d6683ba15f89a0035fd674395f18d414d5085c3ac87fd8b7','unverified frozen BIO file')
    truth=json.loads(raw);facts=semantics(new,current,truth);failures={}
    def expect(label,call,error):
        try:call()
        except ValueError as exc:
            req(error in str(exc),'negative failed for different reason: '+str(exc));failures[label]=str(exc)
        else:raise ValueError('negative accepted: '+label)
    expect('low-contrast glyph and matching forged color metadata',lambda:new.all_lines(corrupt=True),'observed paper contrast')
    wrong=[dict(r) for r in current];next(r for r in wrong if r['state']=='3' and r['role']=='key_example' and r['scale']==1)['word']='橡树苗';expect('cross-pool chapter example',lambda:semantics(new,wrong,truth),'cross-pool')
    empty=[dict(r) for r in current];[r.update(native_x=36) for r in empty if r['state']=='catalog:bloom' and r['role'] in ('catalog_key','catalog_biome')];expect('both rows on one leaf',lambda:semantics(new,empty,truth),'empty or unbalanced')
    split=[dict(r) for r in current];next(r for r in split if r['state']=='1' and r['word']=='不返还核心。' and r['scale']==1)['native_y']+=14;expect('warning moved away from action',lambda:semantics(new,split,truth),'action and cost not adjacent')
    tooltip_result=None
    if unifont:
        tooltip_result=tooltip(root,unifont);expect('missing tooltip warning pixels',lambda:tooltip(root,unifont,blank=True),'cost line absent')
    return {'parent':PARENT,'frozen_contract':BIO,'complete_spreads':len(set(r['state'] for r in current)),'original_book_images':len(set(r['plate'] for r in current)),'printed_lines_at_both_scales':len(current),'actual_stroke_pixels':sum(r['ink_px'] for r in current),'observed_edge_pairs':sum(r['observed_edges'] for r in current),'worst_observed_adjacent':min(r['contrast'] for r in current),'worst_real_substrate':min(r['under_ink'] for r in current),'old_54_range':[min(r['contrast'] for r in before),max(r['contrast'] for r in before)],'new_54_range':[min(r['contrast'] for r in after),max(r['contrast'] for r in after)],'previously_failing_images':len(set(r['plate'] for r in before)),'index_and_warning':facts,'actual_tooltip_glyphs':tooltip_result,'negative_controls':failures,'all_original_assets':diff_out(old,new)},tsv.getvalue(),spots.getvalue()
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--root',default=ROOT,type=Path);p.add_argument('--unifont',type=Path);p.add_argument('--out-dir',type=Path);a=p.parse_args();j,tsv,spots=run(a.root,a.unifont)
    if a.out_dir:
        a.out_dir.mkdir(parents=True,exist_ok=True);(a.out_dir/'fin-print.json').write_text(json.dumps(j,ensure_ascii=False,indent=2)+'\n');(a.out_dir/'fin-all-printed-lines.tsv').write_text(tsv);(a.out_dir/'fin-54-spots.tsv').write_text(spots)
    print(json.dumps({k:j[k] for k in ('complete_spreads','original_book_images','printed_lines_at_both_scales','actual_stroke_pixels','worst_observed_adjacent','old_54_range','new_54_range','negative_controls')},ensure_ascii=False,indent=2))
