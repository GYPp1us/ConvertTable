package com.example.converttable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

/** A healthy refuge carries light along its living roots and between its two actual plants. */
record CanopyAurora(Vec3 shrub, Vec3 spruce, int skyDarkness) {
    private static final Vec3 CORE = new Vec3(.5, 1.035, .5);
    private static final int SEGMENTS = 22;

    void draw(double time, AuroraLines pen, PoseStack.Pose matrix, VertexConsumer buffer) {
        root(shrub, time, pen);
        root(spruce, time + 27, pen);
        Vec3 start = shrub.add(0, .65, 0);
        Vec3 end = spruce.add(0, 2.60, 0);
        Vec3 span = end.subtract(start);
        Vec3 side = new Vec3(-span.z, 0, span.x).normalize();
        // The sheets rise over the walkable headroom between shrub and spruce.
        for (int band = 0; band < 2; band++) {
            Vec3 lower = hem(start, end, side, 0, band, time);
            Vec3 upper = crest(lower, 0, band, time);
            int previousAlpha = 0;
            int green = band == 0 ? 0x62E6BE : 0xA69EF8;
            int blue = band == 0 ? 0xA4C8F4 : 0xB4EBFF;
            for (int section = 1; section <= SEGMENTS; section++) {
                double u = (double)section / SEGMENTS;
                Vec3 nextLower = hem(start, end, side, u, band, time);
                Vec3 nextUpper = crest(nextLower, u, band, time);
                int intensity = (int)((87 + 5 * Math.clamp(skyDarkness, 0, 11))
                    * Math.sin(Math.PI * u) * (.83 + .17 * Math.sin(18 * u - time * .034)));
                int a = AuroraLines.color(green, previousAlpha), b = AuroraLines.color(green, intensity);
                int c = AuroraLines.color(blue, 2 + intensity / 10), d = AuroraLines.color(blue, 2 + previousAlpha / 10);
                quad(matrix, buffer, lower, nextLower, nextUpper, upper, a, b, c, d);
                quad(matrix, buffer, upper, nextUpper, nextLower, lower, d, c, b, a);
                pen.edge(lower, nextLower, .012, AuroraLines.color(green, intensity + 16));
                if (section % 3 == 0)
                    pen.edge(nextLower, nextLower.lerp(nextUpper, .68), .006, AuroraLines.color(blue, intensity / 2));
                lower = nextLower;
                upper = nextUpper;
                previousAlpha = intensity;
            }
        }
    }

    private static Vec3 hem(Vec3 start, Vec3 end, Vec3 side, double u, int band, double time) {
        double arch = Math.sin(Math.PI * u);
        double bend = (.16 * Math.sin(6.4 * u + time * .018) + .15 * band) * arch;
        Vec3 towardCore = CORE.subtract(start.lerp(end, .5));
        Vec3 outward = new Vec3(towardCore.x, 0, towardCore.z).normalize();
        Vec3 mid = new Vec3(.5, 5.55 + .29 * band, .5).add(outward.scale(.6));
        return start.scale((1-u)*(1-u)).add(mid.scale(2*(1-u)*u)).add(end.scale(u*u))
            .add(side.scale(bend)).add(0, arch * .10 * Math.sin(9*u-time*.027), 0);
    }

    private static Vec3 crest(Vec3 base, double u, int band, double time) {
        double fringe = .64 + .29 * Math.sin(14*u - .041*time + band) + .1 * Math.sin(31*u + .025*time);
        return base.add(0, .04 + Math.sin(Math.PI*u) * fringe, 0);
    }

    private static void quad(PoseStack.Pose matrix, VertexConsumer buffer, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             int ca, int cb, int cc, int cd) {
        buffer.addVertex(matrix, (float)a.x, (float)a.y, (float)a.z).setColor(ca);
        buffer.addVertex(matrix, (float)b.x, (float)b.y, (float)b.z).setColor(cb);
        buffer.addVertex(matrix, (float)c.x, (float)c.y, (float)c.z).setColor(cc);
        buffer.addVertex(matrix, (float)d.x, (float)d.y, (float)d.z).setColor(cd);
    }

    private static void root(Vec3 plant, double time, AuroraLines pen) {
        Vec3 end = new Vec3(plant.x, CORE.y, plant.z);
        Vec3 vector = end.subtract(CORE);
        Vec3 normal = new Vec3(-vector.z, 0, vector.x).normalize();
        Vec3 prev = CORE;
        for (int piece = 1; piece <= 12; piece++) {
            double u = piece / 12D;
            Vec3 next = CORE.lerp(end, u).add(normal.scale(.075 * Math.sin(11*u) * Math.sin(Math.PI*u)));
            double pulse = Math.max(0, Math.cos(2*Math.PI*u - time*.055));
            int color = AuroraLines.color(0x9DE0BD, (int)(39 + 100 * pulse*pulse*pulse));
            pen.edge(prev, next, .009, color);
            if (piece == 4 || piece == 8) {
                double turn = piece == 4 ? .23 : -.23;
                Vec3 branch = next.add(normal.scale(turn)).add(vector.scale(.08));
                pen.edge(next, branch, .006, color);
            }
            prev = next;
        }
    }
}
