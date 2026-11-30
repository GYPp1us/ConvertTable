package com.example.converttable;

/** One of six congruent crystal arms, in native texels. Two pairs of open branches taper away from the shaft. */
final class RiteDendrite {
    private RiteDendrite() {}
    static void heart(FrostVoxels ice,double age) {
        boolean flash=age>=5 && age<11;
        for(int row=-2;row<=2;row++) {
            double width=4.47-Math.abs(row)*1.52;
            ice.box(-width/2,row*.72-.35,-1.17,width,.75,2.35,0x698da9);
        }
        for(int row=-1;row<=1;row++) {
            double width=row==0?2.7:1.03;
            ice.box(-width/2,row*.65-.32,1.18,width,.67,.42,flash?0xe9f6df:0xb8d8e2);
        }
        ice.box(-.32,.33,1.60,.6,.52,.20,flash?0xfff8dc:0xd4e9df);
    }

    static void arm(FrostVoxels ice,double length,double age,int branch) {
        boolean lightSide=branch%2==0;
        segment(ice,0,4.3,1.94,0x59899f,length,lightSide);
        segment(ice,4.15,8.0,1.43,lightSide?0x77baca:0x839ac3,length,lightSide);
        segment(ice,7.9,11.2,1.03,0x96c8cf,length,lightSide);
        int split=switch(branch){case 1->20;case 4->23;case 2->27;default->37+branch%2;};
        if(age<split) segment(ice,11,13.3,.70,0xb4d4d9,length,lightSide);
        fork(ice,4.0,4.8,4,length);
        fork(ice,8.35,3.15,3,age>=split?Math.min(length,9.3):length);
        double lift=age-split;
        if (lift>=0 && lift<10) {
            double side=branch%2==0?1:-1;
            ice.box(side*(.7+lift*.14),12.22+lift*.18,-.18,.72,.93,.56,lightSide?0xc2e7de:0xcabbdc);
            if(lift>2) ice.box(-side*(1.52+lift*.09),12.9+lift*.11,.12,.40,.55,.40,0xaed2dd);
        }
    }

    private static void segment(FrostVoxels ice,double from,double to,double width,int color,double reach,boolean lightSide) {
        double height=Math.min(to,reach)-from;
        if (height<=0) return;
        ice.box(-width/2,from,-width*.39,width,height,width*.78,color);
        // A narrow, pale face and a cooler edge give even the axial arm a legible cross section.
        double glint=Math.min(height*.56,1.45);
        ice.box(-width*.42,from+height*.21,width*.39,.38,glint,.15,lightSide?0xd6eee3:0xb8daf0);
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
