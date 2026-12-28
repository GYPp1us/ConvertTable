"""Assemble the standalone Folio edition. Images are lossless RGB-equivalent WebP.

python3 art-src/ui/edition.py /tmp/frost-ui-edition  (choose an empty directory)
"""
import argparse,hashlib,json,shutil,zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from PIL import Image
H=Path(__file__).resolve().parent;R=H.parents[1];D=R/'docs/frost-v05/art-previews/renders/ui';A=R/'src/main/resources/assets/convert_table/textures/gui/frost'
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('out',type=Path);args=p.parse_args();out=args.out.resolve();(out/'plates').mkdir(parents=True,exist_ok=True)
    def convert(src):
        name=src.relative_to(D).with_suffix('.webp');dst=out/name;im=Image.open(src).convert('RGB');im.save(dst,format='WEBP',lossless=True,method=4)
        if im.tobytes()!=Image.open(dst).convert('RGB').tobytes():raise ValueError('image was not lossless '+str(name))
    with ThreadPoolExecutor(max_workers=2) as pool:list(pool.map(convert,sorted((D/'plates').glob('*.png'))+[D/'field-views.png',D/'states.png']))
    site=(D/'index.html').read_text().replace("const EXT='png';","const EXT='webp';").replace('.png"', '.webp"').replace('槽位、文字和控件坐标</a>','槽位、文字和控件坐标</a><a href="frost-ui-kit.zip" download>下载像素源稿与纹理</a>')
    (out/'index.html').write_text(site)
    for n in ['ui_layout_coords.json','typesetting.json']:shutil.copy2(D/n,out/n)
    with zipfile.ZipFile(out/'frost-ui-kit.zip','w',zipfile.ZIP_DEFLATED) as z:
        files=sorted(A.rglob('*.png'))+sorted(f for f in H.glob('*') if f.is_file())+[D/'ui_layout_coords.json']
        for f in files:
            name=str(f.relative_to(R));info=zipfile.ZipInfo(name,(2026,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;z.writestr(info,f.read_bytes())
    total=sum(f.stat().st_size for f in out.rglob('*') if f.is_file())
    if total>8*1024*1024:raise ValueError('set exceeds Folio upload ceiling')
    print('34 lossless proof images; portable edition:',total,'bytes')
if __name__=='__main__':main()
