package lean.client.feature;

import lean.client.LeanClient;
import lean.client.Profile;
import lean.client.hud.HudElement;
import lean.client.hud.HudStyle;
import net.minecraft.block.Block;
import net.minecraft.block.material.MapColor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.entity.Entity;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * Minimap (Sketchy: the dots show players and mobs near you). The terrain is read a slice per
 * tick (a full pass every 8 ticks) into a small texture, uploaded once per pass; a frame draws one
 * textured square and a few dots.
 */
public final class Minimap implements HudElement {
    private static final String ID = "minimap";
    private static final int PASS_TICKS = 8;
    private final LeanClient client;
    private final HudStyle style = new HudStyle(ID, false, "none", "left");
    private DynamicTexture texture;
    private int size;
    private int[] back;
    private int[] heights;
    private int row;
    private int passX;
    private int passZ;
    private int mapX;
    private int mapZ;
    private boolean ready;
    private float[] dotX = new float[64];
    private float[] dotZ = new float[64];
    private int[] dotColor = new int[64];
    private int dots;

    public Minimap(LeanClient client) {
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
    public HudStyle style() {
        return style;
    }

    private int range() {
        return Math.round(client.profile().number(ID, "range", 32f));
    }

    private int mapSize() {
        return Math.round(client.profile().number(ID, "size", 80f));
    }

    @Override
    public void tick() {
        Profile p = client.profile();
        style.refresh(p);
        Minecraft mc = client.mc();
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        int r = Math.round(range() * 1.5f);
        int s = 2 * r;
        if (texture == null || size != s) {
            if (texture != null) {
                texture.deleteGlTexture();
            }
            texture = new DynamicTexture(s, s);
            size = s;
            back = new int[s * s];
            heights = new int[s];
            row = 0;
            ready = false;
        }
        World w = mc.theWorld;
        if (row == 0) {
            passX = (int) Math.floor(mc.thePlayer.posX) - r;
            passZ = (int) Math.floor(mc.thePlayer.posZ) - r;
            for (int i = 0; i < s; i++) {
                heights[i] = height(w, passX + i, passZ - 1);
            }
        }
        int end = Math.min(s, row + (s + PASS_TICKS - 1) / PASS_TICKS);
        for (; row < end; row++) {
            int z = passZ + row;
            for (int i = 0; i < s; i++) {
                back[row * s + i] = pixel(w, passX + i, z, i);
            }
        }
        if (row >= s) {
            System.arraycopy(back, 0, texture.getTextureData(), 0, back.length);
            texture.updateDynamicTexture();
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            mapX = passX;
            mapZ = passZ;
            ready = true;
            row = 0;
        }
        collectDots(mc, p);
    }

    private static int height(World w, int x, int z) {
        return w.blockExists(x, 64, z) ? w.getHeightValue(x, z) : -1;
    }

    /** One map pixel: the top block's map color, lighter or darker by the slope (like a map item). */
    private int pixel(World w, int x, int z, int column) {
        int h = height(w, x, z);
        int north = heights[column];
        heights[column] = h;
        if (h <= 0) {
            return 0;
        }
        Block b = w.getBlock(x, h - 1, z);
        MapColor mc = b.getMapColor(w.getBlockMetadata(x, h - 1, z));
        int c = mc != null ? mc.colorValue : 0;
        if (c == 0) {
            return 0xFF101010;
        }
        int shade = north < 0 || h == north ? 220 : h > north ? 255 : 180;
        int red = (c >> 16 & 255) * shade / 255;
        int green = (c >> 8 & 255) * shade / 255;
        int blue = (c & 255) * shade / 255;
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    private void collectDots(Minecraft mc, Profile p) {
        dots = 0;
        boolean players = p.flag(ID, "players", true);
        boolean mobs = p.flag(ID, "mobs", false);
        if (!players && !mobs) {
            return;
        }
        int range = range();
        double max = range * 1.5;
        for (Object o : mc.theWorld.loadedEntityList) {
            Entity e = (Entity) o;
            if (e == mc.thePlayer || dots >= dotX.length) {
                continue;
            }
            int color;
            if (e instanceof EntityPlayer) {
                if (!players || e.isInvisible()) {
                    continue;
                }
                color = 0xFFFFFFFF;
            } else if (e instanceof IMob) {
                if (!mobs) {
                    continue;
                }
                color = 0xFFFF4040;
            } else {
                continue;
            }
            double dx = e.posX - mc.thePlayer.posX;
            double dz = e.posZ - mc.thePlayer.posZ;
            if (Math.abs(dx) > max || Math.abs(dz) > max) {
                continue;
            }
            dotX[dots] = (float) dx;
            dotZ[dots] = (float) dz;
            dotColor[dots] = color;
            dots++;
        }
    }

    @Override
    public int width(FontRenderer font, boolean preview) {
        return mapSize();
    }

    @Override
    public int height(FontRenderer font, boolean preview) {
        return mapSize();
    }

    @Override
    public void draw(FontRenderer font, int x, int y, int color, boolean preview) {
        int s = mapSize();
        Gui.drawRect(x, y, x + s, y + s, 0xA0000000);
        Minecraft mc = client.mc();
        if (mc.thePlayer == null) {
            return;
        }
        int range = range();
        boolean rotate = client.profile().flag(ID, "rotate", true);
        float yaw = rotate ? mc.thePlayer.rotationYaw : 180f;
        double rad = Math.toRadians(yaw);
        double fX = -Math.sin(rad);
        double fZ = Math.cos(rad);
        double rX = -Math.cos(rad);
        double rZ = -Math.sin(rad);
        double px = mc.thePlayer.posX;
        double pz = mc.thePlayer.posZ;
        if (ready && texture != null) {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture.getGlTextureId());
            GL11.glColor4f(1f, 1f, 1f, 1f);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            Tessellator t = Tessellator.instance;
            t.startDrawingQuads();
            corner(t, x, y + s, -1, 1, range, px, pz, rX, rZ, fX, fZ);
            corner(t, x + s, y + s, 1, 1, range, px, pz, rX, rZ, fX, fZ);
            corner(t, x + s, y, 1, -1, range, px, pz, rX, rZ, fX, fZ);
            corner(t, x, y, -1, -1, range, px, pz, rX, rZ, fX, fZ);
            t.draw();
        }
        float half = s / 2f;
        for (int i = 0; i < dots; i++) {
            double sx = (dotX[i] * rX + dotZ[i] * rZ) / range;
            double sy = -(dotX[i] * fX + dotZ[i] * fZ) / range;
            if (Math.abs(sx) > 1 || Math.abs(sy) > 1) {
                continue;
            }
            int dx = Math.round(x + half + (float) sx * half);
            int dy = Math.round(y + half + (float) sy * half);
            Gui.drawRect(dx - 1, dy - 1, dx + 1, dy + 1, dotColor[i]);
        }
        int cx = Math.round(x + half);
        int cy = Math.round(y + half);
        Gui.drawRect(cx - 1, cy - 1, cx + 2, cy + 2, 0xFF000000);
        Gui.drawRect(cx, cy, cx + 1, cy + 1, 0xFFF0384F);
        if (!rotate) {
            // Which way you face, as a short line.
            double hr = Math.toRadians(mc.thePlayer.rotationYaw);
            int ex = cx + (int) Math.round(-Math.sin(hr) * 5);
            int ey = cy + (int) Math.round(Math.cos(hr) * 5);
            Gui.drawRect(Math.min(cx, ex), Math.min(cy, ey), Math.max(cx, ex) + 1, Math.max(cy, ey) + 1, 0xFFF0384F);
        }
        // North on the edge.
        double nx = -rZ;
        double ny = fZ;
        double len = Math.max(Math.abs(nx), Math.abs(ny));
        int lx = Math.round(x + half + (float) (nx / len) * (half - 5));
        int ly = Math.round(y + half + (float) (ny / len) * (half - 5));
        font.drawString("N", lx - 2, ly - 4, 0xFFFFFFFF, true);
        GL11.glColor4f(1f, 1f, 1f, 1f);
    }

    private void corner(Tessellator t, int sx, int sy, int cx, int cy, int range, double px, double pz,
                        double rX, double rZ, double fX, double fZ) {
        double wx = px + range * (cx * rX - cy * fX);
        double wz = pz + range * (cx * rZ - cy * fZ);
        t.addVertexWithUV(sx, sy, 0, (wx - mapX) / size, (wz - mapZ) / size);
    }
}
