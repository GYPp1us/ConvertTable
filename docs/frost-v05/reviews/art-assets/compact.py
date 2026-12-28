"""Self-contained compact Folio edition. Keep all native UI and diagnostic RGB pixels.

Repeated GUI backgrounds use independently verified lossless base + patch
composites; photography stays native-size, with clearly disclosed WebP encoding.
The offline original edition never uses patches or lossy recompression.
"""
import argparse,io,json,shutil,hashlib
from pathlib import Path
import numpy as np
from PIL import Image
from edition import HERE,VIEW,listing,page

def enc(im,lossless=False,q=89):
    b=io.BytesIO();im.save(b,format="WEBP",lossless=lossless,quality=q,method=6 if lossless else 5,exact=True);return b.getvalue()

def make(out):
    cards=listing();out.mkdir(parents=True,exist_ok=True);(out/"images").mkdir(exist_ok=True)
    receipts=[];bases={}
    for c in cards:
        src=VIEW/c["url"];target=out/"images"/(c["id"]+".webp");name=c["url"];url="images/"+target.name
        with Image.open(src) as original:
            pixels=original.convert("RGB");expected=np.array(pixels)
            critical=("/plates/" in name or name in ("items/04-hover.png","items/05-sequences.png","items/07-inventory.png","ui/states.png","blocks/hotbar-native-1x.png","blocks/inventory-scale.png"))
            rgba=pixels.convert("RGBA");raw_sha=hashlib.sha256(rgba.tobytes()).hexdigest()
            best=None
            if src.suffix==".webp":blob=src.read_bytes()
            else:blob=enc(pixels,critical)
            if critical and "/plates/" in name:
                peers=bases.setdefault(pixels.size,[])
                measures=[]
                for ref,ref_pixels in peers:
                    diff=np.any(expected!=ref_pixels,axis=2);changed=int(diff.sum())
                    ys,xs=np.where(diff)
                    if not changed:
                        measures=[(0,ref,ref_pixels,None,None)];break
                    bbox=(int(xs.min()),int(ys.min()),int(xs.max())+1,int(ys.max())+1)
                    measures.append((changed,ref,ref_pixels,diff,bbox))
                # Compare the two nearest backgrounds by actual encoded size.
                for changed,ref,ref_pixels,diff,bbox in sorted(measures,key=lambda row:row[0])[:2]:
                    if changed==0:
                        continue
                    l,t,r,b=bbox
                    patch=np.zeros((b-t,r-l,4),dtype=np.uint8);mask=diff[t:b,l:r]
                    patch[:,:,:3][mask]=expected[t:b,l:r][mask];patch[:,:,3]=mask*255
                    packed=enc(Image.fromarray(patch),True)
                    if len(packed)+200<len(blob):
                        check=Image.open(io.BytesIO(packed)).convert("RGBA")
                        recon=Image.fromarray(ref_pixels).convert("RGBA");recon.alpha_composite(check,(l,t))
                        assert np.array_equal(np.asarray(recon.convert("RGB")),expected)
                        blob=packed;best=(ref,bbox)
                if best is None:peers.append((url,expected.copy()))
            target.write_bytes(blob)
            if best:
                base,bbox=best;c["base"]=base;c["crop"]=list(bbox);restored=pixels
            else:
                restored=Image.open(target).convert("RGB");assert restored.size==pixels.size
            delta=np.abs(expected.astype(np.int16)-np.asarray(restored,dtype=np.int16))
            identical=not bool(np.any(delta))
            if critical:assert identical
            if identical:c["rgba_sha256"]=raw_sha
            receipts.append({"id":c["id"],"dimensions_unchanged":True,"decoded_rgb_identical":identical,
              "encoded_bytes":target.stat().st_size,"mean_abs_rgb_delta":round(float(delta.mean()),4),
              "lossless_base_patch":bool(best)})
        c["url"]=url
    (out/"index.html").write_text(page(cards))
    return {"plates":len(cards),"total_image_bytes":sum(c["encoded_bytes"] for c in receipts),
      "exact_rgb_plates":sum(c["decoded_rgb_identical"] for c in receipts),"lossless_composited_plates":sum(c["lossless_base_patch"] for c in receipts),"individually_checked":receipts}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("--out",required=True,type=Path);p.add_argument("--receipt",type=Path);a=p.parse_args();r=make(a.out)
    if a.receipt:a.receipt.write_text(json.dumps(r,indent=2)+"\n")
    print(r["plates"],r["total_image_bytes"],r["exact_rgb_plates"],r["lossless_composited_plates"])
