package com.example.converttable;

import net.minecraft.world.phys.Vec3;

/** Three glacial shoots share a pulse from the berry roots to the spruce crown. */
record CanopyAurora(Vec3 shrub, Vec3 spruce, int skyDarkness) {
    private static final int[] JADE = {0x345e68,0x4c8e91,0x74cfc3,0xc2f3d5};
    private static final int[] BLUE = {0x496681,0x6a91ae,0x8ccedc,0xd1ecec};
    private static final int[] VIOLET = {0x594f78,0x8177a2,0xb19ad1,0xd8c8e2};

    void draw(double time,FrostVoxels ice) {
        root(ice,shrub,time,true);
        root(ice,spruce,time,false);
        Vec3 start=shrub.add(0,.30,0), end=spruce.add(0,2.4,0);
        Vec3 middle=start.lerp(end,.5);
        Vec3 outward=new Vec3(.5-middle.x,0,.5-middle.z).normalize();
        Vec3 crest=new Vec3(.5,5.82,.5).add(outward.scale(1.33));
        // A broken, narrow thread leaves space between the three distinct branching shoots.
        for(int i=0;i<=32;i++) {
            if(i%10==5 || i%10==6) continue;
            double u=i/32.0;
            Vec3 p=point(start,end,crest,u,outward,time);
            int pulse=flow(time,.18+.72*u);
            int x=pixel(p.x), y=pixel(p.y), z=pixel(p.z);
            int[] palette=i<10?JADE:i<23?BLUE:VIOLET;
            double thickness=pulse>=2?1.7:1.12;
            ice.box(x-thickness*.5,y,z-thickness*.5,thickness,i%3==0?2.1:1.55,thickness,palette[pulse]);
            if(i%5==2) {
                double sign=i%2==0?1:-1;
                ice.box(x+outward.x*sign,y+1.5,z+outward.z*sign,1,1.9,1,palette[Math.max(1,pulse)]);
            }
        }
        Vec3 across=new Vec3(-outward.z,0,outward.x);
        for(int node=0;node<3;node++) {
            double u=switch(node){case 0->.11;case 1->.43;default->.93;};
            Vec3 anchor=point(start,end,crest,u,outward,time);
            Vec3 p=switch(node) {
                case 0->anchor;
                case 1->anchor.add(across.scale(.27)).add(outward.scale(.22)).add(0,.21,0);
                default->anchor.add(across.scale(-.24)).add(outward.scale(-.22)).add(0,-.15,0);
            };
            int local=Math.floorMod((int)time-4-node*24,72);
            int bloom=local<8?3:local<13?2:local<18?1:0;
            // A low spreading fan, a side-facing fork and a lean three-point crown.
            Vec3 side=node==2?across.scale(-1):across;
            int[] colors=node==0?JADE:node==1?BLUE:VIOLET;
            int baseX=pixel(p.x), baseY=pixel(p.y), baseZ=pixel(p.z);
            if(node>0) for(int joint=1;joint<=3;joint++) {
                Vec3 link=anchor.lerp(p,joint*.25);
                ice.box(pixel(link.x)-.5,pixel(link.y),pixel(link.z)-.5,1.05,1.2,1.05,colors[0]);
            }
            ice.box(baseX-1,baseY,baseZ-1,2,2,2,colors[Math.min(2,bloom)]);
            branch(ice,baseX,baseY,baseZ,side,node==0?4:node==1?7:5,node==0?.62:1.06,colors,bloom,
                node==2?0xe1cfe5:0xf1e6cb);
            Vec3 opposite=side.scale(-1).add(outward.scale(node==2?.64:-.24)).normalize();
            branch(ice,baseX,baseY+1,baseZ,opposite,node==0?4:node==1?3:6,node==2?1.32:.69,colors,bloom,0);
            if(node==2) branch(ice,baseX,baseY+1,baseZ,outward,4,1.73,BLUE,bloom,0);
        }
    }

    private static Vec3 point(Vec3 start,Vec3 end,Vec3 crest,double u,Vec3 outward,double time) {
        double arch=4*u*(1-u);
        return start.scale((1-u)*(1-u)).add(crest.scale(2*(1-u)*u)).add(end.scale(u*u))
            .add(outward.scale(arch*.055*Math.sin(14*u+Math.floor(time/5)*.16)));
    }

    private void branch(FrostVoxels ice,int x,int y,int z,Vec3 direction,int length,double slope,int[] colors,int bloom,int tip) {
        int reach=bloom>=2?length:Math.max(2,length-2);
        for(int i=0;i<reach;i++) {
            double along=i*1.18, width=i==0?2.05:i>=reach-1?.83:1.48;
            int bx=x+(int)Math.round(direction.x*along), bz=z+(int)Math.round(direction.z*along);
            int by=y+(int)Math.round(slope*i);
            int tone=i==reach-1?Math.min(2,1+bloom):Math.min(2,bloom);
            if(skyDarkness>5 && tone==0 && i==reach-2) tone=1;
            ice.box(bx-width*.5,by,bz-width*.5,width,Math.max(1.1,slope+.8),width,colors[tone]);
            if(i==reach-1 && bloom==3 && tip!=0) ice.box(bx-.4,by+slope+.63,bz-.4,.8,1.08,.8,tip);
        }
    }

    private static int flow(double time,double distance) {
        double head=Math.floorMod((int)time,72)/71.0;
        double behind=head-distance;
        return behind>=-.012 && behind<.055 ? 3 : behind>=.055 && behind<.11 ? 2 : behind>=.11 && behind<.165 ? 1 : 0;
    }

    private static void root(FrostVoxels ice,Vec3 plant,double time,boolean toShrub) {
        Vec3 core=new Vec3(.5,1.03,.5);
        Vec3 end=new Vec3(plant.x,core.y,plant.z), axis=end.subtract(core).normalize();
        Vec3 side=new Vec3(-axis.z,0,axis.x);
        int length=(int)Math.round(end.distanceTo(core)*12);
        for(int i=1;i<=length;i++) {
            double u=i/(double)length;
            // Two bends stay perpendicular to the root, even when a gardener plants to the west.
            int bend=(int)Math.round(2.1*Math.sin(2*Math.PI*u)*Math.sin(Math.PI*u));
            Vec3 p=core.lerp(end,u).add(side.scale(bend/16.0));
            int x=pixel(p.x), z=pixel(p.z);
            int pulse=flow(time,toShrub?.16*u:.9+.095*(1-u));
            double width=pulse>=2?1.67:1.12;
            ice.box(x-width*.5,16.14,z-width*.5,width,.45,width,JADE[pulse]);
            if(i%9==4) {
                int sign=i%2==0?1:-1;
                for(int j=1;j<=3;j++) {
                    double twig=1.0-j*.12;
                    ice.box(x+side.x*j*sign+axis.x*j*.45,16.32-j*.12,z+side.z*j*sign+axis.z*j*.45,
                        twig,.38,twig,j==1?JADE[1]:VIOLET[0]);
                }
            }
        }
    }

    private static int pixel(double blocks) { return (int)Math.round(blocks*16.0); }
}
