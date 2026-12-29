"""Frost UI scoped bitmap provider from the licensed Fusion Pixel 10/12px releases.

No resizing takes place. The recorded subset is sufficient to deterministically
rebuild both game atlases without external fonts. Normal Minecraft font is the
fallback only for text outside the curated set.
"""
from pathlib import Path
import argparse,json,hashlib,zipfile,re
from PIL import Image,ImageDraw
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[2]
A=Path('src/main/resources/assets/convert_table')
RELEASE='2026.11.10'
SHA={10:'6b74cde56dd6be78b6bba67a4b839b5c5afd10bb231d73158b49359389f57060',12:'fce624869a7ddc228b45173d8a9f9a3a7a7f3e86ad8008d23d5611218d608f08'}
def dump(p,data):p.parent.mkdir(parents=True,exist_ok=True);p.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n')
def glyphs(data,size,wanted):
    lines=data.decode('utf8').splitlines();got={};ascent=9 if size==10 else 10
    for i,line in enumerate(lines):
        if not line.startswith('ENCODING '):continue
        cp=int(line.split()[1])
        if cp not in wanted or cp in (32,0x3000):continue
        while not lines[i].startswith('BBX '):i+=1
        w,h,x,y=map(int,lines[i].split()[1:]);i+=2
        mask=[[0]*size for _ in range(size)];top=ascent-y-h
        for j in range(h):
            row=bytes.fromhex(lines[i+j]);bits=int.from_bytes(row,'big')
            for k in range(w):
                if bits>>(len(row)*8-1-k)&1:
                    xx,yy=x+k,top+j
                    assert 0<=xx<size and 0<=yy<size,(size,cp,xx,yy)
                    mask[yy][xx]=1
        if not any(map(any,mask)):continue
        got[chr(cp)]=[''.join(str(x) for x in line) for line in mask]
    missing=wanted-{ord(x) for x in got}-{32,0x3000}
    if missing:raise ValueError(f'{size}px missing '+''.join(map(chr,sorted(missing))))
    return got
def gather():
    paths=[HERE.parent/'proof.py',HERE.parent/'forest_book.json',HERE.parent/'guide-catalog.json']
    # Curated visual strings comprise both languages, numerals, and genuine
    # punctuation. Whitespace other than the word space is not a glyph.
    chars=set(range(33,127))|{32,0x2192,0x2190,0x00B7,0x3001,0x3002,0xFF1A,0xFF0C,0xFF1B,0xFF08,0xFF09,0x00D7}
    for p in paths:
        chars.update(ord(c) for c in p.read_text() if 0x2e80<=ord(c)<=0x9fff or c in '→←·，。：；！？、（）√×')
    # Adding a warning or a handbook spread must not delete a previously
    # shipped glyph still referenced by an integration or translation.
    for n in (10,12):
        prior=HERE/f'glyphs-{n}.json'
        if prior.is_file():chars.update(ord(c) for c in json.loads(prior.read_text())['glyphs'])
    return chars
def extract(upstream):
    wanted=gather();licenses={}
    for size in (10,12):
        p=upstream/f'fusion-pixel-font-{size}px-monospaced-bdf-v{RELEASE}.zip'
        with zipfile.ZipFile(p) as z:
            name=next(n for n in z.namelist() if n.endswith('-zh_hans.bdf'));dat=z.read(name)
            assert hashlib.sha256(dat).hexdigest()==SHA[size]
            subset=glyphs(dat,size,wanted)
            dump(HERE/f'glyphs-{size}.json',{'size':size,'source':f'https://github.com/TakWolf/fusion-pixel-font/releases/tag/{RELEASE}','source_bdf_sha256':SHA[size], 'glyphs':subset})
            for n in z.namelist():
                if n.lower().endswith(('ofl.txt','license.txt')):licenses[n]=z.read(n).decode('utf8')
    (HERE/'OFL-and-notices.txt').write_text('\n\n'.join('----- '+n+' -----\n'+t for n,t in sorted(licenses.items())))
def rebuild(root):
    dst=root/A;rows={}
    for size in (10,12):
        src=json.loads((HERE/f'glyphs-{size}.json').read_text());glyphmap=src['glyphs'];chars=sorted(glyphmap);cols=24;nrow=(len(chars)+cols-1)//cols
        im=Image.new('RGBA',(cols*size,nrow*size));matrix=[]
        for i in range(nrow):
            row=chars[i*cols:(i+1)*cols];matrix.append(''.join(row)+chr(0)*(cols-len(row)))
        for i,c in enumerate(chars):
            rows0=glyphmap[c];assert len(rows0)==size
            x=(i%cols)*size;y=(i//cols)*size
            for j,st in enumerate(rows0):
                assert len(st)==size
                for k,bit in enumerate(st):
                    if bit=='1':im.putpixel((x+k,y+j),(255,255,255,255))
        tex=dst/f'textures/font/frost/snowline_{size}.png';tex.parent.mkdir(parents=True,exist_ok=True);im.save(tex,optimize=True)
        out=dst/f'font/snowline_{size}.json'
        dump(out,{'providers':[{'type':'space','advances':{' ':size//2,'　':size}},
              {'type':'bitmap','file':f'convert_table:font/frost/snowline_{size}.png','height':size,'ascent':(9 if size==10 else 10),'chars':matrix},
              {'type':'reference','id':'minecraft:default'}]})
        rows[size]={'source_glyphs':len(chars),'dimensions':list(im.size),'font_provider_sha256':hashlib.sha256(out.read_bytes()).hexdigest(),'atlas_sha256':hashlib.sha256(tex.read_bytes()).hexdigest(),'cell_px':size}
    p=dst/'font/frost/ofl-and-notices.txt';p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes((HERE/'OFL-and-notices.txt').read_bytes())
    return rows
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--upstream',type=Path);p.add_argument('--root',default=ROOT,type=Path);p.add_argument('--receipt',type=Path);a=p.parse_args()
    if a.upstream:extract(a.upstream)
    r=rebuild(a.root);print(json.dumps(r,ensure_ascii=False,indent=2))
    if a.receipt:dump(a.receipt,r)
