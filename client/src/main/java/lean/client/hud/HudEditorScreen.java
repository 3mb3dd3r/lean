package lean.client.hud;

import lean.client.LeanClient;
import lean.client.Profile;
import lean.client.gui.Draw;
import lean.client.gui.ModMenuScreen;
import lean.client.gui.ModSettingsScreen;
import lean.client.mod.Mod;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.opengl.GL11;

import java.util.List;

/**
 * The HUD layout editor (Lunar style): drag elements to move them, with snapping to the screen's
 * edges and center and to other elements (hold Shift to place freely); drag an element's corner
 * to resize it; right-click one for its settings. Closing saves into the profile file.
 */
public final class HudEditorScreen extends GuiScreen {
    private static final int SNAP = 4;
    private static final int HANDLE = 4;

    private final LeanClient client;
    private HudElement dragging;
    private HudElement resizing;
    private int grabX;
    private int grabY;
    private final int[] box = new int[4];
    private final int[] other = new int[4];
    /** Guide lines to draw this frame (-1: none). */
    private int guideX = -1;
    private int guideY = -1;

    public HudEditorScreen(LeanClient client) {
        this.client = client;
    }

    private ScaledResolution res() {
        return new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
    }

    private int modsX() {
        return width / 2 - 40;
    }

    private int modsY() {
        return height / 2 - 12;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        Draw.rect(0, 0, width, height, 0x55000000);
        if (dragging != null && guideX >= 0) {
            Draw.rect(guideX, 0, guideX + 1, height, 0xA0F0384F);
        }
        if (dragging != null && guideY >= 0) {
            Draw.rect(0, guideY, width, guideY + 1, 0xA0F0384F);
        }
        ScaledResolution res = res();
        Profile profile = client.profile();
        HudElement hover = hovered(mouseX, mouseY);
        for (HudElement element : client.hud()) {
            if (!element.visible()) {
                continue;
            }
            element.style().refresh(profile);
            if (HudRenderer.bounds(res, fontRendererObj, profile, element, true, box) == null) {
                continue;
            }
            boolean hot = element == dragging || element == resizing || element == hover;
            Draw.rect(box[0] - 1, box[1] - 1, box[0] + box[2] + 1, box[1] + box[3] + 1, hot ? 0x30FFFFFF : 0x18FFFFFF);
            Draw.outline(box[0] - 2, box[1] - 2, box[0] + box[2] + 2, box[1] + box[3] + 2, hot ? 0xC0FFFFFF : 0x50FFFFFF);
            HudRenderer.drawAt(fontRendererObj, element, box[0], box[1], true, client.ticks);
            GL11.glColor4f(1f, 1f, 1f, 1f);
            if (hot) {
                int cx = box[0] + box[2] + 2;
                int cy = box[1] + box[3] + 2;
                Draw.rect(cx - HANDLE, cy - HANDLE, cx + 1, cy + 1, Draw.ACCENT);
            }
        }
        boolean hotMods = Draw.inside(mouseX, mouseY, modsX(), modsY(), modsX() + 80, modsY() + 24);
        Draw.rect(modsX(), modsY(), modsX() + 80, modsY() + 24, hotMods ? 0xF0F0384F : 0xD0D02A40);
        Draw.centered(fontRendererObj, "MODS", width / 2, modsY() + 8, 0xFFFFFFFF);
        Draw.centered(fontRendererObj, "Drag to move. Corner: resize. Right-click: settings.", width / 2, modsY() + 30, Draw.TEXT_2);
        Draw.centered(fontRendererObj, "Shift: no snapping. Esc: save and close.", width / 2, modsY() + 41, Draw.TEXT_3);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private HudElement hovered(int mx, int my) {
        ScaledResolution res = res();
        List<HudElement> hud = client.hud();
        for (int i = hud.size() - 1; i >= 0; i--) {
            HudElement e = hud.get(i);
            if (!e.visible()) {
                continue;
            }
            e.style().refresh(client.profile());
            if (HudRenderer.bounds(res, fontRendererObj, client.profile(), e, true, box) != null && inside(box, mx, my)) {
                return e;
            }
        }
        return null;
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (button == 0 && Draw.inside(mouseX, mouseY, modsX(), modsY(), modsX() + 80, modsY() + 24)) {
            mc.displayGuiScreen(new ModMenuScreen(client));
            return;
        }
        HudElement e = hovered(mouseX, mouseY);
        if (e == null) {
            super.mouseClicked(mouseX, mouseY, button);
            return;
        }
        if (button == 1) {
            for (Mod m : client.mods()) {
                if (m.element == e) {
                    mc.displayGuiScreen(new ModSettingsScreen(client, m, this));
                    return;
                }
            }
        }
        if (button != 0) {
            return;
        }
        HudRenderer.bounds(res(), fontRendererObj, client.profile(), e, true, box);
        int cx = box[0] + box[2] + 2;
        int cy = box[1] + box[3] + 2;
        if (mouseX >= cx - HANDLE - 2 && mouseY >= cy - HANDLE - 2) {
            resizing = e;
        } else {
            dragging = e;
            grabX = mouseX - box[0];
            grabY = mouseY - box[1];
        }
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long timeSinceClick) {
        ScaledResolution res = res();
        Profile profile = client.profile();
        if (resizing != null) {
            HudStyle s = resizing.style();
            int content = resizing.width(fontRendererObj, true) + 2 * s.inset();
            HudRenderer.bounds(res, fontRendererObj, profile, resizing, true, box);
            float scale = Math.max(0.5f, Math.min(2.5f, (mouseX - box[0]) / (float) Math.max(1, content)));
            scale = Math.round(scale * 20f) / 20f;
            if (Math.abs(scale - 1f) < 0.01f) {
                profile.remove(resizing.id(), "scale");
            } else {
                profile.setNumber(resizing.id(), "scale", scale);
            }
            return;
        }
        if (dragging == null) {
            return;
        }
        HudRenderer.bounds(res, fontRendererObj, profile, dragging, true, box);
        int w = box[2];
        int h = box[3];
        int x = mouseX - grabX;
        int y = mouseY - grabY;
        guideX = -1;
        guideY = -1;
        if (!isShiftKeyDown()) {
            int[] sx = snap(x, w, width, true);
            x = sx[0];
            guideX = sx[1];
            int[] sy = snap(y, h, height, false);
            y = sy[0];
            guideY = sy[1];
        }
        profile.setPosition(dragging.id(), x * 100f / width, y * 100f / height);
    }

    /** Snaps an edge or center of [pos, pos+size) to the screen or another element; {pos, guide line or -1}. */
    private int[] snap(int pos, int size, int screen, boolean horizontal) {
        int best = SNAP + 1;
        int snapped = pos;
        int guide = -1;
        int[] targets = {0, screen / 2, screen};
        for (int t : targets) {
            int[] c = candidates(pos, size, t);
            for (int k = 0; k < 3; k++) {
                if (Math.abs(c[k] - pos) < best) {
                    best = Math.abs(c[k] - pos);
                    snapped = c[k];
                    guide = t;
                }
            }
        }
        ScaledResolution res = res();
        for (HudElement e : client.hud()) {
            if (e == dragging || !e.visible() || HudRenderer.bounds(res, fontRendererObj, client.profile(), e, true, other) == null) {
                continue;
            }
            int a = horizontal ? other[0] : other[1];
            int b = a + (horizontal ? other[2] : other[3]);
            for (int t : new int[] {a, b}) {
                int[] c = candidates(pos, size, t);
                for (int k = 0; k < 3; k++) {
                    if (Math.abs(c[k] - pos) < best) {
                        best = Math.abs(c[k] - pos);
                        snapped = c[k];
                        guide = t;
                    }
                }
            }
        }
        return new int[] {snapped, guide};
    }

    /** Positions that put the start, the center or the end of the element on line t. */
    private static int[] candidates(int pos, int size, int t) {
        return new int[] {t, t - size / 2, t - size};
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int button) {
        dragging = null;
        resizing = null;
        guideX = -1;
        guideY = -1;
        super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == client.profile().key("hudEditor")) {
            mc.displayGuiScreen(null);
            return;
        }
        super.keyTyped(c, key);
    }

    @Override
    public void onGuiClosed() {
        client.profile().save();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private static boolean inside(int[] box, int x, int y) {
        return x >= box[0] - 2 && x <= box[0] + box[2] + 2 && y >= box[1] - 2 && y <= box[1] + box[3] + 2;
    }
}
