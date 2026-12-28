"""Private web edition: fit a small Folio payload; never replace the lossless, numbered original edition.
All 32 GUI captures and diagnostic pixel plates use lossless encoding. Photographs retain their native dimensions."""
import argparse,io,json,shutil,zipfile
from pathlib import Path
import numpy as np
from PIL import Image
from edition import HERE,VIEW,listing,page

def make(out):
    cards=listing();out.mkdir(parents=True,exist_ok=True);(out/"images").mkdir(exist_ok=True)
    receipts=[]
    for c in cards:
        src=VIEW/c["url"];target=out/"images"/(c["id"]+".webp");name=c["url"]
        with Image.open(src) as original:
            pixels=original.convert("RGB")
            critical=("/plates/" in name or name in ("items/04-hover.png","items/05-sequences.png","items/07-inventory.png","ui/states.png","blocks/hotbar-native-1x.png","blocks/inventory-scale.png","blocks/surface-register.png"))
            if src.suffix==".webp":
                shutil.copyfile(src,target)
            elif critical:
                pixels.save(target,format="WEBP",lossless=True,method=6)
            else:
                pixels.save(target,format="WEBP",quality=82,method=5)
            with Image.open(target) as reduced:
                check=reduced.convert("RGB");assert check.size==pixels.size
                before=np.asarray(pixels,dtype=np.int16);after=np.asarray(check,dtype=np.int16)
                delta=np.abs(before-after)
                if critical:assert not np.any(delta)
                receipts.append({"id":c["id"],"dimensions_unchanged":True,"decoded_rgb_identical":not bool(np.any(delta)),
                  "encoded_bytes":target.stat().st_size,"mean_abs_rgb_delta":round(float(delta.mean()),4)})
        c["url"]="images/"+target.name
    (out/"index.html").write_text(page(cards))
    return {"plates":len(cards),"total_image_bytes":sum(c["encoded_bytes"] for c in receipts),"exact_rgb_plates":sum(c["decoded_rgb_identical"] for c in receipts),"individually_checked":receipts}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("--out",required=True,type=Path);p.add_argument("--receipt",type=Path);a=p.parse_args();r=make(a.out)
    if a.receipt:a.receipt.write_text(json.dumps(r,indent=2)+"\n")
    print(r["plates"],r["total_image_bytes"],r["exact_rgb_plates"])
