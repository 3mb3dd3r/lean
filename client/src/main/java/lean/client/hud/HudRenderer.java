package lean.client.hud;

import lean.client.Profile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.opengl.GL11;

import java.util.List;

/** Draws HUD elements at their profile positions, with their look, and works out where each one sits. */
public final class HudRenderer {
    private static final int[] BOX = new int[4];
    /** Dev only: nanoseconds per element (by index), collected while non-null. */
    public static long[] timings;

    private HudRenderer() {
    }

    public static void draw(Minecraft mc, Profile profile, List<HudElement> elements, boolean preview, int ticks) {
        ScaledResolution res = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        FontRenderer font = mc.fontRendererObj;
        for (int i = 0; i < elements.size(); i++) {
            HudElement element = elements.get(i);
            if (!element.visible()) {
                continue;
            }
            element.style().refresh(profile);
            if (bounds(res, font, profile, element, preview, BOX) == null) {
                continue;
            }
            long start = timings != null ? System.nanoTime() : 0;
            drawAt(font, element, BOX[0], BOX[1], preview, ticks);
            if (timings != null) {
                timings[i] += System.nanoTime() - start;
            }
        }
    }

    /** Draws one element with its look, top-left of its box at (x, y). The style must be fresh. */
    public static void drawAt(FontRenderer font, HudElement element, int x, int y, boolean preview, int ticks) {
        HudStyle s = element.style();
        int inset = s.inset();
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0f);
        if (s.scale != 1f) {
            GL11.glScalef(s.scale, s.scale, 1f);
        }
        if (s.background || s.border) {
            frame(s, element.width(font, preview) + 2 * inset, element.height(font, preview) + 2 * inset, ticks);
        }
        GL11.glColor4f(1f, 1f, 1f, 1f);
        element.draw(font, inset, inset, s.rainbow ? HudStyle.rainbow(ticks) : s.textColor, preview);
        GL11.glPopMatrix();
    }

    private static void frame(HudStyle s, int w, int h, int ticks) {
        s.frameW = w;
        s.frameH = h;
        s.frameBorder = s.borderRainbow ? HudStyle.rainbow(ticks) & 0x00FFFFFF | s.borderColor & 0xFF000000 : s.borderColor;
        long stamp = (((long) s.version * 4099L + w) * 4099L + h) * 31L + s.frameBorder;
        s.frameCache.draw(0, 0, stamp, false, s);
    }

    /**
     * Fills {@code box} with {left, top, width, height} in scaled GUI pixels (look included),
     * kept fully on screen, and returns it; null when the element has nothing to show.
     */
    public static int[] bounds(ScaledResolution res, FontRenderer font, Profile profile, HudElement element, boolean preview, int[] box) {
        int width = element.width(font, preview);
        if (width <= 0) {
            return null;
        }
        HudStyle s = element.style();
        int inset = 2 * s.inset();
        int w = Math.round((width + inset) * s.scale);
        int h = Math.round((element.height(font, preview) + inset) * s.scale);
        int screenW = res.getScaledWidth();
        int screenH = res.getScaledHeight();
        int x = Math.round(profile.position(element.id(), "x") / 100f * screenW);
        int y = Math.round(profile.position(element.id(), "y") / 100f * screenH);
        box[0] = Math.max(0, Math.min(x, screenW - w));
        box[1] = Math.max(0, Math.min(y, screenH - h));
        box[2] = w;
        box[3] = h;
        return box;
    }
}
