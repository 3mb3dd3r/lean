package lean.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.lwjgl.input.Keyboard;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.Charset;

/**
 * The active settings profile ({@code <gameDir>/lean/profile.json}), written by the launcher
 * before each launch. Format: docs/launch-contract.md. Missing fields fall back to defaults,
 * and fields this class doesn't know about are kept when the file is saved again.
 */
public final class Profile {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Read-only defaults for lookups of missing fields (built once: lookups run every frame). */
    private static final JsonObject DEFAULTS = defaults();

    private final File file;
    private final JsonObject root;
    /** Bumped by every change, so cached settings know when to read again. */
    private int version;

    private Profile(File file, JsonObject root) {
        this.file = file;
        this.root = root;
    }

    /** Reads the profile, or starts from defaults (and writes them) if the file is missing or broken. */
    public static Profile load(File file) {
        if (file.isFile()) {
            Reader reader = null;
            try {
                reader = new InputStreamReader(new FileInputStream(file), UTF8);
                JsonElement parsed = new JsonParser().parse(reader);
                if (parsed != null && parsed.isJsonObject()) {
                    return new Profile(file, parsed.getAsJsonObject());
                }
                LeanClient.LOG.warn("{} is not a JSON object, using defaults", file);
            } catch (Exception e) {
                LeanClient.LOG.warn("Could not read {}, using defaults", file, e);
            } finally {
                closeQuietly(reader);
            }
        }
        Profile profile = new Profile(file, defaults());
        profile.save();
        return profile;
    }

    static JsonObject defaults() {
        JsonObject root = new JsonObject();
        root.addProperty("schema", 1);
        root.addProperty("id", "default");
        root.addProperty("name", "Default");
        JsonObject hud = new JsonObject();
        hud.addProperty("color", "FFFFFF");
        hud.addProperty("shadow", true);
        root.add("hud", hud);
        // Default positions stack without overlapping down to a 240-pixel-high scaled screen.
        root.add("toggleSprint", section(true, 0.5f, 1.0f, "showStatus", true));
        root.getAsJsonObject("toggleSprint").addProperty("toggled", false);
        root.add("cps", section(true, 0.5f, 5.0f, "showRight", true));
        root.add("coords", section(true, 0.5f, 9.5f, "showDirection", true));
        root.add("potCounter", section(true, 0.5f, 18.0f, null, false));
        JsonObject items = section(false, 0.5f, 22.5f, "gapples", true);
        items.addProperty("pearls", true);
        items.addProperty("debuffs", true);
        root.add("itemCounter", items);
        root.add("armorStatus", section(true, 100f, 60f, "showDurability", true));
        root.add("potionEffects", section(true, 100f, 12f, null, false));
        JsonObject keystrokes = section(false, 0.5f, 37f, "showMouse", true);
        keystrokes.addProperty("showSpace", true);
        root.add("keystrokes", keystrokes);
        root.add("fps", section(false, 100f, 1f, null, false));
        root.add("ping", section(false, 100f, 5f, null, false));
        // Mods added later: all off; positions only matter once one is turned on.
        root.add("compass", section(false, 36f, 1f, null, false));
        root.add("combo", section(false, 22f, 10f, null, false));
        root.add("reach", section(false, 22f, 14f, null, false));
        root.add("cooldowns", section(false, 22f, 18f, null, false));
        root.add("saturation", section(false, 22f, 26f, null, false));
        root.add("clock", section(false, 22f, 30f, null, false));
        root.add("memory", section(false, 22f, 34f, null, false));
        root.add("serverAddress", section(false, 22f, 38f, null, false));
        root.add("playtime", section(false, 22f, 42f, null, false));
        root.add("stopwatch", section(false, 22f, 46f, null, false));
        root.add("packDisplay", section(false, 22f, 50f, null, false));
        root.add("scoreboard", section(false, 100f, 38f, null, false));
        root.add("minimap", section(false, 100f, 1f, null, false));
        JsonObject fullbright = new JsonObject();
        fullbright.addProperty("enabled", false);
        root.add("fullbright", fullbright);
        JsonObject zoom = new JsonObject();
        zoom.addProperty("enabled", true);
        zoom.addProperty("smooth", true);
        root.add("zoom", zoom);
        JsonObject waypoints = new JsonObject();
        waypoints.addProperty("enabled", true);
        waypoints.addProperty("showDistance", true);
        root.add("waypoints", waypoints);
        JsonObject badge = new JsonObject();
        badge.addProperty("enabled", true);
        badge.addProperty("showMine", true);
        badge.addProperty("tabList", true);
        root.add("leanBadge", badge);
        JsonObject lunar = new JsonObject();
        lunar.addProperty("enabled", false);
        lunar.addProperty("tabList", true);
        root.add("lunarBadge", lunar);
        JsonObject keys = new JsonObject();
        keys.addProperty("addWaypoint", "B");
        keys.addProperty("waypointMenu", "M");
        keys.addProperty("hudEditor", "RSHIFT");
        keys.addProperty("zoom", "C");
        keys.addProperty("freelook", "LMENU");
        keys.addProperty("stopwatch", "NONE");
        root.add("keys", keys);
        return root;
    }

    private static JsonObject section(boolean enabled, float x, float y, String option, boolean optionValue) {
        JsonObject s = new JsonObject();
        s.addProperty("enabled", enabled);
        if (option != null) {
            s.addProperty(option, optionValue);
        }
        s.addProperty("x", x);
        s.addProperty("y", y);
        return s;
    }

    public String id() {
        return string(root, "id", "default");
    }

    public String name() {
        return string(root, "name", "Default");
    }

    public boolean enabled(String feature) {
        return flag(feature, "enabled");
    }

    /** A boolean option of a feature section, e.g. flag("cps", "showRight"). */
    public boolean flag(String feature, String option) {
        JsonElement value = get(feature, option);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
            return value.getAsBoolean();
        }
        JsonElement fallback = get(DEFAULTS, feature, option);
        return fallback != null && fallback.getAsBoolean();
    }

    public void setFlag(String feature, String option, boolean value) {
        sectionFor(feature).addProperty(option, value);
        version++;
    }

    public int version() {
        return version;
    }

    /** A boolean option, or {@code fallback} when the profile does not set it. */
    public boolean flag(String feature, String option, boolean fallback) {
        JsonElement value = get(feature, option);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
            return value.getAsBoolean();
        }
        JsonElement d = get(DEFAULTS, feature, option);
        return d != null ? d.getAsBoolean() : fallback;
    }

    public float number(String feature, String option, float fallback) {
        JsonElement value = get(feature, option);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            return value.getAsFloat();
        }
        return fallback;
    }

    public String text(String feature, String option, String fallback) {
        JsonElement value = get(feature, option);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            return value.getAsString();
        }
        return fallback;
    }

    public boolean has(String feature, String option) {
        return get(feature, option) != null;
    }

    public void setNumber(String feature, String option, float value) {
        sectionFor(feature).addProperty(option, Math.round(value * 1000f) / 1000f);
        version++;
    }

    public void setText(String feature, String option, String value) {
        sectionFor(feature).addProperty(option, value);
        version++;
    }

    /** Back to the default value. */
    public void remove(String feature, String option) {
        JsonElement section = root.get(feature);
        if (section != null && section.isJsonObject() && section.getAsJsonObject().remove(option) != null) {
            version++;
        }
    }

    /** ARGB color stored as "RRGGBB" or "AARRGGBB" hex. */
    public int color(String feature, String option, int fallback) {
        String hex = text(feature, option, null);
        if (hex == null) {
            return fallback;
        }
        try {
            long v = Long.parseLong(hex.startsWith("#") ? hex.substring(1) : hex, 16);
            return hex.length() <= 7 ? 0xFF000000 | (int) v : (int) v;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public void setColor(String feature, String option, int argb) {
        setText(feature, option, String.format("%08X", argb));
    }

    public String keyName(String name) {
        String value = string(root.has("keys") && root.get("keys").isJsonObject() ? root.getAsJsonObject("keys") : null, name, null);
        if (value == null) {
            JsonElement fallback = DEFAULTS.getAsJsonObject("keys").get(name);
            value = fallback != null ? fallback.getAsString() : "NONE";
        }
        return value;
    }

    public void setKey(String name, String value) {
        sectionFor("keys").addProperty(name, value);
        version++;
    }

    /** Position of a HUD element as a percentage of the scaled screen; axis is "x" or "y". */
    public float position(String feature, String axis) {
        JsonElement value = get(feature, axis);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            return clampPercent(value.getAsFloat());
        }
        JsonElement fallback = get(DEFAULTS, feature, axis);
        return fallback != null ? fallback.getAsFloat() : 0f;
    }

    public void setPosition(String feature, float x, float y) {
        JsonObject section = sectionFor(feature);
        section.addProperty("x", round2(clampPercent(x)));
        section.addProperty("y", round2(clampPercent(y)));
        version++;
    }

    public int hudColor() {
        String hex = string(root.has("hud") && root.get("hud").isJsonObject() ? root.getAsJsonObject("hud") : null, "color", "FFFFFF");
        try {
            return Integer.parseInt(hex.startsWith("#") ? hex.substring(1) : hex, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return 0xFFFFFF;
        }
    }

    public boolean hudShadow() {
        return flag("hud", "shadow");
    }

    /** LWJGL key code for a key setting, or 0 when unbound or unknown. */
    public int key(String name) {
        String value = keyName(name);
        if (value.equalsIgnoreCase("NONE")) {
            return 0;
        }
        return Keyboard.getKeyIndex(value.toUpperCase());
    }

    public void save() {
        Writer writer = null;
        try {
            File dir = file.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
                throw new IllegalStateException("could not create " + dir);
            }
            File tmp = new File(file.getPath() + ".tmp");
            writer = new OutputStreamWriter(new FileOutputStream(tmp), UTF8);
            GSON.toJson(root, writer);
            writer.close();
            writer = null;
            if (file.exists() && !file.delete()) {
                throw new IllegalStateException("could not replace " + file);
            }
            if (!tmp.renameTo(file)) {
                throw new IllegalStateException("could not rename " + tmp);
            }
        } catch (Exception e) {
            LeanClient.LOG.warn("Could not save {}", file, e);
        } finally {
            closeQuietly(writer);
        }
    }

    private JsonObject sectionFor(String feature) {
        JsonElement existing = root.get(feature);
        if (existing != null && existing.isJsonObject()) {
            return existing.getAsJsonObject();
        }
        JsonObject created = new JsonObject();
        root.add(feature, created);
        return created;
    }

    private JsonElement get(String feature, String option) {
        return get(root, feature, option);
    }

    private static JsonElement get(JsonObject from, String feature, String option) {
        JsonElement section = from.get(feature);
        if (section == null || !section.isJsonObject()) {
            return null;
        }
        return section.getAsJsonObject().get(option);
    }

    private static String string(JsonObject from, String key, String fallback) {
        if (from == null) {
            return fallback;
        }
        JsonElement value = from.get(key);
        if (value instanceof JsonPrimitive && ((JsonPrimitive) value).isString()) {
            return value.getAsString();
        }
        return fallback;
    }

    private static float clampPercent(float value) {
        return Math.max(0f, Math.min(100f, value));
    }

    private static float round2(float value) {
        return Math.round(value * 100f) / 100f;
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {
                // nothing useful to do
            }
        }
    }
}
