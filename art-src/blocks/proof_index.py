"""Manifest and process checks over the actual saved review images, separate from model checks."""
import argparse,hashlib,json
from pathlib import Path
from PIL import Image
import numpy as np
from plates import REP
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def test(root):
    files=list(root.glob('*.png'));assert len(files)==18,(len(files),[f.name for f in files])
    s={}
    for p in sorted(files):
        with Image.open(p) as im:
            im.verify()
        with Image.open(p) as im:
            if p.name!='hotbar-native-1x.png':assert min(im.size)>=400,p.name
            else:assert im.size==(182,22)
            assert im.getbbox()
            s[p.name]={'width':im.width,'height':im.height,'bytes':p.stat().st_size,'sha256':digest(p)}
    return s
def render_test(raw):
    count=0;ratios={}
    for name,k in REP.items():
        day=Image.open(raw/(name+'--'+k+'--day.png')).convert('RGBA');night=Image.open(raw/(name+'--'+k+'--night.png')).convert('RGBA')
        a,b=np.array(day),np.array(night);mask=(a[:,:,3]>=254)&(b[:,:,3]>=254);assert mask.sum()>5000
        w=np.array([.2126,.7152,.0722]);dr=(a[:,:,:3]@w)[mask].mean();nr=(b[:,:,:3]@w)[mask].mean()
        assert dr>nr*1.16,(name,dr,nr)
        ratios[name]=round(float(nr/dr),4);count+=1
    files=list(raw.glob('*.png'));assert len(files)==78,len(files)
    return {'source_frames':len(files),'front_day_night_checks':count,'masked_night_to_day_luma_ratio':ratios,
            'original_black_gold_model_sha256':'09d10c70a09e3bf336b859465a21da5bf5e12a7adf3ff7b0c368e383c3877241'}
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--raw',type=Path,required=True);p.add_argument('--published',type=Path,required=True);a=p.parse_args()
    result={**render_test(a.raw),'files':test(a.published)}
    (a.published/'proof-index.json').write_text(json.dumps(result,indent=2)+'\n')
