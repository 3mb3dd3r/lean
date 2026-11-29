package lean.client.gui;

import lean.client.LeanClient;
import lean.client.hud.HudEditorScreen;
import lean.client.mod.Mod;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.List;

/**
 * The mod grid (Lunar style): a card per mod with its on/off switch; a card with options opens
 * its settings page. Tabs pick a category ("All" leaves out Sketchy mods, which are only listed
 * under their own tab, with a warning). Search looks through every mod. Changes save when the
 * menu closes.
 */
public final class ModMenuScreen extends GuiScreen {
    private static final int CARD_H = 46;
    private static final int GAP = 6;
    private static final String ALL = "All";
    private static final int SKETCHY_COLOR = 0xFFFFA030;
    /** The open tab, kept while the game runs. */
    private static String tab = ALL;

    private final LeanClient client;
    private GuiTextField search;
    private final List<Mod> shown = new ArrayList<Mod>();
    private int scroll;
    private int contentH;
    // Layout, worked out each frame.
    private int px0;
    private int py0;
    private int px1;
    private int py1;
    private int cols;
    private int cardW;

    public ModMenuScreen(LeanClient client) {
        this.client = client;
    }

    /** Opens on this tab ("All" or a category). */
    public static void setTab(String name) {
        tab = name;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        layout();
        String before = search != null ? search.getText() : "";
        search = new GuiTextField(fontRendererObj, px1 - 110, py0 + 8, 100, 12);
        search.setMaxStringLength(24);
        search.setText(before);
        filter();
    }

    private void layout() {
        int w = Math.min(width - 24, 420);
        int h = Math.min(height - 24, 300);
        px0 = (width - w) / 2;
        py0 = (height - h) / 2;
        px1 = px0 + w;
        py1 = py0 + h;
        cols = Math.max(2, (w - 16 + GAP) / (96 + GAP));
        cardW = (w - 16 - (cols - 1) * GAP) / cols;
    }

    private void filter() {
        shown.clear();
        String q = search.getText().trim().toLowerCase();
        for (Mod m : client.mods()) {
            boolean inTab = tab.equals(ALL) ? !Mod.SKETCHY.equals(m.category) : tab.equals(m.category);
            if (q.isEmpty() ? inTab : m.name.toLowerCase().contains(q)) {
                shown.add(m);
            }
        }
        scroll = 0;
    }

    private int gridTop() {
        return py0 + 42 + (sketchyTab() ? 12 : 0);
    }

    private boolean sketchyTab() {
        return Mod.SKETCHY.equals(tab) && search.getText().trim().isEmpty();
    }

    private String[] tabs() {
        String[] t = new String[Mod.CATEGORIES.length + 1];
        t[0] = ALL;
        System.arraycopy(Mod.CATEGORIES, 0, t, 1, Mod.CATEGORIES.length);
        return t;
    }

    /** Left edge of each tab label, then the end of the last one. */
    private int[] tabX() {
        String[] t = tabs();
        int[] x = new int[t.length + 1];
        x[0] = px0 + 10;
        for (int i = 0; i < t.length; i++) {
            x[i + 1] = x[i] + fontRendererObj.getStringWidth(t[i]) + 12;
        }
        return x;
    }

    private int gridBottom() {
        return py1 - 30;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        layout();
        Draw.rect(0, 0, width, height, 0x90000000);
        Draw.rect(px0, py0, px1, py1, Draw.PANEL);
        Draw.outline(px0, py0, px1, py1, Draw.LINE);
        Draw.text(fontRendererObj, "LEAN", px0 + 10, py0 + 10, Draw.ACCENT);
        Draw.text(fontRendererObj, "Mods", px0 + 10 + fontRendererObj.getStringWidth("LEAN "), py0 + 10, Draw.TEXT);
        search.drawTextBox();
        if (search.getText().isEmpty() && !search.isFocused()) {
            Draw.text(fontRendererObj, "Search...", px1 - 106, py0 + 10, Draw.TEXT_3);
        }

        String[] names = tabs();
        int[] tx = tabX();
        int ty = py0 + 26;
        for (int i = 0; i < names.length; i++) {
            boolean active = names[i].equals(tab);
            boolean hot = Draw.inside(mouseX, mouseY, tx[i] - 4, ty - 3, tx[i + 1] - 8, ty + 11);
            boolean sketchy = Mod.SKETCHY.equals(names[i]);
            int c = active ? (sketchy ? SKETCHY_COLOR : Draw.ACCENT) : hot ? Draw.TEXT : (sketchy ? 0xFFB07A3A : Draw.TEXT_3);
            Draw.text(fontRendererObj, names[i], tx[i], ty, c);
            if (active) {
                Draw.rect(tx[i], ty + 10, tx[i + 1] - 12, ty + 11, c);
            }
        }
        if (sketchyTab()) {
            Draw.text(fontRendererObj, "Some servers ban these. Use at your own risk.",
                px0 + 10, py0 + 41, SKETCHY_COLOR);
        }

        int top = gridTop();
        int bottom = gridBottom();
        int rows = (shown.size() + cols - 1) / cols;
        contentH = rows * (CARD_H + GAP) - GAP;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - (bottom - top))));
        Draw.clip(mc, px0, top, px1, bottom);
        for (int i = 0; i < shown.size(); i++) {
            int x = px0 + 8 + (i % cols) * (cardW + GAP);
            int y = top + (i / cols) * (CARD_H + GAP) - scroll;
            if (y + CARD_H < top || y > bottom) {
                continue;
            }
            card(shown.get(i), x, y, mouseX, mouseY, Draw.inside(mouseX, mouseY, px0, top, px1, bottom));
        }
        Draw.unclip();
        if (shown.isEmpty()) {
            Draw.centered(fontRendererObj, "No mod matches.", (px0 + px1) / 2, top + 20, Draw.TEXT_3);
        }
        if (contentH > bottom - top) {
            int track = bottom - top;
            int bar = Math.max(16, track * track / contentH);
            int by = top + (track - bar) * scroll / Math.max(1, contentH - track);
            Draw.rect(px1 - 4, by, px1 - 2, by + bar, 0x50FFFFFF);
        }

        button(px0 + 8, py1 - 24, "Edit HUD Layout", mouseX, mouseY);
        button(px1 - 8 - 60, py1 - 24, "Done", mouseX, mouseY);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void card(Mod m, int x, int y, int mx, int my, boolean inGrid) {
        boolean on = client.profile().enabled(m.id);
        boolean hot = inGrid && Draw.inside(mx, my, x, y, x + cardW, y + CARD_H);
        Draw.rect(x, y, x + cardW, y + CARD_H, hot ? Draw.CARD_HOT : Draw.CARD);
        boolean sketchy = Mod.SKETCHY.equals(m.category);
        Draw.outline(x, y, x + cardW, y + CARD_H, sketchy ? 0x80FFA030 : on ? Draw.ACCENT_DIM : Draw.LINE);
        Draw.centered(fontRendererObj, Draw.fit(fontRendererObj, m.name, cardW - 8), x + cardW / 2, y + 7, Draw.TEXT);
        if (!m.options.isEmpty()) {
            boolean hotOpts = hot && my < y + CARD_H - 14;
            Draw.centered(fontRendererObj, "Options", x + cardW / 2, y + 19, hotOpts ? Draw.TEXT : Draw.TEXT_3);
        }
        boolean hotBar = hot && my >= y + CARD_H - 14;
        int bar = on ? (hotBar ? 0xFF2FB874 : 0xC03DD68C) : (hotBar ? 0xFF6A6A74 : 0x80505058);
        Draw.rect(x + 1, y + CARD_H - 13, x + cardW - 1, y + CARD_H - 1, bar);
        Draw.centered(fontRendererObj, on ? "ENABLED" : "DISABLED", x + cardW / 2, y + CARD_H - 11, 0xFFFFFFFF);
    }

    private boolean button(int x, int y, String label, int mx, int my) {
        int w = fontRendererObj.getStringWidth(label) + 16;
        boolean hot = Draw.inside(mx, my, x, y, x + w, y + 16);
        Draw.rect(x, y, x + w, y + 16, hot ? 0x40FFFFFF : 0x20FFFFFF);
        Draw.outline(x, y, x + w, y + 16, Draw.LINE);
        Draw.centered(fontRendererObj, label, x + w / 2, y + 4, Draw.TEXT);
        return hot;
    }

    private boolean buttonHit(int x, int y, String label, int mx, int my) {
        int w = fontRendererObj.getStringWidth(label) + 16;
        return Draw.inside(mx, my, x, y, x + w, y + 16);
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        search.mouseClicked(mx, my, button);
        if (button != 0) {
            return;
        }
        if (buttonHit(px0 + 8, py1 - 24, "Edit HUD Layout", mx, my)) {
            mc.displayGuiScreen(new HudEditorScreen(client));
            return;
        }
        if (buttonHit(px1 - 8 - 60, py1 - 24, "Done", mx, my)) {
            mc.displayGuiScreen(null);
            return;
        }
        String[] names = tabs();
        int[] tx = tabX();
        int ty = py0 + 26;
        for (int i = 0; i < names.length; i++) {
            if (Draw.inside(mx, my, tx[i] - 4, ty - 3, tx[i + 1] - 8, ty + 11)) {
                tab = names[i];
                Sounds.click(mc);
                filter();
                return;
            }
        }
        int top = gridTop();
        int bottom = gridBottom();
        if (!Draw.inside(mx, my, px0, top, px1, bottom)) {
            return;
        }
        for (int i = 0; i < shown.size(); i++) {
            int x = px0 + 8 + (i % cols) * (cardW + GAP);
            int y = top + (i / cols) * (CARD_H + GAP) - scroll;
            if (!Draw.inside(mx, my, x, y, x + cardW, y + CARD_H)) {
                continue;
            }
            Mod m = shown.get(i);
            if (my >= y + CARD_H - 14 || m.options.isEmpty()) {
                client.profile().setFlag(m.id, "enabled", !client.profile().enabled(m.id));
                Sounds.click(mc);
            } else {
                Sounds.click(mc);
                mc.displayGuiScreen(new ModSettingsScreen(client, m, this));
            }
            return;
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (search.textboxKeyTyped(c, key)) {
            filter();
            return;
        }
        if (key == client.profile().key("hudEditor")) {
            mc.displayGuiScreen(null);
            return;
        }
        super.keyTyped(c, key);
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            scroll += wheel > 0 ? -20 : 20;
        }
    }

    @Override
    public void updateScreen() {
        search.updateCursorCounter();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        client.profile().save();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
