package lean.client.feature;

import lean.client.LeanClient;
import lean.client.Profile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * Things drawn in the world: TNT Countdown, Team View, Enemy Health, Chunk Borders and the
 * Hitboxes style. The entities each one needs are picked once a tick, and only for mods that are
 * on; a frame only draws what was picked.
 */
public final class WorldDraw {
    private final LeanClient client;
    private final List<EntityTNTPrimed> tnt = new ArrayList<EntityTNTPrimed>();
    private final List<EntityPlayer> team = new ArrayList<EntityPlayer>();
    private final List<EntityPlayer> health = new ArrayList<EntityPlayer>();
    private boolean anyOn;

    public WorldDraw(LeanClient client) {
        this.client = client;
    }

    public void tick() {
        tnt.clear();
        team.clear();
        health.clear();
        Profile p = client.profile();
        Minecraft mc = client.mc();
        boolean tntOn = p.enabled("tntTimer");
        boolean teamOn = p.enabled("teamView");
        boolean healthOn = p.enabled("healthBars");
        anyOn = tntOn || teamOn || healthOn || p.enabled("chunkBorders");
        if (mc.theWorld == null || mc.thePlayer == null || !anyOn) {
            return;
        }
        if (tntOn) {
            for (Object o : mc.theWorld.loadedEntityList) {
                if (o instanceof EntityTNTPrimed && ((Entity) o).getDistanceSqToEntity(mc.thePlayer) < 64 * 64) {
                    tnt.add((EntityTNTPrimed) o);
                }
            }
        }
        if (teamOn || healthOn) {
            boolean green = p.flag("teamView", "greenNames", true);
            for (Object o : mc.theWorld.playerEntities) {
                EntityPlayer e = (EntityPlayer) o;
                if (e == mc.thePlayer || e.isInvisibleToPlayer(mc.thePlayer)) {
                    continue;
                }
                if (teamOn && isTeammate(mc.thePlayer, e, green)) {
                    team.add(e);
                }
                if (healthOn && e.getDistanceSqToEntity(mc.thePlayer) < 48 * 48) {
                    health.add(e);
                }
            }
        }
    }

    /** Same scoreboard team as you, or (HCF style) a green name. */
    private static boolean isTeammate(EntityClientPlayerMP me, EntityPlayer other, boolean greenNames) {
        if (me.isOnSameTeam(other)) {
            return true;
        }
        if (!greenNames) {
            return false;
        }
        ScorePlayerTeam t = me.worldObj.getScoreboard().getPlayersTeam(other.getCommandSenderName());
        String prefix = t != null ? t.getColorPrefix() : "";
        return prefix.contains("§a") || prefix.contains("§2");
    }

    /** World pass, before the hand; the camera is set up. */
    public void render(float pt) {
        if (!anyOn) {
            return;
        }
        Profile p = client.profile();
        Minecraft mc = client.mc();
        double cx = RenderManager.renderPosX;
        double cy = RenderManager.renderPosY;
        double cz = RenderManager.renderPosZ;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        mc.entityRenderer.disableLightmap(pt);
        GL11.glDisable(GL11.GL_FOG);
        if (p.enabled("chunkBorders") && mc.thePlayer != null) {
            chunkBorders(mc.thePlayer, cx, cy, cz);
        }
        for (int i = 0; i < tnt.size(); i++) {
            EntityTNTPrimed e = tnt.get(i);
            float secs = Math.max(0, e.fuse - pt) / 20f;
            int color = secs > 2f ? 0xFF55FF55 : secs > 1f ? 0xFFFFFF55 : 0xFFFF5555;
            label(lerp(e.lastTickPosX, e.posX, pt) - cx, lerp(e.lastTickPosY, e.posY, pt) - cy + e.height + 0.5, lerp(e.lastTickPosZ, e.posZ, pt) - cz,
                String.format("%.1f", secs), color, false);
        }
        if (!team.isEmpty()) {
            int color = p.color("teamView", "color", 0xFF55FF55);
            boolean walls = p.flag("teamView", "throughWalls", true);
            for (int i = 0; i < team.size(); i++) {
                EntityPlayer e = team.get(i);
                marker(lerp(e.lastTickPosX, e.posX, pt) - cx, feet(e, pt) - cy + e.height + 1.05, lerp(e.lastTickPosZ, e.posZ, pt) - cz, color, walls);
            }
        }
        if (!health.isEmpty()) {
            boolean hearts = !"health".equals(p.text("healthBars", "format", "hearts"));
            for (int i = 0; i < health.size(); i++) {
                EntityPlayer e = health.get(i);
                float hp = e.getHealth();
                float max = Math.max(1f, e.getMaxHealth());
                int color = hp > max * 0.66f ? 0xFF55FF55 : hp > max * 0.33f ? 0xFFFFFF55 : 0xFFFF5555;
                String text = hearts ? String.format("%.1f ❤", hp / 2f) : String.format("%.0f HP", hp);
                label(lerp(e.lastTickPosX, e.posX, pt) - cx, feet(e, pt) - cy + e.height + 0.8, lerp(e.lastTickPosZ, e.posZ, pt) - cz, text, color, false);
            }
        }
        GL11.glPopAttrib();
    }

    private static double lerp(double a, double b, float t) {
        return a + (b - a) * t;
    }

    /** Feet height, whichever way the player's position is kept. */
    private static double feet(EntityPlayer e, float pt) {
        return lerp(e.lastTickPosY, e.posY, pt) - e.yOffset;
    }

    // ---- drawing helpers --------------------------------------------------------------------

    public static void color(int argb) {
        GL11.glColor4f((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
    }

    /** The six faces of a box (the tessellator must be drawing quads). */
    public static void box(Tessellator t, AxisAlignedBB b) {
        t.addVertex(b.minX, b.minY, b.minZ); t.addVertex(b.maxX, b.minY, b.minZ); t.addVertex(b.maxX, b.minY, b.maxZ); t.addVertex(b.minX, b.minY, b.maxZ);
        t.addVertex(b.minX, b.maxY, b.minZ); t.addVertex(b.minX, b.maxY, b.maxZ); t.addVertex(b.maxX, b.maxY, b.maxZ); t.addVertex(b.maxX, b.maxY, b.minZ);
        t.addVertex(b.minX, b.minY, b.minZ); t.addVertex(b.minX, b.maxY, b.minZ); t.addVertex(b.maxX, b.maxY, b.minZ); t.addVertex(b.maxX, b.minY, b.minZ);
        t.addVertex(b.minX, b.minY, b.maxZ); t.addVertex(b.maxX, b.minY, b.maxZ); t.addVertex(b.maxX, b.maxY, b.maxZ); t.addVertex(b.minX, b.maxY, b.maxZ);
        t.addVertex(b.minX, b.minY, b.minZ); t.addVertex(b.minX, b.minY, b.maxZ); t.addVertex(b.minX, b.maxY, b.maxZ); t.addVertex(b.minX, b.maxY, b.minZ);
        t.addVertex(b.maxX, b.minY, b.minZ); t.addVertex(b.maxX, b.maxY, b.minZ); t.addVertex(b.maxX, b.maxY, b.maxZ); t.addVertex(b.maxX, b.minY, b.maxZ);
    }

    /** Hitboxes: the entity's box (at camera-relative x, y, z) and where it looks. */
    public static void hitbox(Entity entity, double x, double y, double z) {
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(770, 771, 1, 0);
        AxisAlignedBB b = entity.boundingBox;
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(b.minX - entity.posX + x, b.minY - entity.posY + y, b.minZ - entity.posZ + z,
            b.maxX - entity.posX + x, b.maxY - entity.posY + y, b.maxZ - entity.posZ + z);
        GL11.glLineWidth(1.5f);
        net.minecraft.client.renderer.RenderGlobal.drawOutlinedBoundingBox(box, Tweaks.hitboxColor & 0xFFFFFF);
        if (Tweaks.hitboxLook) {
            Vec3 look = entity.getLookVec();
            double eye = box.minY + (entity instanceof EntityPlayer ? 1.62 : entity.height * 0.85);
            Tessellator t = Tessellator.instance;
            t.startDrawing(GL11.GL_LINES);
            t.setColorOpaque_I(0x5555FF);
            t.addVertex(x, eye, z);
            t.addVertex(x + look.xCoord * 2, eye + look.yCoord * 2, z + look.zCoord * 2);
            t.draw();
        }
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
    }

    private static void billboardStart(double x, double y, double z, boolean walls) {
        RenderManager rm = RenderManager.instance;
        GL11.glPushMatrix();
        GL11.glTranslated(x, y, z);
        GL11.glNormal3f(0f, 1f, 0f);
        GL11.glRotatef(-rm.playerViewY, 0f, 1f, 0f);
        GL11.glRotatef(rm.playerViewX, 1f, 0f, 0f);
        float s = 0.026666668f;
        GL11.glScalef(-s, -s, s);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDepthMask(false);
        if (walls) {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
        }
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(770, 771, 1, 0);
    }

    private static void billboardEnd() {
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1f, 1f, 1f, 1f);
        GL11.glPopMatrix();
    }

    /** A name-tag style label facing the camera, at camera-relative (x, y, z). */
    public static void label(double x, double y, double z, String text, int color, boolean walls) {
        FontRenderer f = Minecraft.getMinecraft().fontRendererObj;
        billboardStart(x, y, z, walls);
        int w = f.getStringWidth(text) / 2;
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.setColorRGBA_F(0f, 0f, 0f, 0.25f);
        t.addVertex(-w - 1, -1, 0);
        t.addVertex(-w - 1, 8, 0);
        t.addVertex(w + 1, 8, 0);
        t.addVertex(w + 1, -1, 0);
        t.draw();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        f.drawString(text, -w, 0, color);
        billboardEnd();
    }

    /** Team View: a downward triangle over a teammate. */
    private static void marker(double x, double y, double z, int color, boolean walls) {
        billboardStart(x, y, z, walls);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_CULL_FACE);
        Tessellator t = Tessellator.instance;
        t.startDrawing(GL11.GL_TRIANGLES);
        t.setColorRGBA_I(0, 160);
        t.addVertex(-6, -1, 0);
        t.addVertex(6, -1, 0);
        t.addVertex(0, 9, 0);
        t.setColorRGBA_I(color & 0xFFFFFF, color >>> 24);
        t.addVertex(-4.5, 0, 0);
        t.addVertex(4.5, 0, 0);
        t.addVertex(0, 7.5, 0);
        t.draw();
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        billboardEnd();
    }

    /** Chunk Borders: the corners of nearby chunks, and a grid on the walls of the one you are in. */
    private static void chunkBorders(EntityPlayer me, double cx, double cy, double cz) {
        int chunkX = (int) Math.floor(me.posX) >> 4;
        int chunkZ = (int) Math.floor(me.posZ) >> 4;
        double x0 = (chunkX << 4) - cx;
        double z0 = (chunkZ << 4) - cz;
        double feet = Math.floor(me.boundingBox.minY);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(770, 771, 1, 0);
        GL11.glLineWidth(1.5f);
        Tessellator t = Tessellator.instance;
        t.startDrawing(GL11.GL_LINES);
        // Corners of the 5x5 chunks around you.
        t.setColorRGBA_I(0xFF4040, 200);
        for (int i = -2; i <= 3; i++) {
            for (int k = -2; k <= 3; k++) {
                if ((i == 0 || i == 1) && (k == 0 || k == 1)) {
                    continue;
                }
                t.addVertex(x0 + i * 16, -cy, z0 + k * 16);
                t.addVertex(x0 + i * 16, 256 - cy, z0 + k * 16);
            }
        }
        // Your chunk: a grid every 2 blocks across, every 2 blocks up around your feet.
        t.setColorRGBA_I(0xFFD040, 160);
        for (int s = 0; s <= 16; s += 2) {
            double yLo = -cy;
            double yHi = 256 - cy;
            t.addVertex(x0 + s, yLo, z0); t.addVertex(x0 + s, yHi, z0);
            t.addVertex(x0 + s, yLo, z0 + 16); t.addVertex(x0 + s, yHi, z0 + 16);
            t.addVertex(x0, yLo, z0 + s); t.addVertex(x0, yHi, z0 + s);
            t.addVertex(x0 + 16, yLo, z0 + s); t.addVertex(x0 + 16, yHi, z0 + s);
        }
        for (double y = feet - 16; y <= feet + 16; y += 2) {
            double ry = y - cy;
            t.addVertex(x0, ry, z0); t.addVertex(x0 + 16, ry, z0);
            t.addVertex(x0 + 16, ry, z0); t.addVertex(x0 + 16, ry, z0 + 16);
            t.addVertex(x0 + 16, ry, z0 + 16); t.addVertex(x0, ry, z0 + 16);
            t.addVertex(x0, ry, z0 + 16); t.addVertex(x0, ry, z0);
        }
        t.draw();
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glColor4f(1f, 1f, 1f, 1f);
    }
}
