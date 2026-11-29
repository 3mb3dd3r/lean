package lean.client.hud;

import net.minecraft.client.gui.FontRenderer;

/**
 * Something drawn on the HUD whose position, on/off state and look live in the profile.
 *
 * <p>Performance contract: {@link #tick()} does the work (20 times a second, only while the
 * element is visible) and caches what to draw; {@link #width}, {@link #height} and {@link #draw}
 * run every frame and must not allocate or scan anything.
 */
public interface HudElement {
    /** Profile section name, e.g. "cps". */
    String id();

    /** Whether the profile has this element turned on. */
    boolean visible();

    /** Refreshes the cached content. Called every game tick while visible. */
    void tick();

    /** The shared look (scale, colors, background...). {@link HudRenderer} applies scale and the box. */
    HudStyle style();

    /** Size of the content in GUI pixels before scale and padding; 0 wide when there is nothing to show. */
    int width(FontRenderer font, boolean preview);

    int height(FontRenderer font, boolean preview);

    /**
     * Paints the content with its top-left corner at (x, y), in the element's own (scaled)
     * space. {@code color} is the text color for this frame (rainbow already applied). In the
     * HUD editor ({@code preview}) an element with nothing to show paints sample content.
     */
    void draw(FontRenderer font, int x, int y, int color, boolean preview);
}
