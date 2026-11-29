package lean.client.hud;

import lean.client.LeanClient;
import net.minecraft.client.gui.FontRenderer;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * A HUD element made of text lines. Subclasses write the current lines in {@link #collect}
 * (once per tick); the lines with their look applied (brackets, alignment), their widths and
 * their drawing (a {@link GlCache}) are kept until the lines or the look change, so a frame only
 * replays what was recorded.
 */
public abstract class TextElement implements HudElement, GlCache.Painter {
    protected final LeanClient client;
    private final String id;
    protected final HudStyle style;
    private final Lines scratch = new Lines();
    private final Lines raw = new Lines();
    private final Block live = new Block();
    private final Lines sampleScratch = new Lines();
    private final Lines sampleRaw = new Lines();
    private final Block sample = new Block();
    private final GlCache cache = new GlCache();
    private int version;
    // What paint() draws; set right before the cache may call it.
    private FontRenderer paintFont;
    private Block paintBlock;
    private int paintColor;
    private boolean paintPlain;

    /** Text lines with an optional color each (ARGB; 0 means the element's text color). */
    public static final class Lines {
        private final List<String> text = new ArrayList<String>(4);
        private int[] colors = new int[4];

        public void add(String line) {
            add(line, 0);
        }

        public void add(String line, int argb) {
            if (text.size() == colors.length) {
                int[] grown = new int[colors.length * 2];
                System.arraycopy(colors, 0, grown, 0, colors.length);
                colors = grown;
            }
            colors[text.size()] = argb;
            text.add(line);
        }

        public int size() {
            return text.size();
        }

        public boolean isEmpty() {
            return text.isEmpty();
        }

        void clear() {
            text.clear();
        }

        boolean sameAs(Lines o) {
            if (!text.equals(o.text)) {
                return false;
            }
            for (int i = 0; i < text.size(); i++) {
                if (colors[i] != o.colors[i]) {
                    return false;
                }
            }
            return true;
        }

        void copyFrom(Lines o) {
            text.clear();
            for (int i = 0; i < o.size(); i++) {
                add(o.text.get(i), o.colors[i]);
            }
        }
    }

    /** Lines ready to draw: decorated, measured. */
    private static final class Block {
        String[] text = new String[0];
        int[] colors = new int[0];
        int[] widths = new int[0];
        int width;
        boolean plain;
        boolean ascii;
        int styleVersion = Integer.MIN_VALUE;
    }

    protected TextElement(LeanClient client, String id) {
        this(client, id, new HudStyle(id));
    }

    protected TextElement(LeanClient client, String id, HudStyle style) {
        this.client = client;
        this.id = id;
        this.style = style;
    }

    /** Adds the lines to show right now; nothing when the element should be hidden. */
    protected abstract void collect(Lines out);

    /** Lines shown in the HUD editor and menu when the element has nothing to show. */
    protected abstract void sample(Lines out);

    /** Width of a column left of the text for icons drawn by {@link #drawIcons} (0: none). */
    protected int iconWidth() {
        return 0;
    }

    /** Draws icons for each line, live (not recorded). {@code sample}: the sample lines are shown. */
    protected void drawIcons(int x, int y, int step, boolean sample) {
    }

    @Override
    public final String id() {
        return id;
    }

    @Override
    public HudStyle style() {
        return style;
    }

    @Override
    public boolean visible() {
        return client.profile().enabled(id);
    }

    @Override
    public final void tick() {
        style.refresh(client.profile());
        scratch.clear();
        if (client.mc().thePlayer != null) {
            collect(scratch);
        }
        if (!scratch.sameAs(raw) || live.styleVersion != style.version) {
            raw.copyFrom(scratch);
            decorate(client.mc().fontRendererObj, raw, live);
            version++;
        }
    }

    private void decorate(FontRenderer font, Lines from, Block to) {
        int n = from.size();
        if (to.text.length != n) {
            to.text = new String[n];
            to.colors = new int[n];
            to.widths = new int[n];
        }
        String open = style.open();
        String close = style.close();
        to.width = 0;
        to.ascii = true;
        to.plain = true;
        for (int i = 0; i < n; i++) {
            String s = open.isEmpty() ? from.text.get(i) : open + from.text.get(i) + close;
            to.text[i] = s;
            to.colors[i] = from.colors[i];
            to.widths[i] = font.getStringWidth(s);
            to.width = Math.max(to.width, to.widths[i]);
            to.plain &= Batch.plain(s);
            for (int c = 0; c < s.length() && to.ascii; c++) {
                to.ascii = s.charAt(c) <= 127;
            }
        }
        to.styleVersion = style.version;
    }

    /** Whether the sample is shown: in a preview, while there is nothing live to show. */
    protected final boolean showingSample(boolean preview) {
        return preview && raw.isEmpty();
    }

    private Block shown(FontRenderer font, boolean preview) {
        if (!showingSample(preview)) {
            return live;
        }
        // Previews are not gameplay; the sample follows option changes there.
        sampleScratch.clear();
        sample(sampleScratch);
        if (!sampleScratch.sameAs(sampleRaw) || sample.styleVersion != style.version) {
            sampleRaw.copyFrom(sampleScratch);
            decorate(font, sampleRaw, sample);
            version++;
        }
        return sample;
    }

    @Override
    public int width(FontRenderer font, boolean preview) {
        Block b = shown(font, preview);
        return b.text.length == 0 ? 0 : iconWidth() + b.width;
    }

    @Override
    public int height(FontRenderer font, boolean preview) {
        int n = shown(font, preview).text.length;
        return n == 0 ? 0 : n * (font.FONT_HEIGHT + 1) - 1;
    }

    @Override
    public void draw(FontRenderer font, int x, int y, int color, boolean preview) {
        Block b = shown(font, preview);
        boolean isSample = b == sample;
        if (iconWidth() > 0) {
            drawIcons(x, y, font.FONT_HEIGHT + 1, isSample);
        }
        paintFont = font;
        paintBlock = b;
        paintColor = color;
        paintPlain = b.ascii && b.plain && Batch.fontReady(font);
        long stamp = ((long) version << 32) | ((long) (color & 0xFFFFFF) << 3) | (paintPlain ? 4 : 0) | (style.shadow ? 2 : 0) | (isSample ? 1 : 0);
        cache.draw(x + iconWidth(), y, stamp, !b.ascii, this);
    }

    @Override
    public final void paint() {
        Block b = paintBlock;
        int step = paintFont.FONT_HEIGHT + 1;
        boolean shadow = style.shadow;
        if (paintPlain) {
            Batch.beginText(client.mc());
        } else {
            GL11.glEnable(GL11.GL_BLEND);
        }
        for (int i = 0; i < b.text.length; i++) {
            int lx = style.align == 1 ? (b.width - b.widths[i]) / 2 : style.align == 2 ? b.width - b.widths[i] : 0;
            int c = b.colors[i] == 0 ? paintColor : b.colors[i];
            if (paintPlain) {
                Batch.text(paintFont, b.text[i], lx, i * step, c, shadow);
            } else {
                paintFont.drawString(b.text[i], lx, i * step, c, shadow);
            }
        }
        if (paintPlain) {
            Batch.endText();
        }
    }

    /** "Pots: 6", "6 Pots" or "6", by the mod's {@code label} option. */
    protected final String label(String name, String value) {
        return label(name, value, "before");
    }

    protected final String label(String name, String value, String fallback) {
        String mode = client.profile().text(id, "label", fallback);
        if ("after".equals(mode)) {
            return value + " " + name;
        }
        return "none".equals(mode) ? value : name + ": " + value;
    }
}
