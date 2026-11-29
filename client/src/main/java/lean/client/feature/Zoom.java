package lean.client.feature;

import lean.client.LeanClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

import java.lang.reflect.Field;

/**
 * Hold the zoom key to see at a fraction of the field of view, optionally with the game's smooth
 * camera, and scroll while zoomed to zoom further. Only the FOV changes, so it costs nothing.
 * When OptiFine's own zoom uses the same key, OptiFine zooms and this stays out of the way.
 */
public final class Zoom {
    private static final String ID = "zoom";
    private final LeanClient client;
    private final Field optifineKey;
    private int key;
    private boolean smooth;
    private boolean scroll;
    private float factor = 4f;
    /** The factor while zoomed, changed by scrolling; starts at the setting each time. */
    private float current = 4f;
    private boolean zooming;
    private boolean smoothBefore;
    /** Dev only: zoom without the key held (autotest). */
    public boolean forced;

    public Zoom(LeanClient client) {
        this.client = client;
        optifineKey = optifineZoomField();
    }

    private static Field optifineZoomField() {
        try {
            Field f = GameSettings.class.getDeclaredField("ofKeyBindZoom");
            f.setAccessible(true);
            return f;
        } catch (Throwable e) {
            return null; // no OptiFine
        }
    }

    public void tick() {
        key = client.profile().enabled(ID) ? client.profile().key("zoom") : 0;
        smooth = client.profile().flag(ID, "smooth");
        scroll = client.profile().flag(ID, "scroll", true);
        factor = Math.max(1.5f, Math.min(10f, client.profile().number(ID, "factor", 4f)));
        if (key != 0 && optifineKey != null) {
            try {
                KeyBinding of = (KeyBinding) optifineKey.get(client.mc().gameSettings);
                if (of != null && of.getKeyCode() == key) {
                    key = 0;
                }
            } catch (Exception ignored) {
                // keep ours
            }
        }
    }

    /** How much the world is magnified right now (1 when not zoomed). */
    public float magnification() {
        return zooming ? current : 1f;
    }

    /** The mouse wheel turned; true when zoom used it (the hotbar then stays put). */
    public boolean scrolled(int wheel) {
        if (!zooming || !scroll || wheel == 0) {
            return false;
        }
        current = Math.max(1.5f, Math.min(30f, wheel > 0 ? current * 1.25f : current / 1.25f));
        return true;
    }

    /** The field of view to use this frame; called every frame, so only a key check. */
    public float fov(float fov) {
        Minecraft mc = client.mc();
        boolean want = forced || key > 0 && mc.currentScreen == null && Keyboard.isKeyDown(key);
        if (want != zooming) {
            zooming = want;
            if (want) {
                current = factor;
                smoothBefore = mc.gameSettings.smoothCamera;
                if (smooth) {
                    mc.gameSettings.smoothCamera = true;
                }
            } else {
                mc.gameSettings.smoothCamera = smoothBefore;
            }
        }
        return zooming ? fov / current : fov;
    }
}
