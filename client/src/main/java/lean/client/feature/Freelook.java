package lean.client.feature;

import lean.client.LeanClient;
import lean.client.Profile;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Freelook: while its key is held (or toggled on), the mouse turns a third-person camera around
 * you and your player keeps facing where it was. Some servers ban this, so it is off by default.
 */
public final class Freelook {
    private Freelook() {}

    public static boolean active;
    private static boolean toggled;
    private static float yaw;
    private static float pitch;
    private static int savedView;
    // The player's real rotation while the camera is set up.
    private static boolean swapped;
    private static float realYaw;
    private static float realPrevYaw;
    private static float realPitch;
    private static float realPrevPitch;

    public static void tick(LeanClient client) {
        Minecraft mc = client.mc();
        Profile p = client.profile();
        boolean want = false;
        if (p.enabled("freelook") && mc.thePlayer != null && mc.currentScreen == null) {
            if ("toggle".equals(p.text("freelook", "mode", "hold"))) {
                want = toggled;
            } else {
                want = down(p.key("freelook"));
            }
        } else {
            toggled = false;
        }
        if (want && !active) {
            active = true;
            yaw = mc.thePlayer.rotationYaw;
            pitch = mc.thePlayer.rotationPitch;
            savedView = mc.gameSettings.thirdPersonView;
            if (savedView == 0) {
                mc.gameSettings.thirdPersonView = 1;
            }
        } else if (!want && active) {
            active = false;
            mc.gameSettings.thirdPersonView = savedView;
        }
    }

    /** Toggle mode: the key flips it. */
    public static void onKey(LeanClient client, int key) {
        Profile p = client.profile();
        if (p.enabled("freelook") && key != 0 && key == p.key("freelook") && "toggle".equals(p.text("freelook", "mode", "hold"))) {
            toggled = !toggled;
        }
    }

    private static boolean down(int key) {
        if (key == 0) {
            return false;
        }
        return key < 0 ? Mouse.isButtonDown(key + 100) : Keyboard.isKeyDown(key);
    }

    /** Mouse movement; true when Freelook used it. Same math as the game's own mouse look. */
    public static boolean look(float dx, float dy) {
        if (!active) {
            return false;
        }
        yaw += dx * 0.15f;
        pitch = Math.max(-90f, Math.min(90f, pitch - dy * 0.15f));
        return true;
    }

    public static void beforeCamera() {
        Minecraft mc = Minecraft.getMinecraft();
        EntityLivingBase e = mc.renderViewEntity;
        if (e == null || e != mc.thePlayer) {
            return;
        }
        realYaw = e.rotationYaw;
        realPrevYaw = e.prevRotationYaw;
        realPitch = e.rotationPitch;
        realPrevPitch = e.prevRotationPitch;
        e.rotationYaw = e.prevRotationYaw = yaw;
        e.rotationPitch = e.prevRotationPitch = pitch;
        swapped = true;
    }

    public static void afterCamera() {
        if (!swapped) {
            return;
        }
        swapped = false;
        EntityLivingBase e = Minecraft.getMinecraft().renderViewEntity;
        if (e != null) {
            e.rotationYaw = realYaw;
            e.prevRotationYaw = realPrevYaw;
            e.rotationPitch = realPitch;
            e.prevRotationPitch = realPrevPitch;
        }
    }
}
