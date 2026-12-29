"""Rebuild every production texture and the pixel-exact layout contract.

python3 art-src/ui/build.py [--out REPOSITORY_ROOT]
No network, fonts, resampling, freestanding art generators or game installation.
"""
from PIL import Image, ImageDraw
from pathlib import Path
import argparse, json, math
from woodcuts import plates

HERE=Path(__file__).resolve().parent
ASSET=Path('src/main/resources/assets/convert_table/textures/gui/frost')
PROOF=Path('docs/frost-v05/art-previews/renders/ui')
C={'rim':'#192025','shade':'#242c30','deck':'#313b3e','face':'#364144','shine':'#5c6c6d','slit':'#171e22',
   'bone':'#aab5b5','vbone':'#b8c1bf','bone_hi':'#d3dcda','bone_lo':'#748383','copper':'#8b7353',
   'copper_hi':'#c6a97a','ox':'#67867a','aqua':'#9ce1dc','sand':'#cda97b','sepia':'#4e392a',
   'ink':'#332a24','light':'#f5efe0','light2':'#d7e1d9','dark':'#263034','warn':'#ffd297',
   'red':'#f3ae9d','ok':'#aad6b4'}
def color(s):return C.get(s,s)
def surface(w,h):return Image.new('RGBA',(w,h))
def box(im,x,y,w,h,c):
    if w>0 and h>0:ImageDraw.Draw(im).rectangle((x,y,x+w-1,y+h-1),fill=color(c))
def line(im,xy,c,width=1):ImageDraw.Draw(im).line(xy,fill=color(c),width=width)
def poly(im,xy,c):ImageDraw.Draw(im).polygon(xy,fill=color(c))
def skin(im,bottom):
    w,h=im.size
    def outline(inset,notch,c):
        x=inset;y=inset;r=w-1-inset;b=h-1-inset
        poly(im,[(x+notch,y),(r-notch,y),(r,y+notch),(r,b-notch),(r-notch,b),(x+notch,b),(x,b-notch),(x,y+notch)],c)
    outline(0,3,'rim');outline(1,3,'shine');outline(2,2,'shade');outline(3,1,'deck')
    # Continuous, broad calcite player-inventory slab; single intentional seam.
    box(im,3,bottom,w-6,h-bottom-4,'bone');box(im,3,bottom,w-6,1,'bone_hi')
    box(im,3,h-4,w-6,1,'bone_lo')
    for x,s in [(4,1),(w-5,-1)]:
        for y,t in [(3,1),(h-4,-1)]:
            line(im,[(x+6*s,y),(x+2*s,y),(x,y+2*t),(x,y+6*t)],'copper')
            line(im,[(x+5*s,y+t),(x+2*s,y+t),(x+s,y+2*t),(x+s,y+4*t)],'ox')
            box(im,x+s,y+t,1,1,'copper_hi')
def slot(im,x,y,style='bag'):
    # Bounds are 18 square; content starts (1,1), so an insert is exactly 16.
    bag=style=='bag'; p=['#687778','#647374','#cfd8d5','#879899'] if bag else ['#1a2024','#232b2d','#62716c','#3a4847']
    box(im,x,y,18,18,p[0]);box(im,x+1,y+1,16,16,p[1])
    line(im,[(x,y+17),(x+17,y+17),(x+17,y)],p[2]);box(im,x+1,y+1,1,1,p[3])
    if style in ('mould','dish','seal','imprint','crystal'):
        # Only corner shoulders and a tiny symbol under an empty insert.
        for xx,d in ((x,1),(x+17,-1)):
            for yy,e in ((y,1),(y+17,-1)):
                line(im,[(xx+3*d,yy),(xx,yy),(xx,yy+3*e)],'ox' if style!='dish' else 'copper')
        mark={'mould':'tablet','dish':'dish','seal':'bud','imprint':'leaf','crystal':'shard'}[style]
        glyph(im,x+5,y+5,mark,'#4c5b58')
def glyph(im,x,y,name,col):
    P={
      'check':['.......#','......##','.....##.','.#..##..','.####...','..##....'],
      'no':['........','..#..#..','...##...','...##...','..#..#..','........'],
      'warn':['...##...','..#..#..','.##.###.','##..#.##','#...#..#','########'],
      'pause':['........','.##.##..','.##.##..','.##.##..','.##.##..','........'],
      'play':['..#.....','..###...','..#####.','..#####.','..###...','..#.....'],
      'seal':['..####..','.#....#.','.#....#.','########','###..###','.######.'],
      'open':['...###..','..#...#.','..#.....','#######.','###.###.','.#####..'],
      'up':['...##...','..####..','.##..##.','#......#','........'],
      'down':['........','#......#','.##..##.','..####..','...##...'],
      'left':['....#...','...##...','..##....','.##.....','..##....','...##...','....#...'],
      'right':['..#.....','..##....','...##...','....##..','...##...','..##....','..#.....'],
      'tablet':['......#.','..#####.','.##..##.','.##..##.','.##..#..','.####...'],
      'dish':['........','..####..','.#....#.','#......#','.######.','..####..'],
      'bud':['...#....','..##.##.','..#####.','...###..','....#...','...##...'],
      'leaf':['.....##.','...####.','..##..#.','.##..#..','.####...','.#......'],
      'shard':['...#....','..###...','.##.##..','..###...','...#....'],
      'steady':['...##...','..#..#..','.#.##.#.','.#.##.#.','..#..#..','...##...'],
      'leak':['#....#..','##...##.','.##.#.##','..#.#..#','...#..##','..#..##.'],
      'hill':['.......#','...#..##','..###.#.','.#.####.','###...##','#......#'],
      'escort':['....#...','...###..','..##.#..','.##.##..','...##...','.##.....'],
      'rings':['..####..','.#....#.','#..##..#','#..##..#','.#....#.','..####..'],
      'globe':['..####..','.#.##.#.','#.##...#','#...##.#','.#.##.#.','..####..'],
      'stone':['........','...##...','..####..','..#..#..','.######.','########'],
      'sunstone':['...#....','..#.#...','.#...#..','###.###.','.#...#..','..###...'],
      'slowstone':['..#..#..','..#..#..','..#..#..','.##..##.','##....##','.######.'],
      'wardstone':['..####..','..#..#..','..####..','..#..#..','..####..','.######.'],
      'gatherstone':['...##...','..#..#..','.#.##.#.','..#..#..','.##..##.','..####..'],
      'load':['##......','.##.....','..##....','...###..','....##..','...###..'],
    }
    for j,row in enumerate(P[name]):
        for i,s in enumerate(row):
            if s=='#':box(im,x+i,y+j,1,1,col)
def iris(im,x,y,r,c,skip=False):
    points=[]
    for a in range(0,360,3):
        if skip and 331<=a:continue
        t=math.radians(a);points.append((x+round(r*math.cos(t)),y+round(r*.62*math.sin(t))))
    if not skip:points.append(points[0])
    line(im,points,c)
def small_panel(w,h,kind,state):
    im=surface(w,h); focus=state=='focused';press=state=='pressed';off=state=='disabled'
    box(im,0,0,w,h,'rim');box(im,1,1,w-2,h-2,'#5a645d' if press else '#45524f')
    line(im,[(1,h-2),(1,1),(w-2,1)],'#354240' if press else '#77867b')
    if state=='hover':box(im,2,2,w-4,h-4,'#5a6a61')
    if focus:
        for x in (0,w-3):
            for y in (0,h-3):box(im,x,y,3,3,C['copper_hi'])
    dx=1 if press else 0
    glyph(im,2+dx,(h-7)//2+dx,kind,'#83918a' if off else C['light'])
    return im
def atlas():
    cells={}
    def add(n,im):cells[n]=im
    for d in ('left','right'):
        for s in ('normal','hover','pressed','focused','disabled'):
            add('axis_'+d+'_'+s,small_panel(12,12,d,s))
            g=surface(15,13);t='#766347' if s=='disabled' else ('#35483d' if s=='pressed' else '#514631')
            glyph(g,4+(s=='pressed'),3,d,t)
            if s in ('hover','focused'):line(g,[(1,8),(1,11),(13,11),(13,8)],'#566a58')
            add('page_'+d+'_'+s,g)
    for name,g,c in [('ready','check','ok'),('missing','no','red'),('locked','seal','ok'),
                      ('unlocked','open','light2'),('mismatch','warn','warn'),('running','play','ok'),
                      ('paused','pause','warn'),('full','warn','red'),('healthy','steady','ok'),
                      ('strained','warn','warn'),('withering','leak','red'),('load','load','copper_hi'),
                      ('leak','leak','red'),('sealed','check','ok')]:
        im=surface(10,10);glyph(im,1,2,g,c);add(name,im)
    for g in ('sunstone','slowstone','wardstone','gatherstone'):
        for st in ('active','inactive'):
            im=surface(8,7)
            if st=='active':glyph(im,0,0,g,'#c8c5a1')
            else:
                # Empty seat is geometric, distinguishable in monochrome.
                line(im,[(1,4),(1,5),(6,5),(6,4)],'#89958d')
            add(g+'_'+st,im)
    for st,col in [('healthy','ok'),('strained','warn'),('withering','red')]:
        im=surface(43,4);box(im,0,1,43,2,col)
        for i in range(3,43,{'healthy':9,'strained':5,'withering':3}[st]):
            box(im,i,2,1,1,'deck')
        add('bar_'+st,im)
    for name in ('sealed','leaking'):
        im=surface(32,22)
        for r,c in [(14,'#77958c'),(10,'#9ab4a1'),(5,'#c2ceac')]:iris(im,15,10,r,c,name=='leaking')
        box(im,14,9,3,3,'copper_hi')
        if name=='leaking':glyph(im,24,5,'leak','red')
        add('map_'+name,im)
    for g in ['hill','escort','rings','globe','stone']:
        for s in ('normal','selected','focused'):
            im=surface(12,16);poly(im,[(0,1),(8,1),(11,4),(11,12),(8,15),(0,15)],'#52685e' if s!='selected' else '#a58556')
            line(im,[(0,1),(8,1),(10,3)],'#899688' if s!='selected' else '#d3b27a')
            glyph(im,1,5,g,'#ddd2ab' if s!='selected' else '#332d25')
            if s=='focused':line(im,[(10,4),(10,11),(8,13)],'#f2db9d')
            add('tab_'+g+'_'+s,im)
    # Stable atlas packing, with a one-texel transparent gutter on all sides.
    out=surface(256,128);pos={};x=y=1;hh=0
    for name,im in cells.items():
        w,h=im.size
        if x+w+1>out.width:x=1;y+=hh+2;hh=0
        if y+h+1>out.height:raise ValueError('atlas full')
        out.alpha_composite(im,(x,y));pos[name]=[x,y,w,h];x+=w+2;hh=max(hh,h)
    return out,pos

def view(size):
    return {'size':list(size),'slots':[],'text':{},'anchors':{},'actions':{}}
def text(v,k,x,y,w,h=10,fg='light'):
    size=12 if h>=12 and (k in ('title','state') or (v['size'][0]==276 and k!='page_number')) else 10
    v['text'][k]={'box':[x,y,w,h],'rgb':color(fg),'font':'convert_table:snowline_'+str(size)}
def machine(v,im,k,x,y,role,style):
    slot(im,x,y,style);v['slots'].append({'id':k,'role':role,'box':[x,y,18,18],'item':[x+1,y+1,16,16]})
def bags(im,v,x,y,hot):
    for row,yy in enumerate((y,y+18,y+36,hot)):
        for col in range(9):
            idx=col if row==3 else 9+row*9+col
            machine(v,im,'player_'+str(idx),x+18*col,yy,'hotbar' if row==3 else 'inventory','bag')
def mount(im,x,y):
    pts=[(x-17,y+4),(x-10,y+4),(x-5,y),(x+5,y),(x+10,y+4),(x+17,y+4)]
    line(im,pts,'#5e6d65');line(im,[(a,b+2) for a,b in pts],'#232b2e')
def draw_snow():
    im=surface(176,166);v=view(im.size);skin(im,73)
    line(im,[(26,30),(42,44),(53,44),(66,38),(78,38)],'#56655d')
    line(im,[(98,38),(110,38),(123,44),(134,44),(152,30)],'#56655d')
    for x,y,id,st in [(24,28,'left_tablet','mould'),(130,28,'right_tablet','mould'),(79,24,'offering','dish')]:
        machine(v,im,id,x,y,'input',st);mount(im,x+8,y+19)
    # No fixed button or outcome icon; the server drives condition / item preview.
    line(im,[(9,54),(166,54)],'#414e4c')
    v['anchors'].update(readiness=[9,58,10,10],recipe_preview=[148,55,16,16])
    text(v,'title',10,6,153,12);text(v,'condition',23,58,121,10)
    text(v,'inventory',9,73,140,10,'dark');bags(im,v,7,84,142)
    return im,v
def draw_core():
    im=surface(196,192);v=view(im.size);skin(im,96)
    text(v,'title',10,5,170,12)
    v['actions']['axis_panel']={'box':[8,19,79,57],'kind':'flow','layout':'paged','rows_visible':2,
        'supports_axis_count':[1,None],'row_stride':27,'page_previous':[55,82,12,12],'page_next':[70,82,12,12]}
    for i in (0,1):
        y=20+i*27
        text(v,'axis_name_'+str(i),10,y-1,75,10)
        text(v,'axis_value_'+str(i),23,y+11,46,10)
        for d,x in [('left',9),('right',70)]:v['actions'][f'axis_{i}_{d}']={'box':[x,y+9,12,12],'kind':'button'}
    text(v,'zone_match',22,82,31,10)
    text(v,'catalyst',89,19,40,10);machine(v,im,'catalyst',101,34,'input','seal')
    v['anchors']['catalyst_badge']=[89,57,10,10];text(v,'lock_state',101,57,31,10)
    text(v,'target',89,76,76,10)
    text(v,'health',135,19,51,10);v['anchors']['health_status']=[135,30,10,10]
    text(v,'health_name',148,30,36,10)
    box(im,135,43,45,6,'slit');v['anchors']['health_fill']=[136,44,43,4]
    v['anchors']['rings']=[133,53,32,22]
    machine(v,im,'condensate',169,54,'extract_only','crystal')
    for i,g in enumerate(('sunstone','slowstone','wardstone','gatherstone')):
        v['anchors']['stela_'+g]=[132+i*13,87,8,7]
    text(v,'output_label',168,74,22,10)
    text(v,'inventory',19,97,160,10,'dark');bags(im,v,17,109,167)
    return im,v
def draw_harvest():
    im=surface(176,158);v=view(im.size);skin(im,64)
    text(v,'title',9,5,60,10);text(v,'sample_label',34,15,23,10);text(v,'outputs',78,15,33,10)
    machine(v,im,'sample',13,24,'sample','imprint')
    for r in range(3):
        for c in range(3):machine(v,im,'output_'+str(r*3+c),112+c*18,11+r*18,'extract_only','output')
    v['anchors'].update(sample_badge=[32,25,10,10],load=[45,26,10,10],operation=[9,49,10,10])
    text(v,'cost',57,25,50,10);text(v,'owner',45,38,64,10);text(v,'state',22,49,86,12)
    text(v,'inventory',9,64,96,10,'dark');bags(im,v,7,75,135)
    return im,v
def draw_book():
    im=surface(276,188);v=view(im.size)
    def side(pts,c):poly(im,pts,c)
    side([(1,20),(5,14),(21,10),(80,8),(123,11),(139,15),(153,10),(240,7),(262,11),(269,18),(271,172),(268,179),(251,181),(150,181),(138,185),(125,181),(8,181),(3,178)],'#41382d')
    side([(2,19),(8,14),(110,12),(137,17),(157,12),(262,12),(266,16),(268,175),(251,178),(148,178),(138,182),(126,178),(6,177)],'#647467')
    for i in (4,2,0):
        side([(6,17+i),(14,13+i),(67,10+i),(103,11+i),(126,13+i),(138,17+i),(138,176+i),(124,171+i),(56,169+i),(12,172+i),(6,171+i)],['#cda97b','#856a4e','#9d805c','#a0825f','#675540'][i])
        side([(138,17+i),(152,13+i),(193,10+i),(248,10+i),(263,13+i),(265,16+i),(264,171+i),(245,169+i),(162,170+i),(147,173+i),(138,176+i)],['#d2ae7e','#856a4e','#a48963','#a0825f','#675540'][i])
    # Gutter, folded deckle, sparse edge wear only: body text stays unpatterned.
    for x,c in [(132,'#c6a172'),(134,'#bd986c'),(136,'#a48460'),(137,'#927652'),(138,'#876b4c'),(139,'#a88a60'),(140,'#c29c6e'),(142,'#ceaa7c')]:
        y=16;line(im,[(x,y),(x,173)],c)
    for y,x,n in [(17,14,14),(15,51,11),(168,19,22),(167,70,9),(170,112,7),
                  (14,176,18),(15,245,10),(165,219,18),(169,250,9),(44,9,3),(92,261,2),(139,260,3)]:
        line(im,[(x,y),(x+n,y-1)],'#b99469')
    for x,y in [(11,18),(28,166),(67,13),(258,163),(245,14),(155,15),(11,99),(263,130),(82,168)]:
        box(im,x,y,2,1,'#b49168')
    line(im,[(17,34),(31,34)],'#9a7956');line(im,[(149,34),(164,34)],'#9a7956')
    # A woven strap peeks from the gutter, outside the content grid.
    side([(135,174),(139,175),(142,184),(139,182),(137,185)],'#804b39')
    v['anchors']['woodcut']=[16,38,112,84]
    for k,x,y,w,h in [('chapter',17,20,109,12),('caption',17,128,112,28),('heading',149,20,107,12),
                      ('body',149,40,108,94),('aside',149,137,108,16),('page_number',168,155,32,10)]:text(v,k,x,y,w,h,'ink')
    v['guide_catalog']={'two_columns':[16,149],'rows_per_column':3,'row_y':[53,82,111],'split':'balanced-left-first','ink':color('ink'),'icon_size':16,'label_x_offset':20,'label_width':94,
      'target_font':'convert_table:snowline_12','key_font':'convert_table:snowline_10','page_controls':'previous / next','source':'live CatalogView'}
    for i,g in enumerate(['hill','escort','rings','globe','stone']):
        v['actions']['chapter_'+str(i+1)]={'box':[262,25+26*i,12,16],'kind':'tab','icon':g}
    v['actions']['previous']={'box':[18,157,15,13],'kind':'button'}
    v['actions']['next']={'box':[244,157,15,13],'kind':'button'}
    return im,v
def draw_hud():
    im=surface(116,20);v=view(im.size)
    poly(im,[(0,3),(3,0),(111,0),(115,3),(115,17),(113,19),(3,19),(0,16)],(28,35,40,224))
    line(im,[(1,14),(1,4),(4,1),(111,1)],(125,142,135,186))
    line(im,[(114,4),(114,16),(112,18),(4,18)],(52,65,63,217))
    box(im,51,8,28,5,(19,27,29,230))
    v['anchors'].update(condition=[4,5,10,10],gauge=[52,9,26,3],seams=[82,5,10,10])
    text(v,'condition',16,4,35,10);text(v,'leaks',94,4,19,10)
    return im,v
SCREENS={'limen_buvega_gui':draw_snow,'origo_bjorda_gui':draw_core,'venatus_vidima_gui':draw_harvest,
         'arcanum_valama':draw_book,'intuitus_oguna_hud':draw_hud}
def build(root):
    out=root/ASSET;diag=root/PROOF;out.mkdir(parents=True,exist_ok=True);diag.mkdir(parents=True,exist_ok=True)
    api={'schema':'frost.ui.v1','units':'native GUI pixels; rect = [left,top,width,height], right and bottom exclusive',
         'assets':'convert_table:textures/gui/frost/','states_atlas':'frost_controls.png','screens':{}}
    for name,make in SCREENS.items():
        im,v=make();im.save(out/(name+'.png'),optimize=True);api['screens'][name]=v
    sc,amap=atlas();sc.save(out/'frost_controls.png',optimize=True);api['states']={'size':list(sc.size),'cells':amap}
    (out/'woodcuts').mkdir(exist_ok=True)
    api['woodcuts']=[]
    for k,i in plates().items():
        i.save(out/'woodcuts'/(k+'.png'),optimize=True);api['woodcuts'].append('woodcuts/'+k+'.png')
    (diag/'ui_layout_coords.json').write_text(json.dumps(api,ensure_ascii=False,indent=2)+'\n')
    return api
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--out',type=Path,default=HERE.parents[1]);build(p.parse_args().out)
