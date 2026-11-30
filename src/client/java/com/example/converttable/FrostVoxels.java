package com.example.converttable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** A texel is one sixteenth of a block. Opposing faces retain different values even under full block light. */
record FrostVoxels(PoseStack.Pose pose, VertexConsumer vertices, int light) {
    void box(double x, double y, double z, double width, double height, double depth, int rgb) {
        float l=(float)(x/16), b=(float)(y/16), n=(float)(z/16);
        float r=(float)((x+width)/16), t=(float)((y+height)/16), s=(float)((z+depth)/16);
        int top=tint(rgb, 1.0), front=tint(rgb,.91), back=tint(rgb,.67), side=tint(rgb,.76), floor=tint(rgb,.54);
        quad(l,t,n,l,t,s,r,t,s,r,t,n,0,1,0,top);
        quad(l,b,s,l,b,n,r,b,n,r,b,s,0,-1,0,floor);
        quad(r,b,n,l,b,n,l,t,n,r,t,n,0,0,-1,back);
        quad(l,b,s,r,b,s,r,t,s,l,t,s,0,0,1,front);
        quad(l,b,n,l,b,s,l,t,s,l,t,n,-1,0,0,side);
        quad(r,b,s,r,b,n,r,t,n,r,t,s,1,0,0,front);
    }

    private static int tint(int color,double factor) {
        int r=(int)((color >> 16 & 255)*factor), g=(int)((color >> 8 & 255)*factor), b=(int)((color & 255)*factor);
        return 0xff000000 | r<<16 | g<<8 | b;
    }

    private void quad(float ax,float ay,float az,float bx,float by,float bz,float cx,float cy,float cz,
            float dx,float dy,float dz,float nx,float ny,float nz,int color) {
        vertex(ax,ay,az,0,1,nx,ny,nz,color); vertex(bx,by,bz,1,1,nx,ny,nz,color);
        vertex(cx,cy,cz,1,0,nx,ny,nz,color); vertex(dx,dy,dz,0,0,nx,ny,nz,color);
    }

    private void vertex(float x,float y,float z,float u,float v,float nx,float ny,float nz,int color) {
        vertices.addVertex(pose,x,y,z).setColor(color).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light).setNormal(pose,nx,ny,nz);
    }
}
