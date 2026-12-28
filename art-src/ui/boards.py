"""Cut parallel, unlabeled comparisons from the actual archived renders."""
from pathlib import Path
from PIL import Image
H=Path(__file__).resolve().parents[2]/'docs/frost-v05/art-previews/renders/ui'
def cut(slug,w,h,where):
    im=Image.open(H/'plates'/(slug+'-2x.png')).convert('RGB')
    total={'rite':(176,166),'climate':(196,192),'harvest':(176,158)}[slug.split('-')[0]]
    left=(440-total[0])//2*2;top=(250-total[1])//2*2
    return im.crop((left,top,left+w*2,top+h*2))
def make():
    out=Image.new('RGB',(1224,527),'#202725')
    groups=[(176,73,12,['rite-ready','rite-missing']), (196,96,165,['climate-healthy','climate-strained','climate-withering']), (176,65,373,['harvest-working','harvest-paused','harvest-full'])]
    for w,h,y,states in groups:
        for i,key in enumerate(states):
            out.paste(cut(key,w,h,y),((1224-(w*2*len(states)+12*(len(states)-1)))//2+i*(w*2+12),y))
    out.save(H/'states.png',optimize=True)
    out=Image.new('RGB',(1056,205),'#202725')
    for i,f in enumerate(('day','night','overlook')):
        im=Image.open(H/'field'/(f+'.png')).convert('RGB').resize((346,197),Image.Resampling.LANCZOS);out.paste(im,(3+i*352,4))
    out.save(H/'field-views.png',optimize=True)
if __name__=='__main__':make()
