package lean.client.feature;

import lean.client.LeanClient;
import net.minecraft.client.settings.GameSettings;

/**
 * Full brightness by raising the game's own gamma setting, so it adds no rendering work. The
 * player's real brightness is remembered and is what gets written to options.txt.
 */
public final class Fullbright {
    private static final float BRIGHT = 10f;
    private final LeanClient client;
    private float normal;

    public Fullbright(LeanClient client) {
        this.client = client;
        normal = Math.min(client.mc().gameSettings.gammaSetting, 1f);
    }

    public void tick() {
        GameSettings settings = client.mc().gameSettings;
        if (client.profile().enabled("fullbright")) {
            if (settings.gammaSetting != BRIGHT) {
                // Moving the brightness slider while fullbright is on sets the normal value.
                normal = Math.min(settings.gammaSetting, 1f);
                settings.gammaSetting = BRIGHT;
            }
        } else if (settings.gammaSetting == BRIGHT) {
            settings.gammaSetting = normal;
        }
    }

    /** The brightness options.txt should store: the player's own, never the override. */
    public float savedGamma(float current) {
        return current == BRIGHT ? normal : current;
    }
}
