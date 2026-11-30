package com.example.converttable;

/** One of six congruent crystal arms, in native texels. Two pairs of open branches taper away from the shaft. */
final class RiteDendrite {
    private RiteDendrite() {}
    static void heart(FrostVoxels ice) {
        ice.box(-2.2,-1.25,-1.4,4.4,2.5,2.8,0x638eae);
        ice.box(-1.3,-2.1,-1.1,2.6,4.2,2.2,0x93d0d4);
        ice.box(-1.15,-1.1,1.15,2.3,2.2,.47,0xc2e7de);
        ice.box(-.45,-.5,1.62,.9,1.0,.25,0xecf4df);
    }

    static void arm(FrostVoxels ice,double length,boolean lightSide) {
        segment(ice,0,4.3,2.55,0x639aab,length);
        segment(ice,4.15,8.0,1.82,lightSide?0x86c6cb:0x86aaca,length);
        segment(ice,7.9,11.2,1.33,0x9bd1d3,length);
        segment(ice,11,13.3,.86,0xb8dedb,length);
        fork(ice,4.0,4.8,4,length);
        fork(ice,8.35,3.15,3,length);
    }

    private static void segment(FrostVoxels ice,double from,double to,double width,int color,double reach) {
        double height=Math.min(to,reach)-from;
        if (height<=0) return;
        ice.box(-width/2,from,-width*.39,width,height,width*.78,color);
        // A narrow, pale face and a cooler edge give even the axial arm a legible cross section.
        ice.box(-width*.42,from,width*.39,width*.33,height,.18,0xb8e3dd);
    }

    private static void fork(FrostVoxels ice,double root,double extension,int steps,double reach) {
        for(int side : new int[]{-1,1}) for(int i=0;i<steps;i++) {
            double y=root+i*.86;
            if (y>reach) continue;
            double u=i/(double)(steps-1);
            double width=1.64-.8*u;
            double x=side*(.55+u*extension);
            if (i>0) {
                double previous=x-side*extension/(steps-1);
                ice.box(Math.min(x,previous)-.23,y+.03,-.31,Math.abs(x-previous)+.46,.54,.62,0x76b4c2);
            }
            ice.box(x-width*.5,y,-.52,width,1.21-.26*u,1.05-.44*u,
                i==steps-1?0xb4ded6:side>0?0x87b2ce:0x78bcbf);
            if (i==1 && steps==4 && reach>=y+1.3)
                ice.box(x-.35,y+1.1,-.34,.7,1.72,.62,0xb3b8d7);
        }
    }
}
