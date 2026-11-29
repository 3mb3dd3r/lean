package lean.client.feature;

import lean.client.LeanClient;
import lean.client.hud.HudStyle;
import lean.client.hud.TextElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Pressing the game's sprint key turns sprinting on until it is pressed again. While on, the
 * sprint key is held down for the game every tick, so all of vanilla's sprint rules still apply.
 */
public final class ToggleSprint extends TextElement {
    private static final String ID = "toggleSprint";
    public static final String STATUS = "Sprinting (Toggled)";

    public ToggleSprint(LeanClient client) {
        super(client, ID, new HudStyle(ID, true, "square", "left"));
    }

    public void onSprintKey() {
        if (!client.profile().enabled(ID)) {
            return;
        }
        boolean toggled = !isToggled();
        client.profile().setFlag(ID, "toggled", toggled);
        client.profile().save();
        if (!toggled) {
            int code = client.mc().gameSettings.keyBindSprint.getKeyCode();
            KeyBinding.setKeyBindState(code, physicallyDown(code));
        }
    }

    /** Holds the sprint key while toggled; runs every tick whether or not the status is shown. */
    public void holdKey() {
        Minecraft mc = client.mc();
        if (mc.thePlayer == null || mc.currentScreen != null || !client.profile().enabled(ID) || !isToggled()) {
            return;
        }
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), true);
    }

    public boolean isToggled() {
        return client.profile().flag(ID, "toggled");
    }

    private static boolean physicallyDown(int code) {
        return code < 0 ? Mouse.isButtonDown(code + 100) : code > 0 && Keyboard.isKeyDown(code);
    }

    @Override
    public boolean visible() {
        return client.profile().enabled(ID) && client.profile().flag(ID, "showStatus");
    }

    private String status() {
        return client.profile().text(ID, "statusText", STATUS);
    }

    @Override
    protected void collect(Lines out) {
        if (isToggled()) {
            out.add(status());
        }
    }

    @Override
    protected void sample(Lines out) {
        out.add(status());
    }
}
