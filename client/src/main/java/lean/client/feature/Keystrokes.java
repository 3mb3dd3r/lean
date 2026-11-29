package lean.client.feature;

import lean.client.LeanClient;
import lean.client.Profile;
import lean.client.hud.Batch;
import lean.client.hud.GlCache;
import lean.client.hud.HudElement;
import lean.client.hud.HudStyle;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

/** Movement keys, optionally the mouse buttons (with CPS) and the jump key, lit up while held. */
public final class Keystrokes implements HudElement, GlCache.Painter {
    private static final String ID = "keystrokes";
    private static final int KEY = 18;
    private static final int GAP = 1;
    private static final int SPACE = 10;
    private static final int WIDTH = 3 * KEY + 2 * GAP;

    private final LeanClient client;
    private final HudStyle style = new HudStyle(ID, false, "none", "left");
    /** W, A, S, D labels and widths, refreshed per tick since keys can be rebound. */
    private final String[] labels = new String[4];
    private final int[] labelWidths = new int[4];
    private int lmbWidth;
    private int rmbWidth;
    private boolean mouse;
    private boolean space;
    private boolean showCps;
    private int heldColor;
    private int idleColor;
    private int heldText;
    private int optionsVersion = Integer.MIN_VALUE;
    private int labelsVersion;
    private int lmbCps;
    private int rmbCps;
    private String lmbCpsText = "0 CPS";
    private String rmbCpsText = "0 CPS";
    /** Recorded drawing, redone only when a key's held state, a label, the CPS or the look changes. */
    private final GlCache cache = new GlCache();
    private FontRenderer paintFont;
    private int paintBits;
    private int paintColor;

    public Keystrokes(LeanClient client) {
        this.client = client;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public HudStyle style() {
        return style;
    }

    @Override
    public boolean visible() {
        return client.profile().enabled(ID);
    }

    @Override
    public void tick() {
        Profile p = client.profile();
        style.refresh(p);
        GameSettings gs = client.mc().gameSettings;
        FontRenderer font = client.mc().fontRendererObj;
        label(0, gs.keyBindForward, font);
        label(1, gs.keyBindLeft, font);
        label(2, gs.keyBindBack, font);
        label(3, gs.keyBindRight, font);
        if (lmbWidth == 0) {
            lmbWidth = font.getStringWidth("LMB");
            rmbWidth = font.getStringWidth("RMB");
        }
        if (p.version() != optionsVersion) {
            optionsVersion = p.version();
            mouse = p.flag(ID, "showMouse");
            space = p.flag(ID, "showSpace");
            showCps = p.flag(ID, "showCps", false);
            heldColor = p.color(ID, "pressedColor", 0xC0FFFFFF);
            idleColor = p.color(ID, "idleColor", 0x70000000);
            heldText = p.color(ID, "pressedTextColor", 0xFF000000);
            labelsVersion++;
        }
        if (showCps && mouse) {
            int l = client.cps().leftCps();
            int r = client.cps().rightCps();
            if (l != lmbCps || r != rmbCps) {
                lmbCps = l;
                rmbCps = r;
                lmbCpsText = l + " CPS";
                rmbCpsText = r + " CPS";
                labelsVersion++;
            }
        }
    }

    private void label(int i, KeyBinding key, FontRenderer font) {
        int code = key.getKeyCode();
        String label = code > 0 ? Keyboard.getKeyName(code) : "?";
        if (!label.equals(labels[i])) {
            labels[i] = label;
            labelWidths[i] = font.getStringWidth(label);
            labelsVersion++;
        }
    }

    @Override
    public int width(FontRenderer font, boolean preview) {
        return labels[0] == null ? 0 : WIDTH;
    }

    @Override
    public int height(FontRenderer font, boolean preview) {
        return 2 * KEY + GAP + (mouse ? GAP + KEY : 0) + (space ? GAP + SPACE : 0);
    }

    @Override
    public void draw(FontRenderer font, int x, int y, int color, boolean preview) {
        GameSettings gs = client.mc().gameSettings;
        int bits = (gs.keyBindForward.getIsKeyPressed() ? 1 : 0)
            | (gs.keyBindLeft.getIsKeyPressed() ? 2 : 0)
            | (gs.keyBindBack.getIsKeyPressed() ? 4 : 0)
            | (gs.keyBindRight.getIsKeyPressed() ? 8 : 0)
            | (gs.keyBindAttack.getIsKeyPressed() ? 16 : 0)
            | (gs.keyBindUseItem.getIsKeyPressed() ? 32 : 0)
            | (gs.keyBindJump.getIsKeyPressed() ? 64 : 0)
            | (style.shadow ? 512 : 0)
            | (Batch.fontReady(font) ? 1024 : 0);
        paintFont = font;
        paintBits = bits;
        paintColor = color;
        long stamp = ((long) (color & 0xFFFFFF) << 40) ^ ((long) labelsVersion << 11) ^ bits;
        cache.draw(x, y, stamp, false, this);
    }

    @Override
    public void paint() {
        FontRenderer font = paintFont;
        int b = paintBits;
        int half = (WIDTH - GAP) / 2;
        int row2 = KEY + GAP;
        int row3 = row2 + KEY + GAP;
        int spaceRow = mouse ? row3 + KEY + GAP : row3;
        // Boxes in one batch, then labels in one batch.
        Batch.beginBoxes();
        Batch.box(KEY + GAP, 0, 2 * KEY + GAP, KEY, fill(b, 1));
        Batch.box(0, row2, KEY, row2 + KEY, fill(b, 2));
        Batch.box(KEY + GAP, row2, 2 * KEY + GAP, row2 + KEY, fill(b, 4));
        Batch.box(2 * (KEY + GAP), row2, WIDTH, row2 + KEY, fill(b, 8));
        if (mouse) {
            Batch.box(0, row3, half, row3 + KEY, fill(b, 16));
            Batch.box(half + GAP, row3, WIDTH, row3 + KEY, fill(b, 32));
        }
        if (space) {
            boolean held = (b & 64) != 0;
            Batch.box(0, spaceRow, WIDTH, spaceRow + SPACE, held ? heldColor : idleColor);
            Batch.box(WIDTH / 2 - 10, spaceRow + SPACE / 2, WIDTH / 2 + 10, spaceRow + SPACE / 2 + 1, held ? heldText : 0xFF000000 | paintColor);
        }
        Batch.endBoxes();
        boolean batch = (b & 1024) != 0 && Batch.plain(labels[0]) && Batch.plain(labels[1]) && Batch.plain(labels[2]) && Batch.plain(labels[3]);
        if (batch) {
            Batch.beginText(client.mc());
        }
        boolean shadow = (b & 512) != 0;
        label(font, batch, KEY + GAP, 0, KEY, labels[0], labelWidths[0], (b & 1) != 0, shadow);
        label(font, batch, 0, row2, KEY, labels[1], labelWidths[1], (b & 2) != 0, shadow);
        label(font, batch, KEY + GAP, row2, KEY, labels[2], labelWidths[2], (b & 4) != 0, shadow);
        label(font, batch, 2 * (KEY + GAP), row2, KEY, labels[3], labelWidths[3], (b & 8) != 0, shadow);
        int mouseLabelY = showCps ? row3 + 2 : row3;
        if (mouse) {
            labelAt(font, batch, 0, mouseLabelY, half, "LMB", lmbWidth, (b & 16) != 0, shadow);
            labelAt(font, batch, half + GAP, mouseLabelY, WIDTH - half - GAP, "RMB", rmbWidth, (b & 32) != 0, shadow);
        }
        if (batch) {
            Batch.endText();
        }
        if (mouse && showCps) {
            // The CPS under each button, at half size.
            GL11.glPushMatrix();
            GL11.glScalef(0.5f, 0.5f, 1f);
            if (batch) {
                Batch.beginText(client.mc());
            }
            small(font, batch, 0, row3, half, lmbCpsText, (b & 16) != 0);
            small(font, batch, half + GAP, row3, WIDTH - half - GAP, rmbCpsText, (b & 32) != 0);
            if (batch) {
                Batch.endText();
            }
            GL11.glPopMatrix();
        }
    }

    private int fill(int bits, int key) {
        return (bits & key) != 0 ? heldColor : idleColor;
    }

    private void label(FontRenderer font, boolean batch, int x, int y, int w, String label, int labelWidth, boolean held, boolean shadow) {
        labelAt(font, batch, x, y, w, label, labelWidth, held, shadow);
    }

    private void labelAt(FontRenderer font, boolean batch, int x, int y, int w, String label, int labelWidth, boolean held, boolean shadow) {
        int lx = x + (w - labelWidth) / 2;
        int ly = y + (KEY - 8) / 2;
        int color = held ? heldText : paintColor;
        boolean s = shadow && !held;
        if (batch) {
            Batch.text(font, label, lx, ly, color, s);
        } else {
            font.drawString(label, lx, ly, color, s);
        }
    }

    private void small(FontRenderer font, boolean batch, int x, int y, int w, String text, boolean held) {
        int tw = font.getStringWidth(text);
        int lx = 2 * x + (2 * w - tw) / 2;
        int ly = 2 * (y + KEY) - 9;
        int color = held ? heldText : paintColor;
        if (batch) {
            Batch.text(font, text, lx, ly, color, false);
        } else {
            font.drawString(text, lx, ly, color, false);
        }
    }
}
