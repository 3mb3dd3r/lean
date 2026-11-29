package lean.client.hud;

import net.minecraft.client.renderer.GLAllocation;
import org.lwjgl.opengl.GL11;

/**
 * Records a HUD element's drawing into an OpenGL display list and replays it every frame,
 * re-recording only when the element's content changes (its stamp). Minecraft 1.7's text is
 * drawn letter by letter in immediate mode, which is most of what a text HUD costs; replaying a
 * compiled list is close to free.
 */
public final class GlCache {
    /** Draws the element at (0, 0). */
    public interface Painter {
        void paint();
    }

    /** Bumped when resources reload (textures get new ids), so every list is recorded again. */
    private static int generation;

    /** Dev only: draw without recording (the autotest compares both). */
    public static boolean disabled;

    private int list = -1;
    private boolean valid;
    private long stamp;
    private int recordedGeneration;
    private boolean warmed;

    public static void invalidateAll() {
        generation++;
    }

    /**
     * Draws at (x, y). {@code warmFirst}: content with letters outside ASCII may make the font
     * load a glyph page on first use, which must not happen while recording, so such content is
     * drawn directly once before it is recorded.
     */
    public void draw(int x, int y, long stamp, boolean warmFirst, Painter painter) {
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0f);
        if (disabled) {
            painter.paint();
            GL11.glPopMatrix();
            return;
        }
        if (!valid || stamp != this.stamp || recordedGeneration != generation) {
            if (warmFirst && !warmed) {
                warmed = true;
                painter.paint();
                GL11.glPopMatrix();
                return;
            }
            if (list < 0) {
                list = GLAllocation.generateDisplayLists(1);
            }
            GL11.glNewList(list, GL11.GL_COMPILE);
            painter.paint();
            GL11.glEndList();
            valid = true;
            warmed = false;
            this.stamp = stamp;
            recordedGeneration = generation;
        }
        GL11.glCallList(list);
        GL11.glPopMatrix();
    }
}
