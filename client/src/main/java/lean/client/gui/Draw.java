package lean.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import org.lwjgl.opengl.GL11;

/** Drawing helpers for Lean's menus (flat, dark, one accent color). Menus only; never the HUD. */
public final class Draw {
    public static final int ACCENT = 0xFFF0384F;
    public static final int ACCENT_DIM = 0x60F0384F;
    public static final int PANEL = 0xF0141418;
    public static final int CARD = 0x18FFFFFF;
    public static final int CARD_HOT = 0x28FFFFFF;
    public static final int LINE = 0x24FFFFFF;
    public static final int TEXT = 0xFFFFFFFF;
    public static final int TEXT_2 = 0xFFB4B4BC;
    public static final int TEXT_3 = 0xFF74747E;
    public static final int ON = 0xFF3DD68C;
    public static final int OFF = 0xFF55555E;

    private Draw() {
    }

    public static void rect(int x0, int y0, int x1, int y1, int argb) {
        Gui.drawRect(x0, y0, x1, y1, argb);
    }

    public static void outline(int x0, int y0, int x1, int y1, int argb) {
        rect(x0, y0, x1, y0 + 1, argb);
        rect(x0, y1 - 1, x1, y1, argb);
        rect(x0, y0 + 1, x0 + 1, y1 - 1, argb);
        rect(x1 - 1, y0 + 1, x1, y1 - 1, argb);
    }

    public static void text(FontRenderer f, String s, int x, int y, int color) {
        f.drawString(s, x, y, color, false);
    }

    public static void centered(FontRenderer f, String s, int cx, int y, int color) {
        f.drawString(s, cx - f.getStringWidth(s) / 2, y, color, false);
    }

    public static void right(FontRenderer f, String s, int rx, int y, int color) {
        f.drawString(s, rx - f.getStringWidth(s), y, color, false);
    }

    /** Cuts a string to fit {@code width}, ending in "..". */
    public static String fit(FontRenderer f, String s, int width) {
        if (f.getStringWidth(s) <= width) {
            return s;
        }
        while (s.length() > 1 && f.getStringWidth(s + "..") > width) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "..";
    }

    /** An on/off pill, 20 x 10, at (x, y). */
    public static void toggle(int x, int y, boolean on, boolean hot) {
        rect(x, y, x + 20, y + 10, on ? ACCENT : hot ? 0xFF4A4A54 : 0xFF3A3A42);
        int k = on ? x + 11 : x + 1;
        rect(k, y + 1, k + 8, y + 9, 0xFFFFFFFF);
    }

    /** A checkerboard, shown under see-through colors. */
    public static void checker(int x0, int y0, int x1, int y1) {
        rect(x0, y0, x1, y1, 0xFFBDBDBD);
        for (int y = y0; y < y1; y += 3) {
            for (int x = x0 + ((y - y0) / 3 % 2) * 3; x < x1; x += 6) {
                rect(x, y, Math.min(x + 3, x1), Math.min(y + 3, y1), 0xFF7A7A7A);
            }
        }
    }

    /** A quad with a color per corner (top-left, top-right, bottom-right, bottom-left). */
    public static void gradient(int x0, int y0, int x1, int y1, int tl, int tr, int br, int bl) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        OpenGlHelper.glBlendFunc(770, 771, 1, 0);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        vertex(t, x1, y0, tr);
        vertex(t, x0, y0, tl);
        vertex(t, x0, y1, bl);
        vertex(t, x1, y1, br);
        t.draw();
        GL11.glShadeModel(GL11.GL_FLAT);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    private static void vertex(Tessellator t, int x, int y, int argb) {
        t.setColorRGBA_I(argb & 0xFFFFFF, argb >>> 24);
        t.addVertex(x, y, 0);
    }

    /** Clips drawing to a rectangle in GUI pixels until {@link #unclip()}. */
    public static void clip(Minecraft mc, int x0, int y0, int x1, int y1) {
        ScaledResolution res = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int s = res.getScaleFactor();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(x0 * s, mc.displayHeight - y1 * s, Math.max(0, (x1 - x0) * s), Math.max(0, (y1 - y0) * s));
    }

    public static void unclip() {
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    public static boolean inside(int mx, int my, int x0, int y0, int x1, int y1) {
        return mx >= x0 && mx < x1 && my >= y0 && my < y1;
    }
}
