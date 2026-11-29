package lean.client.feature;

import lean.client.LeanClient;
import lean.client.hud.HudElement;
import lean.client.hud.HudStyle;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;

/**
 * Direction HUD: a compass strip that follows where you look. It turns every frame with your
 * mouse, so it is drawn live: a handful of letters and tick marks.
 */
public final class Compass implements HudElement {
    private static final String ID = "compass";
    private static final String[] LABELS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private final LeanClient client;
    private final HudStyle style = new HudStyle(ID, false, "none", "left");

    public Compass(LeanClient client) {
        this.client = client;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean visible() {
        return client.profile().enabled(ID);
    }

    @Override
    public void tick() {
        style.refresh(client.profile());
    }

    @Override
    public HudStyle style() {
        return style;
    }

    private int stripWidth() {
        return Math.round(client.profile().number(ID, "width", 140f));
    }

    private boolean degrees() {
        return client.profile().flag(ID, "showDegrees", true);
    }

    @Override
    public int width(FontRenderer font, boolean preview) {
        return stripWidth();
    }

    @Override
    public int height(FontRenderer font, boolean preview) {
        return font.FONT_HEIGHT + 4 + (degrees() ? font.FONT_HEIGHT + 1 : 0);
    }

    @Override
    public void draw(FontRenderer font, int x, int y, int color, boolean preview) {
        float yaw = client.mc().thePlayer != null && !preview ? client.mc().thePlayer.rotationYaw : 200f;
        float heading = ((yaw + 180f) % 360f + 360f) % 360f;
        int w = stripWidth();
        float span = 180f;
        float perDegree = w / span;
        int dim = color & 0xFFFFFF | 0x99000000;
        boolean shadow = style.shadow;
        int first = (int) Math.ceil((heading - span / 2f) / 15f) * 15;
        for (int d = first; d <= heading + span / 2f; d += 15) {
            int px = Math.round(x + w / 2f + (d - heading) * perDegree);
            if (px < x || px >= x + w) {
                continue;
            }
            int a = (d % 360 + 360) % 360;
            if (a % 45 == 0) {
                String s = LABELS[a / 45];
                font.drawString(s, px - font.getStringWidth(s) / 2, y + 3, a % 90 == 0 ? color : dim, shadow);
            } else {
                Gui.drawRect(px, y + 5, px + 1, y + 8, dim);
            }
        }
        int mid = x + w / 2;
        Gui.drawRect(mid, y, mid + 1, y + 2, 0xFFF0384F);
        if (degrees()) {
            String s = Math.round(heading) % 360 + "°";
            font.drawString(s, mid - font.getStringWidth(s) / 2, y + font.FONT_HEIGHT + 5, color, shadow);
        }
    }
}
