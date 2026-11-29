package lean.client.hud;

import lean.client.Profile;
import lean.client.mod.Option;

import java.util.ArrayList;
import java.util.List;

/**
 * The look every HUD mod shares (Lunar style): scale, text color with rainbow, shadow, brackets,
 * alignment, background, border and padding. Values are read from the profile only when it
 * changed ({@link Profile#version()}), so a frame costs one int compare per element.
 */
public final class HudStyle implements GlCache.Painter {
    public static final String[] BRACKETS = {"none", "square", "round", "angle"};
    private static final String[] BRACKET_LABELS = {"None", "[ ]", "( )", "< >"};
    private static final String[] OPEN = {"", "[", "(", "<"};
    private static final String[] CLOSE = {"", "]", ")", ">"};
    public static final String[] ALIGN = {"left", "center", "right"};
    private static final String[] ALIGN_LABELS = {"Left", "Center", "Right"};

    private final String id;
    private final Option.Slider scaleOpt = new Option.Slider("scale", "Scale", 1f, 0.5f, 2.5f, 0.05f, "x");
    private final Option.Color textOpt = new Option.Color("textColor", "Text color", Option.Color.HUD, false, true);
    private final Option.Toggle shadowOpt = new Option.Toggle("shadow", "Text shadow", true) {
        @Override
        public boolean get(Profile p, String section) {
            return p.has(section, key) ? super.get(p, section) : p.hudShadow();
        }
    };
    private final Option.Choice bracketsOpt;
    private final Option.Choice alignOpt;
    private final Option.Toggle backgroundOpt = new Option.Toggle("background", "Background", false);
    private final Option.Color backgroundColorOpt = new Option.Color("backgroundColor", "Background color", 0x6F000000, true, false);
    private final Option.Toggle borderOpt = new Option.Toggle("border", "Border", false);
    private final Option.Color borderColorOpt = new Option.Color("borderColor", "Border color", 0xA0000000, true, true);
    private final Option.Slider borderWidthOpt = new Option.Slider("borderWidth", "Border thickness", 1f, 0.5f, 3f, 0.5f, "px");
    private final Option.Slider paddingOpt = new Option.Slider("padding", "Padding", 2f, 0f, 10f, 1f, "px");
    private final List<Option> options = new ArrayList<Option>();

    public float scale = 1f;
    public int textColor = 0xFFFFFFFF;
    public boolean rainbow;
    public boolean shadow = true;
    public int brackets;
    public int align;
    public boolean background;
    public int backgroundColor;
    public boolean border;
    public int borderColor;
    public boolean borderRainbow;
    public float borderWidth = 1f;
    public int padding;
    /** Bumped when any value changed. */
    public int version;
    private int seen = Integer.MIN_VALUE;
    /** The recorded background and border, and what it was recorded for (set by HudRenderer). */
    final GlCache frameCache = new GlCache();
    int frameW;
    int frameH;
    int frameBorder;

    /**
     * @param text whether the mod draws text the look options apply to (brackets, alignment)
     */
    public HudStyle(String id, boolean text, String bracketsDefault, String alignDefault) {
        this.id = id;
        bracketsOpt = new Option.Choice("brackets", "Brackets", bracketsDefault, BRACKETS, BRACKET_LABELS);
        alignOpt = new Option.Choice("align", "Text alignment", alignDefault, ALIGN, ALIGN_LABELS);
        options.add(scaleOpt);
        options.add(textOpt);
        options.add(shadowOpt);
        if (text) {
            options.add(bracketsOpt);
            options.add(alignOpt);
        }
        options.add(backgroundOpt);
        options.add(backgroundColorOpt.onlyWith("background"));
        options.add(borderOpt);
        options.add(borderColorOpt.onlyWith("border"));
        options.add(borderWidthOpt.onlyWith("border"));
        options.add(paddingOpt);
    }

    public HudStyle(String id) {
        this(id, true, "none", "left");
    }

    public List<Option> options() {
        return options;
    }

    /** Re-reads the profile if it changed since the last call. */
    public void refresh(Profile p) {
        if (p.version() == seen) {
            return;
        }
        seen = p.version();
        float s = scaleOpt.get(p, id);
        int tc = textOpt.get(p, id);
        boolean rb = textOpt.rainbow(p, id);
        boolean sh = shadowOpt.get(p, id);
        int br = bracketsOpt.index(p, id);
        int al = alignOpt.index(p, id);
        boolean bg = backgroundOpt.get(p, id);
        int bgc = backgroundColorOpt.get(p, id);
        boolean bo = borderOpt.get(p, id);
        int boc = borderColorOpt.get(p, id);
        boolean borb = borderColorOpt.rainbow(p, id);
        float bw = borderWidthOpt.get(p, id);
        int pad = Math.round(paddingOpt.get(p, id));
        if (s != scale || tc != textColor || rb != rainbow || sh != shadow || br != brackets || al != align || bg != background
            || bgc != backgroundColor || bo != border || boc != borderColor || borb != borderRainbow || bw != borderWidth || pad != padding) {
            scale = s;
            textColor = tc;
            rainbow = rb;
            shadow = sh;
            brackets = br;
            align = al;
            background = bg;
            backgroundColor = bgc;
            border = bo;
            borderColor = boc;
            borderRainbow = borb;
            borderWidth = bw;
            padding = pad;
            version++;
        }
    }

    /** Space around the content: padding only counts with a background or border to fill it. */
    public int inset() {
        return background || border ? padding + (border ? (int) Math.ceil(borderWidth) : 0) : 0;
    }

    public String open() {
        return OPEN[brackets];
    }

    public String close() {
        return CLOSE[brackets];
    }

    /** Paints the background and border into {@link #frameCache}. */
    @Override
    public void paint() {
        float b = border ? borderWidth : 0f;
        int w = frameW;
        int h = frameH;
        Batch.beginBoxes();
        if (background) {
            Batch.box(b, b, w - b, h - b, backgroundColor);
        }
        if (border) {
            Batch.box(0, 0, w, b, frameBorder);
            Batch.box(0, h - b, w, h, frameBorder);
            Batch.box(0, b, b, h - b, frameBorder);
            Batch.box(w - b, b, w, h - b, frameBorder);
        }
        Batch.endBoxes();
    }

    /** The rainbow color for a tick count: one step per game tick, a full turn every 5 seconds. */
    public static int rainbow(int ticks) {
        return 0xFF000000 | (java.awt.Color.HSBtoRGB((ticks % 100) / 100f, 0.75f, 1f) & 0xFFFFFF);
    }
}
