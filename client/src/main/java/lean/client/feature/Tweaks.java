package lean.client.feature;

import lean.client.Profile;

/**
 * The settings of the mods that hook the game's own rendering, copied into plain fields when the
 * profile changes (checked once a tick). Hooks run per entity or per frame, so they read these
 * fields and never the profile. Every mod here is off unless turned on, and a hook that finds its
 * mod off returns straight away.
 */
public final class Tweaks {
    private Tweaks() {}

    private static int seen = -1;

    public static boolean hitColor;
    public static float hitR, hitG, hitB, hitA;

    public static boolean hurtCam;
    public static float hurtShake;

    public static boolean outline;
    public static int outlineColor;
    public static float outlineWidth;
    public static boolean outlineFill;
    public static int outlineFillColor;

    public static boolean glint;
    public static float glintR, glintG, glintB;
    public static boolean shinyPots;

    public static boolean particles;
    public static int particleAmount;
    public static int splashAmount;
    public static int critMultiplier;

    public static boolean weather;
    /** 0 clear, 1 rain, 2 thunder. */
    public static int weatherMode;
    public static boolean time;
    public static long timeTicks;

    public static boolean itemPhysics;
    public static boolean items2d;

    public static boolean nametags;
    public static boolean nametagOwn;
    public static float nametagBackground;
    public static boolean nametagShadow;

    public static boolean hitboxes;
    public static int hitboxColor;
    public static boolean hitboxPlayersOnly;
    public static boolean hitboxLook;

    public static boolean motionBlur;
    public static float motionBlurAmount;
    public static boolean menuBlur;

    public static boolean scoreboard;

    public static void refresh(Profile p) {
        if (p.version() == seen) {
            return;
        }
        seen = p.version();
        hitColor = p.enabled("hitColor");
        int hc = p.color("hitColor", "color", 0x66FF0000);
        hitR = (hc >> 16 & 255) / 255f;
        hitG = (hc >> 8 & 255) / 255f;
        hitB = (hc & 255) / 255f;
        hitA = (hc >>> 24) / 255f;

        hurtCam = p.enabled("hurtCam");
        hurtShake = p.number("hurtCam", "shake", 0f) / 100f;

        outline = p.enabled("blockOutline");
        outlineColor = p.color("blockOutline", "color", 0x66000000);
        outlineWidth = p.number("blockOutline", "width", 2f);
        outlineFill = p.flag("blockOutline", "fill", false);
        outlineFillColor = p.color("blockOutline", "fillColor", 0x22FFFFFF);

        glint = p.enabled("glint");
        int gc = p.color("glint", "color", 0xFF8040CC);
        glintR = (gc >> 16 & 255) / 255f;
        glintG = (gc >> 8 & 255) / 255f;
        glintB = (gc & 255) / 255f;
        shinyPots = p.enabled("shinyPots");

        particles = p.enabled("particles");
        particleAmount = Math.round(p.number("particles", "amount", 100f));
        splashAmount = Math.round(p.number("particles", "splash", 100f));
        critMultiplier = Math.round(p.number("particles", "crits", 1f));

        weather = p.enabled("weather");
        String mode = p.text("weather", "mode", "clear");
        weatherMode = "thunder".equals(mode) ? 2 : "rain".equals(mode) ? 1 : 0;
        time = p.enabled("time");
        int hour = Math.round(p.number("time", "hour", 12f));
        timeTicks = ((hour - 6) * 1000L + 24000L) % 24000L;

        itemPhysics = p.enabled("itemPhysics");
        items2d = p.enabled("items2d");

        nametags = p.enabled("nametags");
        nametagOwn = p.flag("nametags", "showOwn", true);
        nametagBackground = p.number("nametags", "background", 25f) / 100f;
        nametagShadow = p.flag("nametags", "shadow", false);

        hitboxes = p.enabled("hitboxes");
        hitboxColor = p.color("hitboxes", "color", 0xFFFFFFFF);
        hitboxPlayersOnly = p.flag("hitboxes", "playersOnly", true);
        hitboxLook = p.flag("hitboxes", "lookLine", true);

        motionBlur = p.enabled("motionBlur");
        motionBlurAmount = p.number("motionBlur", "amount", 50f) / 100f;
        menuBlur = p.enabled("menuBlur");

        scoreboard = p.enabled("scoreboard");
        Badges.refresh(p);
        LunarBadges.refresh(p);
    }

    // ---- hit color --------------------------------------------------------------------------

    /** The game's red hurt tint is glColor4f(brightness, 0, 0, 0.4); Hit Color swaps the color. */
    public static boolean isHurtTint(float r, float g, float b, float a) {
        return hitColor && g == 0f && b == 0f && a == 0.4f;
    }

    // ---- glint ------------------------------------------------------------------------------

    /** Potion color for Shiny Pots, or -1; set while a potion is being drawn. */
    public static int glintPotionColor = -1;

    /** The game's glint color is purple (0.5, 0.25, 0.8) times a brightness. */
    public static boolean isGlint(float r, float g, float b) {
        return b > 0f && Math.abs(r / b - 0.625f) < 0.01f && Math.abs(g / b - 0.3125f) < 0.01f;
    }

    /** Sets the glint color in place of the game's purple, keeping its brightness. */
    public static void glintColor(float r, float g, float b, float a) {
        float k = b / 0.8f; // the game's brightness factor
        if (shinyPots && glintPotionColor >= 0) {
            int c = glintPotionColor;
            float s = Math.min(1f, k * 1.25f);
            org.lwjgl.opengl.GL11.glColor4f((c >> 16 & 255) / 255f * s, (c >> 8 & 255) / 255f * s, (c & 255) / 255f * s, a);
        } else if (glint) {
            org.lwjgl.opengl.GL11.glColor4f(glintR * k, glintG * k, glintB * k, a);
        } else {
            org.lwjgl.opengl.GL11.glColor4f(r, g, b, a);
        }
    }

    // ---- particles --------------------------------------------------------------------------

    private static int particleCounter;
    private static int splashCounter;

    /** Whether to keep a new particle; keeps an even share of {@code amount} percent. */
    public static boolean keepParticle(Object fx) {
        boolean splash = fx instanceof net.minecraft.client.particle.EntitySpellParticleFX;
        int amount = splash ? splashAmount : particleAmount;
        if (amount >= 100) {
            return true;
        }
        if (amount <= 0) {
            return false;
        }
        int n = (splash ? splashCounter++ : particleCounter++) & 0x7FFFFFFF;
        n %= 100;
        return (n + 1) * amount / 100 != n * amount / 100;
    }
}
