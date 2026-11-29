package lean.client.feature;

import lean.client.LeanClient;
import lean.client.Profile;
import net.minecraft.client.gui.Gui;
import org.lwjgl.opengl.GL11;

/** Crosshair: a drawn crosshair in place of the game's icon. A few flat rectangles a frame. */
public final class Crosshair {
    private Crosshair() {}

    private static int seen = -1;
    private static boolean enabled;
    private static String style;
    private static int color;
    private static int size;
    private static int gap;
    private static int thickness;
    private static boolean dot;
    private static boolean outline;

    public static boolean on() {
        LeanClient c = LeanClient.get();
        Profile p = c.profile();
        if (p == null) {
            return false;
        }
        if (p.version() != seen) {
            seen = p.version();
            enabled = p.enabled("crosshair");
            style = p.text("crosshair", "style", "cross");
            color = p.color("crosshair", "color", 0xFFFFFFFF);
            size = Math.round(p.number("crosshair", "size", 5f));
            gap = Math.round(p.number("crosshair", "gap", 2f));
            thickness = Math.round(p.number("crosshair", "thickness", 1f));
            dot = p.flag("crosshair", "dot", false);
            outline = p.flag("crosshair", "outline", true);
        }
        return enabled;
    }

    /** Draws centered on the screen pixel (cx, cy). */
    public static void draw(int cx, int cy) {
        if (outline) {
            shape(cx, cy, 1, 0xC0000000);
        }
        shape(cx, cy, 0, color);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1f, 1f, 1f, 1f);
    }

    /** The shape, grown by {@code grow} pixels on every side (for the outline). */
    private static void shape(int cx, int cy, int grow, int argb) {
        int t = thickness;
        int lo = -(t - 1) / 2;
        int a0 = cy + lo;
        int a1 = a0 + t;
        int b0 = cx + lo;
        int b1 = b0 + t;
        boolean tShape = "t".equals(style);
        if ("square".equals(style)) {
            int r = gap + size;
            ring(cx - r, cy - r, cx + 1 + r, cy + 1 + r, t, grow, argb);
        } else if (!"dot".equals(style)) {
            int near = gap + (t + 1) / 2;
            int far = near + size;
            rect(cx + near, a0, cx + far, a1, grow, argb);   // right
            rect(cx + 1 - far, a0, cx + 1 - near, a1, grow, argb); // left
            rect(b0, cy + near, b1, cy + far, grow, argb);   // down
            if (!tShape) {
                rect(b0, cy + 1 - far, b1, cy + 1 - near, grow, argb); // up
            }
        }
        if (dot || "dot".equals(style)) {
            int d = "dot".equals(style) ? Math.max(2, t + 1) : t;
            int d0 = -(d - 1) / 2;
            rect(cx + d0, cy + d0, cx + d0 + d, cy + d0 + d, grow, argb);
        }
    }

    private static void ring(int x0, int y0, int x1, int y1, int t, int grow, int argb) {
        rect(x0, y0, x1, y0 + t, grow, argb);
        rect(x0, y1 - t, x1, y1, grow, argb);
        rect(x0, y0 + t, x0 + t, y1 - t, grow, argb);
        rect(x1 - t, y0 + t, x1, y1 - t, grow, argb);
    }

    private static void rect(int x0, int y0, int x1, int y1, int grow, int argb) {
        Gui.drawRect(x0 - grow, y0 - grow, x1 + grow, y1 + grow, argb);
    }
}
