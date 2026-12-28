"""Five original two-value relief prints, cut at their native 112 x 84 grid.

The plates never include a glyph or a font. Dark blocks are ink; transparent
pixels let the same cut print on any page. There is no automatic vector trace.
"""
from PIL import Image, ImageDraw
from math import cos, sin, pi
import random

S=(112,84)
INK='#41332c'; MID='#765a43'; WASH='#957657'; OX='#48645b'; DRY='#ae8660'; SEAL='#a35638'
PAPER=(0,0,0,0)

class Press:
    def __init__(self):
        self.im=Image.new('RGBA',S); self.d=ImageDraw.Draw(self.im)
    def shape(self,pts,c): self.d.polygon(pts,fill=c)
    def line(self,pts,c=INK,w=1): self.d.line(pts,fill=c,width=w)
    def dot(self,x,y,c=INK): self.d.point((x,y),fill=c)
    def rectangle(self,b,c): self.d.rectangle(b,fill=c)
    def engraved(self,pts,fill=INK,angle=1,gap=4,edge=INK,cut=PAPER,offset=0):
        self.shape(pts,fill)
        mask=Image.new('1',S);md=ImageDraw.Draw(mask);md.polygon(pts,fill=1)
        # Each stroke breaks at its own shoulders; no full-card noise layer.
        mnx,mxx=min(x for x,y in pts)+1,max(x for x,y in pts)
        mny,mxy=min(y for x,y in pts)+1,max(y for x,y in pts)
        for y in range(max(0,mny),min(S[1],mxy)):
            for x in range(max(0,mnx),min(S[0],mxx)):
                if (x+angle*y+offset)%gap==0 and mask.getpixel((x,y)) and mask.getpixel((x-1,y)) and mask.getpixel((x,y-1)):
                    self.dot(x,y,cut)
        if edge:self.line(pts+[pts[0]],edge)
    def ring(self,cx,cy,rx,ry,tilt,c=INK,a0=0,a1=360):
        self.line([(round(cx+rx*cos(t*pi/180)),round(cy+ry*sin(t*pi/180)+tilt*cos(t*pi/180))) for t in range(a0,a1+1,3)],c)
    def flow(self,pts,c=OX):
        self.line(pts,c);x,y=pts[-1];px,py=pts[-2]
        dx=(x>px)-(x<px);dy=(y>py)-(y<py)
        self.line([(x-dx*3-dy*2,y-dy*3+dx*2),(x,y),(x-dx*3+dy*2,y-dy*3-dx*2)],c)
    def crystal(self,x,y,s=1):
        self.shape([(x,y-5*s),(x+3*s,y),(x,y+5*s),(x-3*s,y)],OX)
        self.line([(x,y-4*s),(x-2*s,y),(x,y+3*s)],PAPER)
        self.dot(x,y-2*s,PAPER)
    def fir(self,x,y,h,c=INK):
        w=max(2,h//4);self.line([(x,y-h),(x,y)],c)
        for n in range(2,7):
            k=(n-1)*w//5+1; yy=y-h+n*(h-1)//7
            self.shape([(x,yy-max(2,h//4)),(x+k,yy),(x+1,yy-1),(x,yy),(x-k,yy)],c)
    def slab(self,x,y,w,h,d,ink=INK):
        # y is the summit; fixed oblique projection as a surveyor's inset.
        p=[(x,y),(x+w,y+d),(x,y+2*d),(x-w,y+d)]
        self.shape(p,WASH);self.line(p+[p[0]],ink);self.line([(x-w+3,y+d),(x,y+2*d-2),(x+w-3,y+d)],PAPER)
        self.engraved([(x-w,y+d),(x,y+2*d),(x,y+2*d+h),(x-w,y+d+h)],MID,1,4,ink)
        self.shape([(x,y+2*d),(x+w,y+d),(x+w,y+d+h),(x,y+2*d+h)],INK)
    def person(self,x,y):
        self.shape([(x-1,y-12),(x+1,y-13),(x+3,y-12),(x+2,y-10),(x,y-9),(x-2,y-10)],INK)
        self.shape([(x-1,y-9),(x+1,y-9),(x+3,y-5),(x+2,y-3),(x,y-4),(x-2,y-2),(x-4,y-3)],INK)
        self.line([(x+1,y-4),(x+3,y),(x+5,y)],INK)
        self.line([(x-1,y-4),(x-2,y-1),(x-4,y+1)],INK)
        self.line([(x+1,y-8),(x+5,y-6),(x+7,y-9)],MID)
    def ghost(self,x,y):
        self.ring(x,y,8,3,-4,OX,190,350)
        self.shape([(x,y-7),(x+4,y-5),(x+2,y+4),(x-2,y+6),(x-4,y+3),(x-2,y-4)],INK)
        self.line([(x,y-5),(x+2,y-4),(x+1,y+2),(x-2,y+3)],WASH)
        self.ring(x,y,8,3,-4,OX,5,159)
    def pin(self,x,y):
        self.line([(x-3,y),(x+3,y)],MID); self.line([(x,y-3),(x,y+3)],MID);self.dot(x,y,PAPER)
    def little_snow(self,x,y):
        self.line([(x-2,y),(x+2,y)],WASH);self.line([(x,y-2),(x,y+2)],WASH)
    def strata(self,x,y,dx,n=5):
        for i in range(n):
            self.line([(x+i*3,y+i//2),(x+i*3+dx//2,y-2+i//2),(x+i*3+dx,y-4+i//2)],WASH)
    def mountain(self):
        # A winding uphill cut connects the ritual shelf to the skyline.
        self.engraved([(0,48),(15,32),(21,34),(36,12),(44,19),(56,6),(68,19),(77,16),(94,32),(111,38),(104,49),(5,58)],WASH,1,5,MID)
        self.shape([(9,44),(21,35),(26,36),(36,16),(39,21),(33,29),(36,28),(30,37),(25,35),(20,40)],PAPER)
        self.shape([(38,33),(54,10),(57,9),(54,18),(57,16),(54,24),(62,16),(66,21),(63,22),(68,28),(58,23),(51,32),(50,28),(44,35)],PAPER)
        self.line([(56,8),(64,17),(69,20),(74,19)],INK)
        self.shape([(0,60),(10,52),(17,53),(37,45),(46,47),(62,41),(78,46),(89,44),(111,50),(111,56),(93,53),(83,56),(66,49),(54,51),(41,51),(23,57),(11,56)],INK)
        self.line([(1,64),(24,59),(39,56),(53,55),(60,52)],MID)
        self.line([(5,71),(16,67),(39,65),(57,61),(51,64),(28,70),(13,71)],MID)
        self.line([(18,79),(30,74),(45,72),(54,67)],WASH)
        for x,y,h in [(7,59,10),(12,57,7),(25,55,6),(90,51,7),(96,51,10),(102,54,7)]:self.fir(x,y,h)
        self.slab(74,49,20,5,6);self.slab(74,46,16,3,5)
        self.ring(74,50,5,2,0,INK);self.crystal(74,43,1)
        self.shape([(61,48),(64,47),(68,48),(65,50),(61,50)],INK)
        self.shape([(83,46),(86,46),(88,48),(84,49),(81,48)],INK)
        for x,y in [(75,7),(83,12),(26,12)]:self.little_snow(x,y)
        self.person(44,64);self.line([(49,66),(51,53)],MID)
    def escort(self):
        # Routed rather than a repeated picture of the first mountain:
        # the foreground trail rises in from lower right, ending at a seed.
        self.engraved([(2,53),(12,43),(19,44),(30,33),(44,38),(59,26),(69,30),(85,18),(99,22),(109,18),(109,28),(91,30),(83,27),(70,37),(61,33),(45,44),(31,39),(19,49),(9,49)],WASH,1,6,MID)
        self.line([(3,65),(14,58),(23,58),(36,49),(45,50),(65,40),(72,40)],MID)
        for x,y,h in [(5,70,23),(12,63,16),(18,64,12),(24,60,8),(86,35,10),(96,33,16),(103,36,12)]:self.fir(x,y,h,INK if h>12 else MID)
        self.shape([(5,75),(17,68),(28,67),(38,59),(51,60),(60,55),(72,53),(58,61),(42,63),(30,71),(16,72)],INK)
        self.line([(14,78),(33,72),(42,67),(53,65),(71,58)],MID)
        self.person(39,60);self.line([(44,62),(49,41)],INK);self.ring(49,40,3,3,0,OX,5,300)
        self.ghost(61,35)
        for i,(x,y) in enumerate([(52,43),(54,40),(57,40),(68,32),(71,31),(75,28)]):self.dot(x,y,OX)
        self.slab(87,46,10,3,3);self.crystal(87,43,1)
        self.flow([(68,49),(72,46),(79,45)],OX)
        self.ring(30,15,6,6,0,WASH,60,308)
        for x,y in [(37,12),(77,11),(27,22)]:self.dot(x,y,MID)
    def boundary(self):
        cx,cy=55,44
        # Rings are cut away at the same azimuth as the blown-out masonry.
        for r,h in [(48,22),(34,16),(18,8)]:
            self.ring(cx,cy,r,h,-2,MID if r==48 else INK,18,343)
        for t in (32,61,105,134,157,198,219,246,270,303,323):
            x=round(cx+48*cos(t*pi/180));y=round(cy+22*sin(t*pi/180)-2*cos(t*pi/180));self.line([(x,y-2),(x,y+1)],WASH)
        for x,y in [(18,47),(24,37),(33,54),(71,36),(74,52),(44,59)]:self.fir(x,y,5,MID)
        self.slab(55,37,8,3,3);self.crystal(55,34)
        self.shape([(86,38),(93,35),(100,37),(100,42),(93,43),(86,42)],INK)
        self.line([(86,38),(93,40),(100,37)],WASH)
        self.shape([(94,48),(101,46),(107,48),(107,52),(100,54),(94,52)],INK)
        self.line([(94,48),(101,50),(107,48)],WASH)
        self.flow([(83,44),(92,44),(105,43)],SEAL)
        self.line([(104,40),(106,38)],SEAL);self.line([(105,46),(108,47)],SEAL)
        self.strata(14,68,8,5);self.strata(66,67,8,4)
        # Tiny cross-section: solid cap, hollow cell, one open joint.
        self.line([(12,12),(31,12),(37,16)],MID);self.line([(12,15),(27,15)],WASH)
    def sphere(self):
        self.slab(54,68,23,3,5)
        self.shape([(50,66),(53,48),(57,48),(59,66),(63,69),(48,69)],INK)
        self.line([(54,64),(55,58)],WASH)
        self.ring(55,38,28,28,0,INK);self.ring(55,38,26,26,0,MID,175,353)
        self.ring(55,38,11,24,13,OX);self.ring(55,38,23,8,-10,MID);self.ring(55,38,24,9,12,INK)
        for i in range(0,360,15):
            th=i*pi/180;x=round(55+27*cos(th));y=round(38+27*sin(th))
            self.line([(x,y),(round(55+(24 if i%45==0 else 26)*cos(th)),round(38+(24 if i%45==0 else 26)*sin(th)))],INK)
        self.crystal(55,37,2);self.ring(55,38,23,8,-10,INK,18,140)
        self.line([(29,47),(22,50),(16,50)],MID);self.pin(15,50)
        self.line([(75,21),(86,16),(93,16)],MID); self.little_snow(99,16)
        self.line([(79,52),(88,58),(95,58)],MID)
        self.shape([(97,55),(101,58),(97,61),(93,58)],WASH)
        self.dot(24,21,MID);self.pin(20,27)
    def collection(self):
        # Four materially different silhouettes, and a separate extraction path.
        self.slab(22,16,15,2,5);self.line([(14,21),(22,19),(29,21),(22,23),(17,22)],OX)
        self.slab(63,15,15,2,5)
        self.line([(55,20),(60,19),(61,22),(65,18),(70,19)],INK)
        self.slab(22,49,12,3,4);self.slab(22,29,9,18,4)
        self.line([(16,38),(20,42),(23,38),(26,41)],PAPER)
        self.line([(15,43),(20,46),(22,45)],OX)
        self.slab(65,46,12,4,4);self.slab(65,34,10,11,4)
        self.crystal(65,32);self.rectangle((58,45,62,48),WASH);self.dot(61,46,PAPER)
        self.flow([(74,53),(81,57),(88,57)],OX)
        self.shape([(88,52),(104,52),(104,55),(99,60),(96,60),(96,66),(92,67),(92,60),(88,56)],INK)
        self.line([(90,54),(101,54)],WASH)
        self.line([(35,69),(65,61)],INK,2)
        for x,y in [(35,69),(65,61)]:self.shape([(x-2,y),(x,y-3),(x+3,y-1),(x,y+2)],OX)
        self.line([(24,71),(18,70),(14,67)],MID)
def plates():
    result={}
    for slug,method in [('snow_rites','mountain'),('leading_the_seed','escort'),('three_frontiers','boundary'),('armillary','sphere'),('stones_and_transfer','collection')]:
        p=Press();getattr(p,method)();result[slug]=p.im
    return result
