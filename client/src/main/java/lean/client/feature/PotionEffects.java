package lean.client.feature;

import lean.client.LeanClient;
import lean.client.hud.HudStyle;
import lean.client.hud.TextElement;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.resources.I18n;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** Your active potion effects with level and time left, e.g. "Speed II 1:23", optionally with icons. */
public final class PotionEffects extends TextElement {
    private static final String ID = "potionEffects";
    private static final String[] LEVELS = {"", " II", " III", " IV", " V"};
    private static final ResourceLocation INVENTORY = new ResourceLocation("textures/gui/container/inventory.png");
    private static final int ICON = 9;

    /** Status icon per live line and per sample line (-1: none); kept with the lines at each tick. */
    private final int[] liveIcons = new int[32];
    private final int[] sampleIcons = new int[32];
    private boolean icons;
    private int liveCount;

    public PotionEffects(LeanClient client) {
        super(client, ID, new HudStyle(ID, true, "none", "left"));
    }

    @Override
    protected void collect(Lines out) {
        icons = client.profile().flag(ID, "showIcon", false);
        boolean blinkOff = client.profile().flag(ID, "blink", true) && (client.mc().thePlayer.ticksExisted / 10) % 2 == 1;
        for (Object o : client.mc().thePlayer.getActivePotionEffects()) {
            PotionEffect effect = (PotionEffect) o;
            Potion potion = Potion.potionTypes[effect.getPotionID()];
            if (potion == null || out.size() >= liveIcons.length) {
                continue;
            }
            boolean low = effect.getDuration() <= 200;
            liveIcons[out.size()] = potion.hasStatusIcon() ? potion.getStatusIconIndex() : -1;
            line(out, potion, effect.getAmplifier(), Potion.getDurationString(effect), low && blinkOff);
        }
        liveCount = out.size();
    }

    private void line(Lines out, Potion potion, int amp, String duration, boolean dim) {
        StringBuilder s = new StringBuilder();
        if (client.profile().flag(ID, "showName", true)) {
            s.append(I18n.format(potion.getName()));
        }
        if (client.profile().flag(ID, "showLevel", true)) {
            s.append(amp >= 0 && amp < LEVELS.length ? LEVELS[amp] : " " + (amp + 1));
        }
        if (client.profile().flag(ID, "showDuration", true)) {
            if (s.length() > 0) {
                s.append(' ');
            }
            s.append(duration);
        }
        int color = client.profile().flag(ID, "effectColors", false) ? 0xFF000000 | potion.getLiquidColor() : 0;
        if (dim) {
            color = (color == 0 ? 0xFFFFFF & style.textColor : color & 0xFFFFFF) | 0x60000000;
        }
        out.add(s.toString().trim(), color);
    }

    @Override
    protected void sample(Lines out) {
        icons = client.profile().flag(ID, "showIcon", false);
        sampleIcons[0] = Potion.moveSpeed.getStatusIconIndex();
        line(out, Potion.moveSpeed, 1, "1:23", false);
        sampleIcons[1] = Potion.fireResistance.getStatusIconIndex();
        line(out, Potion.fireResistance, 0, "7:41", false);
    }

    @Override
    protected int iconWidth() {
        return icons ? ICON + 2 : 0;
    }

    @Override
    protected void drawIcons(int x, int y, int step, boolean sample) {
        int[] ids = sample ? sampleIcons : liveIcons;
        int n = sample ? 2 : liveCount;
        client.mc().getTextureManager().bindTexture(INVENTORY);
        GL11.glColor4f(1f, 1f, 1f, 1f);
        GL11.glEnable(GL11.GL_BLEND);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        for (int i = 0; i < n; i++) {
            int id = ids[i];
            if (id < 0) {
                continue;
            }
            float u = (id % 8) * 18 / 256f;
            float v = (198 + id / 8 * 18) / 256f;
            float s = 18 / 256f;
            int top = y + i * step - 1;
            t.addVertexWithUV(x, top + ICON, 0, u, v + s);
            t.addVertexWithUV(x + ICON, top + ICON, 0, u + s, v + s);
            t.addVertexWithUV(x + ICON, top, 0, u + s, v);
            t.addVertexWithUV(x, top, 0, u, v);
        }
        t.draw();
    }
}
