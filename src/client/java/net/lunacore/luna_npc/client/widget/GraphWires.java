package net.lunacore.luna_npc.client.widget;

import net.minecraft.client.gui.GuiGraphicsExtractor;

// The connector drawing shared by the node graphs: a cubic wire with horizontal tangents and an arrow head.
final class GraphWires {

    private GraphWires() {
    }

    static void bezier(GuiGraphicsExtractor graphics, int x0, int y0, int x3, int y3, int thickness, int color) {
        bezier(graphics, x0, y0, 1, x3, y3, 1, thickness, color);
    }

    // Leaves heading fromDir and arrives heading toDir (+1 right, -1 left); each span between samples is one
    // rotated quad and the sample count scales with the on-screen length.
    static void bezier(GuiGraphicsExtractor graphics, int x0, int y0, int fromDir, int x3, int y3, int toDir,
                       int thickness, int color) {
        int pull = Math.max(18, Math.abs(x3 - x0) / 2);
        double x1 = x0 + fromDir * pull;
        double x2 = x3 - toDir * pull;
        int steps = Math.clamp((Math.abs(x3 - x0) + Math.abs(y3 - y0)) / 8, 8, 40);
        double px = x0;
        double py = y0;
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            double mt = 1 - t;
            double bx = mt * mt * mt * x0 + 3 * mt * mt * t * x1 + 3 * mt * t * t * x2 + t * t * t * x3;
            double by = mt * mt * mt * y0 + 3 * mt * mt * t * y0 + 3 * mt * t * t * y3 + t * t * t * y3;
            segment(graphics, px, py, bx, by, thickness, color);
            px = bx;
            py = by;
        }
    }

    static void segment(GuiGraphicsExtractor graphics, double x0, double y0, double x1, double y1, int thickness,
                        int color) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        double len = Math.sqrt(dx * dx + dy * dy);
        if (len < 0.5) {
            return;
        }
        org.joml.Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate((float) x0, (float) y0);
        pose.rotate((float) Math.atan2(dy, dx));
        graphics.fill(0, 0, (int) Math.round(len) + 1, thickness, color);
        pose.popMatrix();
    }

    static void arrowInto(GuiGraphicsExtractor graphics, int x, int y, int color) {
        arrowInto(graphics, x, y, 1, color);
    }

    static void arrowInto(GuiGraphicsExtractor graphics, int x, int y, int dir, int color) {
        segment(graphics, x - 4 * dir, y - 3, x, y, 1, color);
        segment(graphics, x - 4 * dir, y + 3, x, y, 1, color);
    }
}
