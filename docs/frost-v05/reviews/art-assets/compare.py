"""Compare two renders of the very same pose; the difference panel is not a photograph."""
import argparse,hashlib,json
from pathlib import Path
import numpy as np
from PIL import Image,ImageDraw,ImageFont

def run(before,after,out,receipt):
    a=np.array(Image.open(before).convert("RGB")); b=np.array(Image.open(after).convert("RGB"))
    assert a.shape==b.shape==(810,1080,3)
    d=np.abs(a.astype(np.int16)-b.astype(np.int16)); pix=d.max(axis=2)
    # Equal size crop centred on the staff and fingers. No separate normalisation.
    box=(285,190,817,626)
    ims=[Image.fromarray(v.astype(np.uint8)).crop(box) for v in (a,b,np.minimum(255,d*4))]
    board=Image.new("RGB",(3*532+24,436+42),(23,29,30));draw=ImageDraw.Draw(board)
    for i,(im,cap) in enumerate(zip(ims,["01  /  FROZEN INPUT","02  /  INTEGRATED","03  /  ABS RGB DIFFERENCE x4"])):
        x=i*(532+12);board.paste(im,(x,37));draw.text((x+10,11),cap,fill=(221,232,223))
    board.save(out,format="WEBP",quality=84,method=6)
    j={"frame":"staff_hand","full_dimensions":[1080,810],"samples":72,"denoised":False,"crop_ltrb":box,
       "before_sha256":hashlib.sha256(before.read_bytes()).hexdigest(),"after_sha256":hashlib.sha256(after.read_bytes()).hexdigest(),
       "render_settings":"Same camera, stage, seed and Cycles shader decoder; source meshes and texture channels vary.",
       "absolute_mean_rgb_255":float(d.mean()),"pixels_changed_any_byte":int((pix>0).sum()),
       "pixel_delta_max_over_8":int((pix>8).sum()),"num_pixels":int(pix.size),
       "note":"This is an image-change receipt, not an aesthetic score or a shader-specific conductor spectrum."}
    receipt.write_text(json.dumps(j,indent=2)+"\n");print(j)
if __name__=="__main__":
    a=argparse.ArgumentParser(description=__doc__)
    for arg in ("before","after","out","receipt"):a.add_argument(arg,type=Path)
    v=a.parse_args();run(v.before,v.after,v.out,v.receipt)
