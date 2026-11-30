package com.example.converttable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

/** Small, two-sided luminous ribbons in world units. Alpha controls their additive intensity. */
final class AuroraLines {
    static final double TAU = Math.PI * 2;
    private final PoseStack.Pose pose;
    private final VertexConsumer buffer;

    AuroraLines(PoseStack.Pose pose, VertexConsumer buffer) {
        this.pose = pose;
        this.buffer = buffer;
    }

    void edge(Vec3 a, Vec3 b, double width, int color) {
        Vec3 delta = b.subtract(a);
        Vec3 side = Math.abs(delta.y) > Math.abs(delta.x) + Math.abs(delta.z)
            ? new Vec3(width, 0, 0) : new Vec3(-delta.z, 0, delta.x).normalize().scale(width);
        ribbon(a, b, side, color);
        ribbon(a, b, delta.cross(side).normalize().scale(width), color);
    }

    private void ribbon(Vec3 a, Vec3 b, Vec3 side, int color) {
        Vec3 p = a.add(side), q = a.subtract(side), r = b.subtract(side), s = b.add(side);
        vertex(p, color); vertex(q, color); vertex(r, color); vertex(s, color);
        vertex(s, color); vertex(r, color); vertex(q, color); vertex(p, color);
    }

    void crystal(Vec3 p, double radius, double height, int color) {
        Vec3 tip = p.add(0, height, 0), root = p.add(0, -height * .58, 0);
        for (int i = 0; i < 4; i++) {
            Vec3 corner = p.add(Math.cos(i * Math.PI / 2) * radius, 0, Math.sin(i * Math.PI / 2) * radius);
            edge(corner, tip, .006, color);
            edge(root, corner, .0045, color);
        }
    }

    void ring(Vec3 center, double radius, double start, double span, int segments, double width, int color) {
        int steps = (int) Math.ceil(segments * Math.abs(span) / TAU);
        for (int i = 0; i < steps; i++) {
            double a = start + span * i / steps, b = start + span * (i + 1) / steps;
            edge(center.add(radius * Math.cos(a), 0, radius * Math.sin(a)),
                center.add(radius * Math.cos(b), 0, radius * Math.sin(b)), width, color);
        }
    }

    static int color(int rgb, int alpha) { return Math.clamp(alpha, 0, 255) << 24 | rgb; }
    private void vertex(Vec3 v, int color) {
        buffer.addVertex(pose, (float)v.x, (float)v.y, (float)v.z).setColor(color);
    }
}
