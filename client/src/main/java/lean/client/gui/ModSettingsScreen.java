package lean.client.gui;

import lean.client.LeanClient;
import lean.client.Profile;
import lean.client.hud.HudElement;
import lean.client.hud.HudRenderer;
import lean.client.hud.HudStyle;
import lean.client.mod.Mod;
import lean.client.mod.Option;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One mod's settings (Lunar style): its own options, then the look every HUD mod shares, with a
 * live preview on top. Every change applies at once and saves when the menu closes.
 */
public final class ModSettingsScreen extends GuiScreen {
    private static final int ROW = 18;
    private static final int PICKER = 64;
    private static final int PREVIEW = 58;
    private static final int TRACK = 80;
    private static final int CHOICE = 92;

    private final LeanClient client;
    private final Mod mod;
    private final GuiScreen parent;
    private final Map<Option, GuiTextField> fields = new HashMap<Option, GuiTextField>();
    private final Map<Option, int[]> fieldAt = new HashMap<Option, int[]>();
    private final List<Row> rows = new ArrayList<Row>();
    private int scroll;
    private int px0;
    private int py0;
    private int px1;
    private int py1;
    private int listTop;
    /** The color being edited, with its hue/saturation/brightness kept so gray keeps its hue. */
    private Option.Color openColor;
    private float hue;
    private float sat;
    private float bri;
    private int alpha;
    private Option.Key listening;
    /** What the mouse is dragging: a slider, or a part of the color picker. */
    private Option.Slider dragSlider;
    private int dragPicker;
    private int sliderX;

    private static final class Row {
        final Option option;
        final String title;
        final int y;
        final int h;

        Row(Option option, String title, int y, int h) {
            this.option = option;
            this.title = title;
            this.y = y;
            this.h = h;
        }
    }

    public ModSettingsScreen(LeanClient client, Mod mod, GuiScreen parent) {
        this.client = client;
        this.mod = mod;
        this.parent = parent;
    }

    private Profile p() {
        return client.profile();
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        for (Option o : mod.options) {
            if (o instanceof Option.Text && !fields.containsKey(o)) {
                Option.Text t = (Option.Text) o;
                GuiTextField f = new GuiTextField(fontRendererObj, 0, 0, CHOICE, 12);
                f.setMaxStringLength(t.maxLength);
                f.setText(t.get(p(), mod.id));
                fields.put(o, f);
            }
        }
    }

    private void layout() {
        int w = Math.min(width - 24, 420);
        int h = Math.min(height - 24, 300);
        px0 = (width - w) / 2;
        py0 = (height - h) / 2;
        px1 = px0 + w;
        py1 = py0 + h;
        listTop = py0 + 26 + (mod.element != null ? PREVIEW + 6 : 0);
        rows.clear();
        int y = 0;
        for (int i = 0; i < mod.options.size(); i++) {
            if (i == 0 && mod.ownCount > 0) {
                rows.add(new Row(null, "SETTINGS", y, 14));
                y += 14;
            }
            if (i == mod.ownCount) {
                rows.add(new Row(null, "LOOK", y, 14));
                y += 14;
            }
            Option o = mod.options.get(i);
            if (!o.shown(p(), mod.id)) {
                continue;
            }
            int rh = ROW + (o == openColor ? PICKER + 4 : 0);
            rows.add(new Row(o, null, y, rh));
            y += rh;
        }
        if (mod.options.isEmpty()) {
            rows.add(new Row(null, "No settings, just on or off.", 0, 14));
            y = 14;
        }
        int view = py1 - 8 - listTop;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, y - view)));
    }

    private int controlRight() {
        return px1 - 14;
    }

    @Override
    public void updateScreen() {
        for (GuiTextField f : fields.values()) {
            f.updateCursorCounter();
        }
        // The preview follows option changes even when the mod is off (ticks skip it then).
        if (mod.element != null && !mod.element.visible()) {
            mod.element.tick();
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        layout();
        Draw.rect(0, 0, width, height, 0x90000000);
        Draw.rect(px0, py0, px1, py1, Draw.PANEL);
        Draw.outline(px0, py0, px1, py1, Draw.LINE);
        boolean hotBack = Draw.inside(mx, my, px0 + 6, py0 + 6, px0 + 44, py0 + 20);
        Draw.text(fontRendererObj, "< Back", px0 + 10, py0 + 10, hotBack ? Draw.TEXT : Draw.TEXT_3);
        Draw.text(fontRendererObj, mod.name, px0 + 56, py0 + 10, Draw.TEXT);
        boolean on = p().enabled(mod.id);
        Draw.right(fontRendererObj, on ? "Enabled" : "Disabled", px1 - 38, py0 + 10, on ? Draw.TEXT_2 : Draw.TEXT_3);
        Draw.toggle(px1 - 32, py0 + 9, on, Draw.inside(mx, my, px1 - 32, py0 + 9, px1 - 12, py0 + 19));
        Draw.rect(px0 + 8, py0 + 24, px1 - 8, py0 + 25, Draw.LINE);

        if (mod.element != null) {
            preview(mod.element, px0 + 8, py0 + 30, px1 - 8, py0 + 30 + PREVIEW);
        }

        int bottom = py1 - 8;
        Draw.clip(mc, px0, listTop, px1, bottom);
        boolean inList = Draw.inside(mx, my, px0, listTop, px1, bottom);
        for (Row r : rows) {
            int y = listTop + r.y - scroll;
            if (y + r.h < listTop || y > bottom) {
                continue;
            }
            if (r.option == null) {
                Draw.text(fontRendererObj, r.title, px0 + 12, y + 4, r.title.equals(r.title.toUpperCase()) ? Draw.ACCENT : Draw.TEXT_3);
                continue;
            }
            row(r, y, inList ? mx : -1, inList ? my : -1);
        }
        Draw.unclip();
        super.drawScreen(mx, my, partialTicks);
    }

    /**
     * The text field of a Text option at (x, y). 1.7.10's text fields cannot move, so one is made
     * again (keeping its text and focus) when its row moved, e.g. after scrolling.
     */
    private GuiTextField field(Option o, int x, int y) {
        GuiTextField f = fields.get(o);
        int[] at = fieldAt.get(o);
        if (at == null || at[0] != x || at[1] != y) {
            GuiTextField moved = new GuiTextField(fontRendererObj, x, y, CHOICE, 12);
            moved.setMaxStringLength(((Option.Text) o).maxLength);
            moved.setText(f.getText());
            moved.setFocused(f.isFocused());
            fields.put(o, moved);
            fieldAt.put(o, new int[] {x, y});
            f = moved;
        }
        return f;
    }

    private void preview(HudElement e, int x0, int y0, int x1, int y1) {
        Draw.rect(x0, y0, x1, y1, 0x50000000);
        Draw.outline(x0, y0, x1, y1, Draw.LINE);
        HudStyle s = e.style();
        s.refresh(p());
        int w = e.width(fontRendererObj, true);
        if (w <= 0) {
            Draw.centered(fontRendererObj, "Nothing to show yet", (x0 + x1) / 2, (y0 + y1) / 2 - 4, Draw.TEXT_3);
            return;
        }
        int inset = 2 * s.inset();
        float bw = (w + inset) * s.scale;
        float bh = (e.height(fontRendererObj, true) + inset) * s.scale;
        float fit = Math.min(1f, Math.min((x1 - x0 - 10) / bw, (y1 - y0 - 10) / bh));
        GL11.glPushMatrix();
        GL11.glTranslatef((x0 + x1) / 2f - bw * fit / 2f, (y0 + y1) / 2f - bh * fit / 2f, 0f);
        GL11.glScalef(fit, fit, 1f);
        HudRenderer.drawAt(fontRendererObj, e, 0, 0, true, client.ticks);
        GL11.glPopMatrix();
        GL11.glColor4f(1f, 1f, 1f, 1f);
    }

    private void row(Row r, int y, int mx, int my) {
        Option o = r.option;
        boolean hot = Draw.inside(mx, my, px0 + 8, y, px1 - 8, y + ROW);
        if (hot) {
            Draw.rect(px0 + 8, y, px1 - 8, y + ROW, 0x0CFFFFFF);
        }
        Draw.text(fontRendererObj, o.label, px0 + 14, y + 5, Draw.TEXT);
        int right = controlRight();
        int left = control(o, right, y, mx, my);
        if (o.changed(p(), mod.id)) {
            boolean hotReset = Draw.inside(mx, my, left - 34, y + 3, left - 6, y + 15);
            Draw.right(fontRendererObj, "reset", left - 8, y + 5, hotReset ? Draw.TEXT : Draw.TEXT_3);
        }
        if (o == openColor) {
            picker((Option.Color) o, y + ROW + 2, mx, my);
        }
    }

    /** Draws the control at the right of the row; returns its left edge. */
    private int control(Option o, int right, int y, int mx, int my) {
        String id = mod.id;
        if (o instanceof Option.Toggle) {
            boolean v = ((Option.Toggle) o).get(p(), id);
            Draw.toggle(right - 20, y + 4, v, Draw.inside(mx, my, right - 20, y + 4, right, y + 14));
            return right - 20;
        }
        if (o instanceof Option.Slider) {
            Option.Slider s = (Option.Slider) o;
            float v = s.get(p(), id);
            int x0 = right - TRACK;
            float t = (v - s.min) / (s.max - s.min);
            Draw.rect(x0, y + 8, right, y + 10, 0xFF3A3A42);
            Draw.rect(x0, y + 8, x0 + Math.round(TRACK * t), y + 10, Draw.ACCENT);
            int k = x0 + Math.round(TRACK * t);
            Draw.rect(k - 2, y + 4, k + 3, y + 14, 0xFFFFFFFF);
            String text = s.format(v);
            Draw.right(fontRendererObj, text, x0 - 6, y + 5, Draw.TEXT_2);
            return x0 - 6 - fontRendererObj.getStringWidth(text);
        }
        if (o instanceof Option.Choice) {
            Option.Choice c = (Option.Choice) o;
            int x0 = right - CHOICE;
            boolean hot = Draw.inside(mx, my, x0, y + 2, right, y + 16);
            Draw.rect(x0, y + 2, right, y + 16, hot ? 0x30FFFFFF : 0x1AFFFFFF);
            Draw.text(fontRendererObj, "<", x0 + 4, y + 5, Draw.TEXT_3);
            Draw.right(fontRendererObj, ">", right - 4, y + 5, Draw.TEXT_3);
            Draw.centered(fontRendererObj, Draw.fit(fontRendererObj, c.labels[c.index(p(), id)], CHOICE - 22), x0 + CHOICE / 2, y + 5, Draw.TEXT);
            return x0;
        }
        if (o instanceof Option.Text) {
            field(o, right - CHOICE, y + 3).drawTextBox();
            return right - CHOICE;
        }
        if (o instanceof Option.Key) {
            Option.Key k = (Option.Key) o;
            int x0 = right - 60;
            boolean hot = Draw.inside(mx, my, x0, y + 2, right, y + 16);
            Draw.rect(x0, y + 2, right, y + 16, listening == o ? Draw.ACCENT_DIM : hot ? 0x30FFFFFF : 0x1AFFFFFF);
            String name = listening == o ? "> press <" : k.get(p());
            Draw.centered(fontRendererObj, name, x0 + 30, y + 5, Draw.TEXT);
            return x0;
        }
        if (o instanceof Option.Color) {
            Option.Color c = (Option.Color) o;
            int argb = c.get(p(), id);
            boolean rainbow = c.rainbow(p(), id);
            int x0 = right - 24;
            Draw.checker(x0, y + 4, right, y + 14);
            if (rainbow) {
                Draw.gradient(x0, y + 4, right, y + 14, 0xFFFF5555, 0xFF5555FF, 0xFF55FF55, 0xFFFFFF55);
            } else {
                Draw.rect(x0, y + 4, right, y + 14, argb);
            }
            Draw.outline(x0 - 1, y + 3, right + 1, y + 15, o == openColor ? Draw.ACCENT : Draw.LINE);
            String hex = rainbow ? "Rainbow" : c.alpha ? String.format("%08X", argb) : String.format("%06X", argb & 0xFFFFFF);
            Draw.right(fontRendererObj, hex, x0 - 6, y + 5, Draw.TEXT_2);
            return x0 - 6 - fontRendererObj.getStringWidth(hex);
        }
        return right;
    }

    // ------------------------------------------------------------ color picker

    private int pickerX() {
        return controlRight() - PICKER - 14 - 14 - 70;
    }

    private void picker(Option.Color c, int y, int mx, int my) {
        int x = pickerX();
        int hueRgb = 0xFF000000 | java.awt.Color.HSBtoRGB(hue, 1f, 1f);
        Draw.gradient(x, y, x + PICKER, y + PICKER, 0xFFFFFFFF, hueRgb, 0xFF000000, 0xFF000000);
        int sx = x + Math.round(sat * PICKER);
        int sy = y + Math.round((1 - bri) * PICKER);
        Draw.outline(sx - 2, sy - 2, sx + 3, sy + 3, 0xFFFFFFFF);
        int hx = x + PICKER + 6;
        int[] stops = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};
        for (int i = 0; i < 6; i++) {
            int y0 = y + i * PICKER / 6;
            int y1 = y + (i + 1) * PICKER / 6;
            Draw.gradient(hx, y0, hx + 8, y1, stops[i], stops[i], stops[i + 1], stops[i + 1]);
        }
        int hy = y + Math.round(hue * PICKER);
        Draw.rect(hx - 1, hy - 1, hx + 9, hy + 1, 0xFFFFFFFF);
        int ax = hx + 14;
        if (c.alpha) {
            int rgb = java.awt.Color.HSBtoRGB(hue, sat, bri) & 0xFFFFFF;
            Draw.checker(ax, y, ax + 8, y + PICKER);
            Draw.gradient(ax, y, ax + 8, y + PICKER, 0xFF000000 | rgb, 0xFF000000 | rgb, rgb, rgb);
            int ay = y + Math.round((1 - alpha / 255f) * PICKER);
            Draw.rect(ax - 1, ay - 1, ax + 9, ay + 1, 0xFFFFFFFF);
        }
        if (c.chroma) {
            int tx = ax + 22;
            boolean rb = c.rainbow(p(), mod.id);
            Draw.text(fontRendererObj, "Rainbow", tx, y + 2, Draw.TEXT_2);
            Draw.toggle(tx, y + 14, rb, Draw.inside(mx, my, tx, y + 14, tx + 20, y + 24));
        }
    }

    private void openPicker(Option.Color c) {
        if (openColor == c) {
            openColor = null;
            return;
        }
        openColor = c;
        int argb = c.get(p(), mod.id);
        float[] hsb = java.awt.Color.RGBtoHSB(argb >> 16 & 255, argb >> 8 & 255, argb & 255, null);
        hue = hsb[0];
        sat = hsb[1];
        bri = hsb[2];
        alpha = argb >>> 24;
    }

    private void applyPicker() {
        int rgb = java.awt.Color.HSBtoRGB(hue, sat, bri) & 0xFFFFFF;
        openColor.set(p(), mod.id, (openColor.alpha ? alpha : 255) << 24 | rgb);
    }

    /** Moves the part of the picker being dragged (1 square, 2 hue, 3 alpha) to the mouse. */
    private void dragPicker(int mx, int my) {
        Row r = rowOf(openColor);
        if (r == null) {
            return;
        }
        int y = listTop + r.y - scroll + ROW + 2;
        int x = pickerX();
        float fx = Math.max(0f, Math.min(1f, (mx - x) / (float) PICKER));
        float fy = Math.max(0f, Math.min(1f, (my - y) / (float) PICKER));
        if (dragPicker == 1) {
            sat = fx;
            bri = 1 - fy;
        } else if (dragPicker == 2) {
            hue = Math.min(fy, 0.999f);
        } else if (dragPicker == 3) {
            alpha = Math.round((1 - fy) * 255);
        }
        applyPicker();
    }

    private Row rowOf(Option o) {
        for (Row r : rows) {
            if (r.option == o) {
                return r;
            }
        }
        return null;
    }

    // ------------------------------------------------------------ input

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        layout();
        for (GuiTextField f : fields.values()) {
            f.mouseClicked(mx, my, button);
        }
        if (button != 0) {
            return;
        }
        listening = null;
        if (Draw.inside(mx, my, px0 + 6, py0 + 6, px0 + 44, py0 + 20)) {
            Sounds.click(mc);
            mc.displayGuiScreen(parent);
            return;
        }
        if (Draw.inside(mx, my, px1 - 32, py0 + 7, px1 - 10, py0 + 21)) {
            p().setFlag(mod.id, "enabled", !p().enabled(mod.id));
            Sounds.click(mc);
            return;
        }
        if (!Draw.inside(mx, my, px0, listTop, px1, py1 - 8)) {
            return;
        }
        for (Row r : rows) {
            if (r.option == null) {
                continue;
            }
            int y = listTop + r.y - scroll;
            if (my < y || my >= y + r.h) {
                continue;
            }
            click(r.option, y, mx, my);
            return;
        }
    }

    private void click(Option o, int y, int mx, int my) {
        String id = mod.id;
        int right = controlRight();
        if (o == openColor && my >= y + ROW) {
            Option.Color c = (Option.Color) o;
            int py = y + ROW + 2;
            int x = pickerX();
            int hx = x + PICKER + 6;
            int ax = hx + 14;
            if (Draw.inside(mx, my, x, py, x + PICKER, py + PICKER)) {
                dragPicker = 1;
            } else if (Draw.inside(mx, my, hx - 2, py, hx + 10, py + PICKER)) {
                dragPicker = 2;
            } else if (c.alpha && Draw.inside(mx, my, ax - 2, py, ax + 10, py + PICKER)) {
                dragPicker = 3;
            } else if (c.chroma && Draw.inside(mx, my, ax + 22, py + 14, ax + 42, py + 24)) {
                c.setRainbow(p(), id, !c.rainbow(p(), id));
                Sounds.click(mc);
            }
            if (dragPicker != 0) {
                dragPicker(mx, my);
            }
            return;
        }
        // "reset" left of the control
        int left = controlLeft(o, right);
        if (o.changed(p(), id) && Draw.inside(mx, my, left - 34, y + 3, left - 6, y + 15)) {
            o.reset(p(), id);
            if (o instanceof Option.Text) {
                fields.get(o).setText(((Option.Text) o).get(p(), id));
            }
            if (o == openColor) {
                openColor = null;
                openPicker((Option.Color) o);
            }
            Sounds.click(mc);
            return;
        }
        if (o instanceof Option.Toggle) {
            Option.Toggle t = (Option.Toggle) o;
            t.set(p(), id, !t.get(p(), id));
            Sounds.click(mc);
        } else if (o instanceof Option.Slider && mx >= right - TRACK - 3) {
            dragSlider = (Option.Slider) o;
            sliderX = right - TRACK;
            dragSlider(mx);
        } else if (o instanceof Option.Choice && mx >= right - CHOICE) {
            Option.Choice c = (Option.Choice) o;
            int step = mx < right - CHOICE + 14 ? -1 : 1;
            c.set(p(), id, c.index(p(), id) + step);
            Sounds.click(mc);
        } else if (o instanceof Option.Key && mx >= right - 60) {
            listening = (Option.Key) o;
            Sounds.click(mc);
        } else if (o instanceof Option.Color && mx >= left - 4) {
            openPicker((Option.Color) o);
            Sounds.click(mc);
        }
    }

    private int controlLeft(Option o, int right) {
        String id = mod.id;
        if (o instanceof Option.Toggle) {
            return right - 20;
        }
        if (o instanceof Option.Slider) {
            Option.Slider s = (Option.Slider) o;
            return right - TRACK - 6 - fontRendererObj.getStringWidth(s.format(s.get(p(), id)));
        }
        if (o instanceof Option.Choice || o instanceof Option.Text) {
            return right - CHOICE;
        }
        if (o instanceof Option.Key) {
            return right - 60;
        }
        if (o instanceof Option.Color) {
            Option.Color c = (Option.Color) o;
            int argb = c.get(p(), id);
            String hex = c.rainbow(p(), id) ? "Rainbow" : c.alpha ? String.format("%08X", argb) : String.format("%06X", argb & 0xFFFFFF);
            return right - 30 - fontRendererObj.getStringWidth(hex);
        }
        return right;
    }

    private void dragSlider(int mx) {
        float t = Math.max(0f, Math.min(1f, (mx - sliderX) / (float) TRACK));
        dragSlider.set(p(), mod.id, dragSlider.min + t * (dragSlider.max - dragSlider.min));
    }

    @Override
    protected void mouseClickMove(int mx, int my, int button, long time) {
        if (dragSlider != null) {
            dragSlider(mx);
        } else if (dragPicker != 0 && openColor != null) {
            dragPicker(mx, my);
        }
    }

    @Override
    protected void mouseReleased(int mx, int my, int button) {
        dragSlider = null;
        dragPicker = 0;
        super.mouseReleased(mx, my, button);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (listening != null) {
            if (key != Keyboard.KEY_ESCAPE) {
                listening.set(p(), key == Keyboard.KEY_BACK || key == Keyboard.KEY_DELETE ? "NONE" : Keyboard.getKeyName(key));
            }
            listening = null;
            return;
        }
        for (Map.Entry<Option, GuiTextField> e : fields.entrySet()) {
            GuiTextField f = e.getValue();
            if (f.isFocused() && f.textboxKeyTyped(c, key)) {
                ((Option.Text) e.getKey()).set(p(), mod.id, f.getText());
                return;
            }
        }
        if (key == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(parent);
            return;
        }
        super.keyTyped(c, key);
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            scroll += wheel > 0 ? -18 : 18;
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        p().save();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
