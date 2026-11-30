package com.example.converttable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;

/** Six opaque, independently shaded atlas faces. Coordinates are in model pixels (16 per block). */
final class InlayMesh {
    static final int CAST = 0, ENAMEL = 1, SHALE = 2, FACET = 3;
    private static final SpriteId TILE = new SpriteId(TextureAtlas.LOCATION_BLOCKS, ConvertTable.id("block/ritual/inlay"));
    // Corner bits are x, y, z. Each face winds counterclockwise when seen from outside.
    private static final int[][] FACES = {{2,6,7,3}, {0,1,5,4}, {0,4,6,2}, {5,1,3,7}, {1,0,2,3}, {4,5,7,6}};
    private static final int[][] NORMALS = {{0,1,0},{0,-1,0},{-1,0,0},{1,0,0},{0,0,-1},{0,0,1}};
    private static final int[] SHADE = {255,140,176,195,214,233};
    private final PoseStack.Pose pose;
    private final VertexConsumer vertices;
    private final TextureAtlasSprite sprite;
    private final int light;

    InlayMesh(PoseStack.Pose pose, VertexConsumer vertices, TextureAtlasSprite sprite, int light) {
        this.pose = pose; this.vertices = vertices; this.sprite = sprite; this.light = light;
    }

    static TextureAtlasSprite sprite() { return Minecraft.getInstance().getAtlasManager().get(TILE); }

    void box(double cx, double y, double cz, double w, double h, double d, int rgb, int material, int emission) {
        float x0=(float)(cx-w/2), x1=(float)(cx+w/2), y0=(float)y, y1=(float)(y+h), z0=(float)(cz-d/2), z1=(float)(cz+d/2);
        float u0 = sprite.getU(((material % 2)*8 + .12F)/16F), u1 = sprite.getU(((material % 2)*8 + 7.88F)/16F);
        float v0 = sprite.getV(((material / 2)*8 + .12F)/16F), v1 = sprite.getV(((material / 2)*8 + 7.88F)/16F);
        int packedLight = emission == 15 ? 0xf000f0 : (light & 0xf00000) | Math.max(light & 0xf0, emission << 4);
        for (int f = 0; f < FACES.length; f++) {
            int k=SHADE[f], col=0xff000000 | ((rgb>>16 & 255)*k/255)<<16 | ((rgb>>8 & 255)*k/255)<<8 | (rgb&255)*k/255;
            int[] n=NORMALS[f];
            for (int j=0; j<4; j++) {
                int corner=FACES[f][j];
                vertices.addVertex(pose,(corner&1)==0?x0:x1,(corner&2)==0?y0:y1,(corner&4)==0?z0:z1)
                    .setColor(col).setUv(j==0||j==3?u0:u1,j<2?v1:v0).setLight(packedLight).setNormal(pose,n[0],n[1],n[2]);
            }
        }
    }
}
