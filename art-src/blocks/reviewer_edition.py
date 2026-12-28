"""Build a portable, credential-free Folio review edition; no network or publication."""
from pathlib import Path
from html import escape
from hashlib import sha256
from zipfile import ZipFile,ZIP_DEFLATED
import argparse,json
from PIL import Image

CSS="""*{box-sizing:border-box}html{color-scheme:light}body{margin:0;background:#e5e8e4;color:#172925;font:16px/1.5 system-ui,sans-serif}header,main,footer{max-width:1440px;margin:auto;padding:1.3rem clamp(14px,4.5vw,72px)}header{padding-top:2.4rem}p{margin:.25rem 0;color:#52645c}h1{margin:.2rem 0;font:normal clamp(42px,7vw,92px)/1.14 Georgia,serif;letter-spacing:-.04em}h2{font:normal clamp(28px,3.5vw,48px)/1.2 Georgia,serif;margin:1.4em 0 .4em}nav{display:flex;flex-wrap:wrap;gap:8px 25px;margin:1.15rem 0}a{color:inherit;text-underline-offset:4px}a:focus-visible{outline:3px solid #34797c;outline-offset:3px}figure{margin:0 0 1.5rem}figure img{display:block;width:100%;height:auto}figcaption{padding:.35rem 0;color:#40574f}ul{line-height:1.9;padding-left:1.3em}.pair{display:grid;grid-template-columns:1fr 1fr;gap:min(2.5vw,34px)}hr{border:0;border-top:1px solid #aebbb1}footer{padding-bottom:3rem}small{color:#52645c;overflow-wrap:anywhere}@media(max-width:700px){.pair{display:block}header{padding-top:1rem}header,main,footer{padding-left:12px;padding-right:12px}}"""
def main(root,out):
    same=root/'docs/frost-v05/art-previews/renders/blocks';sd=root/'art-src/blocks';out.mkdir(parents=True,exist_ok=True)
    media=out/'plates';media.mkdir(exist_ok=True);images={}
    for p in same.glob('*.png'):
        if p.stem=='hotbar-native-1x':
            (media/p.name).write_bytes(p.read_bytes());images[p.stem]='plates/'+p.name;continue
        im=Image.open(p).convert('RGB');im.thumbnail((2000,1780),Image.Resampling.LANCZOS);name=p.stem+'.webp';im.save(media/name,'WEBP',quality=86,method=5);images[p.stem]='plates/'+name
    diagnostic=root/'docs/frost-v05/reviews/art-assets/evidence/surface-register.png'
    tech=out/'technical';tech.mkdir(exist_ok=True)
    (tech/diagnostic.name).write_bytes(diagnostic.read_bytes())
    images['surface-register']='technical/'+diagnostic.name
    def fig(k,caption):
        v=images[k];return f'<figure><a href="{v}"><img loading="lazy" src="{v}" alt="{escape(caption)}"></a><figcaption>{escape(caption)}</figcaption></figure>'
    def doc(t,body):
        return '<!doctype html><html lang="zh-Hans"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>'+t+'</title><style>'+CSS+'</style>'+body+'</html>'
    b='<header><p>ConvertTable</p><h1>雪巅形录</h1><nav><a href="#light">昼夜</a><a href="#states">形态</a><a href="#faces">朝向</a><a href="materials.html">材质与源文件</a></nav></header><main>'
    b+=fig('comparison-three-works','Origo Bjorda / Limen Buvega / 原有黑金转换桌。')+fig('family-day','五座旧桌与八个新作 · 同光同尺度')+fig('family-night','同一相机 · 夜色')
    b+='<h2 id="light">昼夜</h2>'+fig('collection-day','日光')+fig('collection-night','弱光')+'<div class="pair">'+fig('collection-rear','背面')+fig('collection-rake','第二视角')+'</div>'
    b+='<h2 id="states">形态与气候</h2>'
    b+=fig('states-origo_bjorda','Origo Bjorda · 四态')+fig('states-origo_bjorda-climates','Origo Bjorda · 扩张期的三种气候')
    b+='<div class="pair">'
    for k,t in [('limen_buvega','Limen Buvega'),('lux_liosa','Lux Liosa'),('recessus_flota','Recessus Flota'),('vallum_herma','Vallum Herma'),('venatus_vidima','Venatus Vidima'),('litura_andasa','Litura Andasa')]:
        b+=fig('states-'+k,t)
    b+='</div><h2 id="faces">朝向与格位</h2>'+fig('facing-and-fracture','同一台相机下的四朝向与四种断口。')+fig('inventory-scale','26.4.1 快捷栏 · 原尺寸与放大对照。')+'</main><footer><hr><a href="materials.html">材质与源文件</a><p><small>三维图为实际模型的离屏渲染；快捷栏为原版界面格位模拟。</small></p></footer>'
    (out/'index.html').write_text(doc('雪巅形录',b))
    evidence=out/'evidence';evidence.mkdir(exist_ok=True)
    for f in [*sorted(sd.glob('*-results.json')),same/'proof-index.json']:
        (evidence/f.name).write_bytes(f.read_bytes())
    zip_path=out/'editable-and-runtime.zip';files=[]
    art_roots=[sd,root/'src/main/resources/assets/convert_table/models/block/frost',root/'src/main/resources/assets/convert_table/textures/block/frost',root/'src/main/resources/assets/convert_table/blockstates/frost']
    with ZipFile(zip_path,'w',compression=ZIP_DEFLATED,compresslevel=9) as z:
        z.writestr("ARCHIVE-README.md","# 雪巅方块 · 可编辑工程与运行时资源\n\n解压至冻结基线的仓库根目录。打开 art-src/blocks/README.md 查看接入、纯离线复验和高清图集重建命令。此小包仅包含源与运行时资源；本次图集在同一私有交付的首页，高清原图在完整归档。\n")
        for tree in art_roots:
            for f in sorted(tree.rglob('*')):
                if f.is_file() and '__pycache__' not in f.parts and f.suffix not in ('.pyc','.log'):
                    z.write(f,f.relative_to(root).as_posix());files.append(f)
    digest=sha256(zip_path.read_bytes()).hexdigest()
    b='<header><a href="index.html">← 雪巅形录</a><h1>材质与源文件</h1></header><main>'+fig('surface-register','Albedo / normal XY 与 AO / 材质 / 自发光。')+'<p><a href="editable-and-runtime.zip" download>下载完整可编辑工程、运行时资源与复验脚本</a></p><p><small>'+digest+'</small></p><h2>复验范围</h2><ul><li>原版 26.4.1 实际解码 49 份模型、8 个分派和 90 张贴图，23,040 个像素逐个比较。</li><li>Blockbench 5.2.4 实打开 23/23 个编辑工程及原生 Java 模型。</li><li>Blender Cycles 离屏昼夜比较；游戏注册后实机、Bliss、Photon 尚未验收。</li></ul></main>'
    b+='<footer><hr><nav>'+''.join('<a href="evidence/'+f.name+'">'+f.stem+'</a>' for f in sorted(evidence.glob('*.json')))+'</nav></footer>'
    (out/'materials.html').write_text(doc('材质与源文件',b))
    print('pack:',len(files),'source files;',sum(f.stat().st_size for f in out.rglob('*') if f.is_file()),'bytes before ZIP')
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--repo',type=Path,required=True);p.add_argument('--out',type=Path,required=True);a=p.parse_args();main(a.repo.resolve(),a.out.resolve())
