"""Generate the integrated visual index. The optional anonymous directory contains only the viewer and numbered original images."""
import argparse,hashlib,json,shutil
from pathlib import Path
from PIL import Image

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
VIEW=ROOT/"docs/frost-v05/art-previews/renders"
B={
 "comparison-three-works":"新旧器物同景","collection-day":"日光 · 正面","collection-night":"夜光 · 正面","collection-rake":"侧光 · 斜视","collection-rear":"背面",
 "states-origo_bjorda":"万物复根 · 四种状态","states-origo_bjorda-climates":"万物复根 · 三种气候","states-limen_buvega":"恍惚彼端 · 两种状态",
 "states-litura_andasa":"大地伤痕 · 断面与旋转","states-lux_liosa":"白日照临 · 两种状态","states-recessus_flota":"声形渐远 · 三种状态",
 "states-vallum_herma":"坚石冰寒 · 两种状态","states-venatus_vidima":"逐猎无终 · 三种状态","facing-and-fracture":"朝向与断口","inventory-scale":"物品栏尺度",
 "hotbar-native-1x":"原生像素 · 快捷栏","family-day":"五座旧桌和八件新作 · 日光","family-night":"五座旧桌和八件新作 · 夜色"}
I={"01-family":"同景 · 道具与旧转换桌","02-held":"手持尺度","03-escort":"灵体 · 日照、夜色与回身","04-hover":"物品说明 · 两例","05-sequences":"粒子序列","06-sight":"观察与举镜","07-inventory":"物品栏 · 深浅底"}
U={"rite-ready":"雪巅起仪 · 就绪","rite-missing":"雪巅起仪 · 条件不足","climate-healthy":"生态 · 健康","climate-strained":"生态 · 紧张","climate-withering":"生态 · 萎缩","axis-overflow":"气候 · 轴翻页",
 "harvest-working":"自动收获 · 工作","harvest-paused":"自动收获 · 暂停","harvest-full":"自动收获 · 已满","survey-leak-stowed":"收镜 · 两处实际缺口","survey-leak":"持镜 · 漏口","survey-leak-raised":"举镜 · 漏口","survey-sealed-stowed":"收镜 · 完整墙面","survey-sealed":"持镜 · 无漏口","survey-sealed-raised":"举镜 · 无漏口",
 **{"book-"+str(i):"羊皮纸图录 · "+v for i,v in enumerate(["雪巅起仪","牵引种核","三圈密封","气候与触媒","阵石与转运"],1)}}

def listing():
    pairs=[]
    for k,v in B.items():pairs.append(("方块","blocks/"+k+".png",v))
    for k,v in I.items():
        pairs.append(("道具与灵体",next((VIEW/"items").glob(k+".*")).relative_to(VIEW).as_posix(),v))
    for k,v in [("field/day","野外 · 日光"),("field/night","野外 · 夜间"),("field/overlook","野外 · 俯视"),("field-views","同场机位"),("states","控件状态")]:
        pairs.append(("界面","ui/"+k+".png",v))
    for k,v in U.items():
        for s,label in [("", "原生"),("-2x","双倍")]:
            pairs.append(("界面","ui/plates/"+k+s+".png",v+" · "+label))
    guide=json.loads((ROOT/"art-src/ui/guide-catalog.json").read_text())
    for pool in guide["pools"]:
        for suffix,label in [("", "原生"),("-2x","双倍")]:
            pairs.append(("界面","ui/plates/book-catalog-"+pool["pool"]+suffix+".png","触媒对照 · "+pool["landform_label"]+" / "+pool["title"]+" · "+label))

    files={p.relative_to(VIEW).as_posix() for sub in ["blocks","items","ui"] for p in (VIEW/sub).rglob("*") if p.suffix in (".png",".webp")}
    assert {p for _,p,_ in pairs}==files
    result=[]
    for i,(group,url,label) in enumerate(pairs,1):
        src=VIEW/url
        with Image.open(src) as im:w,h=im.size
        result.append({"id":f"{i:02d}","group":group,"label":label,"url":url,"width":w,"height":h,
          "sha256":hashlib.sha256(src.read_bytes()).hexdigest(),"bytes":src.stat().st_size})
    return result
def page(cards):
    details=[{k:v for k,v in c.items() if k not in ("bytes","sha256")} for c in cards]
    return (HERE/"reviewer.html").read_text().replace("__CARDS__",json.dumps(details,ensure_ascii=False,separators=(",",":")))
def build(anonymous=None):
    cards=listing();(VIEW/"index.html").write_text(page(cards));(HERE/"evidence/plates.json").write_text(json.dumps(cards,indent=2,ensure_ascii=False)+"\n")
    if anonymous:
        anonymous.mkdir(parents=True,exist_ok=True);(anonymous/"images").mkdir(exist_ok=True)
        for c in cards:
            src=VIEW/c["url"];c["url"]="images/"+c["id"]+src.suffix
            shutil.copyfile(src,anonymous/c["url"])
        (anonymous/"index.html").write_text(page(cards))
    return cards
if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument("--anonymous",type=Path);args=parser.parse_args()
    print(len(build(args.anonymous)),"complete image plates")
