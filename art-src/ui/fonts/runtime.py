"""Render from the actual Minecraft bitmap provider assets and its advance rule."""
import json
from pathlib import Path
from PIL import Image,ImageColor
NN=Image.Resampling.NEAREST
class NativeGlyph:
    def __init__(self,asset,size):
        self.size=size;self.root=asset;self.cells={}
        d=json.loads((asset/f'font/snowline_{size}.json').read_text())
        self.space=d['providers'][0]['advances'][' ']
        b=d['providers'][1];a=asset/'textures'/(b['file'].split(':')[1]);self.im=Image.open(a).convert('RGBA')
        assert b['height']==size and self.im.width%size==0
        for y,row in enumerate(b['chars']):
            for x,c in enumerate(row):
                if c=='\0':continue
                crop=self.im.crop((x*size,y*size,(x+1)*size,(y+1)*size)).getchannel('A');bbox=crop.getbbox()
                # Vanilla bitmap glyph advance: rightmost nontransparent
                # texel + 1; use the same cell-origin width as the codec.
                assert bbox is not None;self.cells[c]=(crop.crop((0,0,bbox[2],size)),bbox[2]+1)
    def one(self,c):
        if c==' ':return None,self.space
        if c=='　':return None,self.size
        if c not in self.cells:raise ValueError(f'missing curated glyph {c!r} in {self.size}px')
        return self.cells[c]
    def width(self,s):return sum(self.one(c)[1] for c in s)
    def wrap(self,s,w):
        rows=['']
        for c in s:
            current=rows[-1]
            if current and self.width(current+c)>w:
                # no orphan punctuation at the start of a line
                if c in '，。、；：！？）' and len(current)>1:
                    rows[-1]=current[:-1];rows.append(current[-1]+c)
                else:rows.append(c)
            else:rows[-1]+=c
        return rows
    def put(self,im,xy,s,col,k=1):
        mask=Image.new('L',(max(1,self.width(s)),self.size));x=0
        for c in s:
            g,advance=self.one(c)
            if g is not None:mask.paste(g,(x,0))
            x+=advance
        if k!=1:mask=mask.resize((mask.width*k,mask.height*k),NN)
        sheet=Image.new('RGBA',mask.size,ImageColor.getrgb(col)+(255,));sheet.putalpha(mask)
        im.alpha_composite(sheet,tuple(round(v*k) for v in xy))
