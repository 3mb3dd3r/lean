package lean.client.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.util.List;

/**
 * Draws HUD text and boxes as one batch each, instead of Minecraft 1.7's one draw call per
 * letter. The glyph quads match the game's own font renderer (same texture, cells and widths).
 * Only plain ASCII in the default font is batched; anything else uses the game's renderer.
 */
public final class Batch {
    private static final ResourceLocation ASCII = new ResourceLocation("textures/font/ascii.png");

    private Batch() {
    }

    /** Whether these lines can be batched: printable ASCII, no formatting codes. */
    public static boolean plain(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            if (!plain(lines.get(i))) {
                return false;
            }
        }
        return true;
    }

    public static boolean plain(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 32 || c > 126) {
                return false;
            }
        }
        return true;
    }

    /** Whether the font draws from the ASCII page right now (not the forced-Unicode font). */
    public static boolean fontReady(FontRenderer font) {
        return !font.getUnicodeFlag();
    }

    public static void beginText(Minecraft mc) {
        mc.getTextureManager().bindTexture(ASCII);
        // Lines can be partly see-through (blinking effects, colors with alpha).
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(770, 771, 1, 0);
        Tessellator.instance.startDrawingQuads();
    }

    /** Adds a line like FontRenderer.drawString(s, x, y, color, shadow). Call between begin/end. */
    public static void text(FontRenderer font, String s, int x, int y, int color, boolean shadow) {
        if ((color & 0xFC000000) == 0) {
            color |= 0xFF000000;
        }
        if (shadow) {
            glyphs(font, s, x + 1, y + 1, (color & 0xFCFCFC) >> 2 | color & 0xFF000000);
        }
        glyphs(font, s, x, y, color);
    }

    private static void glyphs(FontRenderer font, String s, float x, float y, int argb) {
        Tessellator t = Tessellator.instance;
        t.setColorRGBA_I(argb & 0xFFFFFF, argb >>> 24);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int w = font.getCharWidth(c);
            if (c != ' ') {
                float u = (c % 16) * 8;
                float v = (c / 16) * 8;
                float cw = w - 1.01f;
                t.addVertexWithUV(x, y, 0, u / 128f, v / 128f);
                t.addVertexWithUV(x, y + 7.99f, 0, u / 128f, (v + 7.99f) / 128f);
                t.addVertexWithUV(x + cw, y + 7.99f, 0, (u + cw) / 128f, (v + 7.99f) / 128f);
                t.addVertexWithUV(x + cw, y, 0, (u + cw) / 128f, v / 128f);
            }
            x += w;
        }
    }

    public static void endText() {
        Tessellator.instance.draw();
    }

    public static void beginBoxes() {
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.glBlendFunc(770, 771, 1, 0);
        Tessellator.instance.startDrawingQuads();
    }

    /** Adds a filled box like Gui.drawRect. Call between beginBoxes/endBoxes. */
    public static void box(float x0, float y0, float x1, float y1, int argb) {
        Tessellator t = Tessellator.instance;
        t.setColorRGBA_I(argb & 0xFFFFFF, argb >>> 24);
        t.addVertex(x0, y1, 0);
        t.addVertex(x1, y1, 0);
        t.addVertex(x1, y0, 0);
        t.addVertex(x0, y0, 0);
    }

    public static void endBoxes() {
        Tessellator.instance.draw();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
    }
}
