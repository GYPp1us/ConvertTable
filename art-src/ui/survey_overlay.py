"""Render the sample world's projected observation layer, not a simulated server measurement.

Coordinates of the gaps and frontiers come from the same 3-D scene that generated
the two unobserved images. No screen-coordinate positions are authored by hand.
"""
from pathlib import Path
import json
from PIL import Image,ImageDraw,ImageChops
BOX=Image.Resampling.BOX
NN=Image.Resampling.NEAREST

def evidence_dir(proofs):
    return proofs.parents[2]/'reviews/art-assets/evidence'

def observation(proofs,state,mode,k):
    d=evidence_dir(proofs)
    outer=json.loads((d/'survey-world.json').read_text())[state];facts=outer['views']['raised' if mode=='raised' else 'held']
    filename=f'survey-{state}-'+('raised-world.png' if mode=='raised' else 'world.png')
    size=(440*k,250*k);base=Image.open(d/filename).convert('RGBA').resize(size,BOX)
    if mode=='stowed':return base
    if mode not in ('raised','held'):raise ValueError(mode)
    # In optics mode the rim is read from the actual shipped texture. Low
    # opacity at the sides prevents hiding the very places the tool must reveal.
    if mode=='raised':
        # derive root independent of checkout name
        tex=proofs
        while not (tex/'src/main/resources').is_dir():
            if tex==tex.parent:raise ValueError('checkout not found')
            tex=tex.parent
        tex=tex/'src/main/resources/assets/convert_table/textures/item/optics/intuitus_oguna_aperture.png'
        ink=Image.open(tex).convert('RGBA').resize(size,NN)
        ink.putalpha(ink.getchannel('A').point(lambda a:round(a*.18)))
        base.alpha_composite(ink)
    color=[(127,184,190,209),(89,161,158,216),(167,193,144,222)]
    overlay=Image.new('RGBA',size);dr=ImageDraw.Draw(overlay)
    def point(p):return tuple(round(v*k) for v in p)
    for i,series in enumerate(facts['frontiers']):
        for a,b in series:
            xy=[point(a),point(b)]
            dr.line(xy,fill=(12,33,38,160),width=2*k)
            dr.line(xy,fill=color[i],width=k)
    for gap in facts['gaps']:
        corners=[point(p) for p in gap['corners']]
        for i,b in enumerate(corners):
            a=corners[(i-1)%4];c=corners[(i+1)%4]
            def end(t):return tuple(round(v+(t[j]-v)*.26) for j,v in enumerate(b))
            shape=[end(a),b,end(c)]
            dr.line(shape,fill=(30,16,24,230),width=3*k,joint='curve')
            dr.line(shape,fill=(244,99,91,255),width=2*k,joint='curve')
    return Image.alpha_composite(base,overlay)
