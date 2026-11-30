package com.example.converttable;

import net.minecraft.world.phys.Vec3;

/** Open combs of ice over the live plants. The same forked motif is embedded in the soil. */
record CanopyAurora(Vec3 shrub, Vec3 spruce, int skyDarkness) {
    private static final int[] JADE = {0x376d80,0x4c939d,0x78d8ca,0xc2f6df};
    private static final int[] VIOLET = {0x5d6498,0x867aaa,0xb5a0e5,0xc9d9ee};

    void draw(double time, FrostVoxels ice) {
        root(ice, shrub, time, true);
        root(ice, spruce, time, false);
        Vec3 start = shrub.add(0,.37,0), end = spruce.add(0,2.31,0);
        Vec3 overlap = start.lerp(end,.5);
        Vec3 outward = new Vec3(.5-overlap.x,0,.5-overlap.z).normalize();
        Vec3 crest = new Vec3(.5,5.92,.5).add(outward.scale(1.27));
        int phase = (int)Math.floor(time/5);
        for (int band=0; band<2; band++) {
            int[] tones = band==0 ? JADE : VIOLET;
            for (int i=0; i<=24; i++) {
                // Leave strips of visible leaves and evening sky between the crystalline folds.
                if (band==1 && (i<3 || i>21 || i%7>=4) || band==0 && i%8==5) continue;
                double u=i/24.0, arch=4*u*(1-u);
                Vec3 point=start.scale((1-u)*(1-u)).add(crest.scale(2*(1-u)*u)).add(end.scale(u*u))
                    .add(outward.scale(arch*(band*.23 + .055*Math.sin(i*.5+phase*.16))));
                int x=(int)Math.round(point.x*16), z=(int)Math.round(point.z*16);
                int y=(int)Math.round(point.y*16)+band*4;
                int teeth=1+(int)(arch*(2.1+2.6*(1+Math.sin(i*.81+phase*.19+band))));
                int pulse=flow(time,.25+.66*u+band*.035);
                ice.box(x-1,y,z-1,2,2,2,tones[pulse>=2?1:0]);
                if (teeth>1) ice.box(x-1,y+2,z-1,2,teeth,2,tones[pulse>=2?2:1]);
                if (i%3!=1) ice.box(x-1,y+2+teeth,z-1,2,1,1,tones[pulse==3 ? 3 : 2]);
                if (pulse>=2) {
                    // A bright leading chip followed by two softer teeth; the wake takes the same route as the roots.
                    ice.box(x-1.5,y+1,z-1.5,3,2,3,tones[pulse]);
                }
                if (teeth>=5 && i%5==2) {
                    ice.box(x,y+teeth+2,z,1,2,1,tones[2]);
                    ice.box(x+1,y+teeth+3,z,1,1,1,tones[pulse>0?3:2]);
                }
            }
        }
    }

    private static int flow(double time,double distance) {
        int value=0;
        for (int wave=0;wave<3;wave++) {
            double position=Math.floorMod((int)time-wave*10,76)/75.0;
            double behind=position-distance;
            if (behind>=-.015 && behind<.056) value=3;
            else if (behind>=.056 && behind<.099) value=Math.max(value,2);
            else if (behind>=.099 && behind<.145) value=Math.max(value,1);
        }
        return value;
    }

    private static void root(FrostVoxels ice,Vec3 plant,double time,boolean toShrub) {
        Vec3 core=new Vec3(.5,1.03,.5);
        Vec3 end=new Vec3(plant.x,core.y,plant.z), axis=end.subtract(core).normalize();
        Vec3 side=new Vec3(-axis.z,0,axis.x);
        int length=(int)Math.round(end.distanceTo(core)*8);
        for (int i=1; i<=length; i++) {
            double u=i/(double)length;
            Vec3 p=core.lerp(end,u).add(side.scale(Math.round(1.5*Math.sin(u*8))/16.0));
            int x=(int)Math.round(p.x*16), z=(int)Math.round(p.z*16);
            int pulse=flow(time,toShrub?.23*u:.9+.095*(1-u));
            ice.box(x-1,16.24,z-1,2,.62,2,JADE[pulse]);
            if (pulse>=2) ice.box(x-1.35,16.84,z-1.35,2.7,.76,2.7,JADE[pulse]);
            if (i%5==2) {
                int sign=i%2==0?1:-1;
                ice.box(x+sign*side.x,16.27,z+sign*side.z,1,1,1,JADE[2]);
                ice.box(x+2*sign*side.x+axis.x,16.3,z+2*sign*side.z+axis.z,1,1.4,1,VIOLET[2]);
            }
        }
    }
}
