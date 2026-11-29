package lean.client.feature;

import lean.client.LeanClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.shader.ShaderGroup;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;

/**
 * Motion Blur: last frame's picture blended over the new one (a copy and one quad per frame,
 * only while on). Menu Blur: the game's own blur shader behind menus, only while a menu is open.
 */
public final class Blur {
    private Blur() {}

    private static int texture = -1;
    private static int texW;
    private static int texH;
    private static boolean primed;

    /** Right after the world is drawn, before the HUD. */
    public static void motion() {
        Minecraft mc = Minecraft.getMinecraft();
        int w = mc.displayWidth;
        int h = mc.displayHeight;
        if (texture < 0) {
            texture = GL11.glGenTextures();
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        if (w != texW || h != texH) {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, w, h, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            texW = w;
            texH = h;
            primed = false;
        }
        if (primed) {
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPushMatrix();
            GL11.glLoadIdentity();
            GL11.glOrtho(0, 1, 0, 1, -1, 1);
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPushMatrix();
            GL11.glLoadIdentity();
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            OpenGlHelper.glBlendFunc(770, 771, 1, 0);
            GL11.glColor4f(1f, 1f, 1f, Tweaks.motionBlurAmount);
            Tessellator t = Tessellator.instance;
            t.startDrawingQuads();
            t.addVertexWithUV(0, 0, 0, 0, 0);
            t.addVertexWithUV(1, 0, 0, 1, 0);
            t.addVertexWithUV(1, 1, 0, 1, 1);
            t.addVertexWithUV(0, 1, 0, 0, 1);
            t.draw();
            GL11.glColor4f(1f, 1f, 1f, 1f);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
        }
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
        primed = true;
    }

    /** Turned off: the next frame starts a fresh trail. */
    public static void resetMotion() {
        primed = false;
    }

    // ---- menu blur --------------------------------------------------------------------------

    private static ShaderGroup menu;
    private static Field groupField;
    private static boolean broken;

    /** Once a tick: the blur shader goes on while a menu (not chat) is open over the world. */
    public static void menuTick(Minecraft mc) {
        boolean want = Tweaks.menuBlur && !broken && OpenGlHelper.shadersSupported && mc.theWorld != null
            && mc.currentScreen != null && !(mc.currentScreen instanceof GuiChat);
        if (want && menu == null) {
            try {
                ShaderGroup g = new ShaderGroup(mc.getTextureManager(), mc.getResourceManager(), mc.getFramebuffer(),
                    new ResourceLocation("shaders/post/blur.json"));
                g.createBindFramebuffers(mc.displayWidth, mc.displayHeight);
                if (setGroup(mc.entityRenderer, g)) {
                    menu = g;
                } else {
                    g.deleteShaderGroup();
                    broken = true;
                }
            } catch (Exception e) {
                LeanClient.LOG.warn("Menu blur is not available", e);
                broken = true;
            }
        } else if (!want && menu != null) {
            if (getGroup(mc.entityRenderer) == menu) {
                setGroup(mc.entityRenderer, null);
            }
            menu.deleteShaderGroup();
            menu = null;
        }
    }

    private static Field field() {
        if (groupField == null) {
            for (Field f : EntityRenderer.class.getDeclaredFields()) {
                if (f.getType() == ShaderGroup.class) {
                    f.setAccessible(true);
                    groupField = f;
                    break;
                }
            }
        }
        return groupField;
    }

    private static ShaderGroup getGroup(EntityRenderer r) {
        try {
            return field() != null ? (ShaderGroup) field().get(r) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean setGroup(EntityRenderer r, ShaderGroup g) {
        try {
            if (field() == null) {
                return false;
            }
            field().set(r, g);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
