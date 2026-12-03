package lean.client.mod;

import lean.client.feature.ToggleSprint;
import lean.client.hud.HudElement;
import lean.client.mod.Option.Choice;
import lean.client.mod.Option.Color;
import lean.client.mod.Option.Key;
import lean.client.mod.Option.Slider;
import lean.client.mod.Option.Text;
import lean.client.mod.Option.Toggle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Every mod the menu lists, with its options. Defaults match Profile.defaults() and the launcher. */
public final class Mods {
    private Mods() {
    }

    private static final String[] LABEL = {"before", "after", "none"};

    private static Choice label(String name, String value, String def) {
        return new Choice("label", "Label", def, LABEL, new String[] {name + ": " + value, value + " " + name, value});
    }

    public static List<Mod> build(List<HudElement> hud) {
        List<Mod> mods = new ArrayList<Mod>();
        hudModIn(mods, hud, "PvP", "toggleSprint", "Toggle Sprint", "Tap sprint once to keep sprinting.",
            new Toggle("showStatus", "Show status", true),
            new Text("statusText", "Status text", ToggleSprint.STATUS, 32).onlyWith("showStatus"));
        hudMod(mods, hud, "cps", "CPS", "Clicks per second.",
            new Toggle("showRight", "Right clicks", true),
            label("CPS", "9", "after"),
            new Text("separator", "Separator", "|", 3).onlyWith("showRight"));
        hudMod(mods, hud, "coords", "Coordinates", "Where you are and where you face.",
            new Choice("layout", "Layout", "inline", new String[] {"inline", "stacked"}, new String[] {"One line", "One per line"}),
            new Slider("decimals", "Decimals", 0f, 0f, 2f, 1f, ""),
            new Toggle("showDirection", "Direction", true),
            new Toggle("showAxis", "Axis (+X / -Z)", false).onlyWith("showDirection"),
            new Toggle("showBiome", "Biome", false));
        hudMod(mods, hud, "potCounter", "Pot Counter", "Instant Health splash potions left.",
            label("Pots", "6", "before"),
            new Slider("lowWarning", "Warn at (0 = off)", 0f, 0f, 20f, 1f, ""),
            new Color("lowColor", "Warning color", 0xFFFF5555, false, false));
        hudMod(mods, hud, "itemCounter", "Item Counter", "Gapples, pearls and debuff pots left.",
            new Toggle("gapples", "Golden apples", true),
            new Toggle("pearls", "Ender pearls", true),
            new Toggle("debuffs", "Debuff potions", true),
            new Toggle("hideZero", "Hide when none", false),
            label("Pearls", "16", "before"));
        hudMod(mods, hud, "armorStatus", "Armor Status", "Armor and held item durability.",
            new Toggle("showDurability", "Durability", true),
            new Choice("format", "Show as", "left", new String[] {"left", "percent", "both"}, new String[] {"Left", "Percent", "Left / max"}).onlyWith("showDurability"),
            new Choice("durabilityPosition", "Text side", "right", new String[] {"right", "left"}, new String[] {"Right", "Left"}),
            new Choice("layout", "Layout", "vertical", new String[] {"vertical", "horizontal"}, new String[] {"Vertical", "Horizontal"}),
            new Toggle("showHeldItem", "Held item", true),
            new Toggle("durabilityColors", "Color by durability", true));
        hudMod(mods, hud, "potionEffects", "Potion Effects", "Active effects and time left.",
            new Toggle("showIcon", "Icons", false),
            new Toggle("showName", "Name", true),
            new Toggle("showLevel", "Level", true),
            new Toggle("showDuration", "Time left", true),
            new Toggle("effectColors", "Effect colors", false),
            new Toggle("blink", "Blink under 10s", true));
        hudMod(mods, hud, "keystrokes", "Keystrokes", "WASD, mouse and jump, lit while held.",
            new Toggle("showMouse", "Mouse buttons", true),
            new Toggle("showCps", "CPS on buttons", false).onlyWith("showMouse"),
            new Toggle("showSpace", "Spacebar", true),
            new Color("pressedColor", "Pressed key", 0xC0FFFFFF, true, false),
            new Color("idleColor", "Idle key", 0x70000000, true, false),
            new Color("pressedTextColor", "Pressed text", 0xFF000000, false, false));
        hudMod(mods, hud, "fps", "FPS", "Frames per second.", label("FPS", "240", "before"));
        hudMod(mods, hud, "ping", "Ping", "Your latency to the server.",
            label("Ping", "42 ms", "before"),
            new Toggle("colorByPing", "Color by ping", false));
        mods.add(new Mod("zoom", "Zoom", "Hold to zoom, scroll to zoom further.", "Visual", null, Arrays.<Option>asList(
            new Key("zoom", "Key", "C"),
            new Slider("factor", "Zoom", 4f, 1.5f, 10f, 0.5f, "x"),
            new Toggle("smooth", "Smooth camera", true),
            new Toggle("scroll", "Scroll to zoom", true)), Collections.<Option>emptyList()));
        mods.add(new Mod("fullbright", "Fullbright", "See in the dark; free on FPS.", "Visual", null, Collections.<Option>emptyList(), Collections.<Option>emptyList()));
        mods.add(new Mod("waypoints", "Waypoints", "Marks you can see through walls.", "World", null, Arrays.<Option>asList(
            new Toggle("showDistance", "Distance", true),
            new Key("addWaypoint", "Add key", "B"),
            new Key("waypointMenu", "List key", "M")), Collections.<Option>emptyList()));
        added(mods, hud);
        return Collections.unmodifiableList(mods);
    }

    /** The mods added after the first set. Every one is off until turned on, except Lean Badge. */
    private static void added(List<Mod> mods, List<HudElement> hud) {
        // HUD
        hudMod(mods, hud, "compass", "Direction HUD", "A compass strip that follows where you look.",
            new Slider("width", "Width", 140f, 80f, 240f, 10f, " px"),
            new Toggle("showDegrees", "Degrees", true));
        hudMod(mods, hud, "saturation", "Saturation", "Hidden hunger: food left before your bar drops.",
            label("Saturation", "7.2", "before"));
        hudMod(mods, hud, "clock", "Clock", "The time on your computer.",
            new Choice("format", "Format", "12h", new String[] {"12h", "24h"}, new String[] {"12-hour", "24-hour"}),
            new Toggle("seconds", "Seconds", false));
        hudMod(mods, hud, "memory", "Memory", "How much memory the game is using.", label("Memory", "38%", "before"));
        hudMod(mods, hud, "serverAddress", "Server Address", "The server you are playing on.");
        hudMod(mods, hud, "playtime", "Playtime", "Time since you joined this server.", label("Playtime", "1h 12m", "before"));
        hudMod(mods, hud, "stopwatch", "Stopwatch", "Press its key to start, stop, then reset.",
            new Key("stopwatch", "Key", "NONE"),
            label("Stopwatch", "1:23.4", "before"));
        hudMod(mods, hud, "packDisplay", "Pack Display", "The resource pack you are using.",
            new Toggle("showAll", "All packs", false));
        hudMod(mods, hud, "scoreboard", "Scoreboard", "Move and scale the sidebar; hide the red numbers.",
            new Toggle("hideNumbers", "Hide numbers", true),
            new Slider("background", "Background", 31f, 0f, 100f, 1f, "%"));

        // PvP
        hudModIn(mods, hud, "PvP", "cooldowns", "Cooldowns", "Pearl and golden apple timers, from when you use one.",
            new Slider("pearl", "Pearl (seconds)", 16f, 0f, 30f, 1f, "s"),
            new Slider("gapple", "Golden apple (seconds)", 0f, 0f, 60f, 1f, "s"),
            new Slider("godApple", "God apple (minutes)", 0f, 0f, 240f, 5f, "m"),
            label("Pearl", "12.4s", "before"));
        hudModIn(mods, hud, "PvP", "combo", "Combo Counter", "Hits in a row without getting hit.",
            label("Combo", "4", "before"),
            new Toggle("hideZero", "Hide at 0", false));
        hudModIn(mods, hud, "PvP", "reach", "Reach Display", "How far away your last hit landed.",
            label("Reach", "2.87", "before"),
            new Toggle("hideIdle", "Hide when not fighting", false));
        plain(mods, "hitColor", "Hit Color", "Recolor the red flash on players you hit.", "PvP",
            new Color("color", "Color", 0x66FF0000, true, false));
        plain(mods, "crosshair", "Crosshair", "Your own crosshair shape, size and color.", "PvP",
            new Choice("style", "Shape", "cross", new String[] {"cross", "t", "dot", "square"}, new String[] {"Cross", "T", "Dot", "Square"}),
            new Color("color", "Color", 0xFFFFFFFF, true, false),
            new Slider("size", "Length", 5f, 1f, 12f, 1f, ""),
            new Slider("gap", "Gap", 2f, 0f, 8f, 1f, ""),
            new Slider("thickness", "Thickness", 1f, 1f, 4f, 1f, ""),
            new Toggle("dot", "Center dot", false),
            new Toggle("outline", "Outline", true));
        plain(mods, "hurtCam", "Hurt Cam", "Less or no screen shake when you take damage.", "PvP",
            new Slider("shake", "Shake", 0f, 0f, 100f, 5f, "%"));
        plain(mods, "freelook", "Freelook", "Look around without turning. Some servers ban it.", "PvP",
            new Key("freelook", "Key", "LMENU"),
            new Choice("mode", "Mode", "hold", new String[] {"hold", "toggle"}, new String[] {"Hold", "Toggle"}));
        plain(mods, "teamView", "Team View", "A marker over teammates: same team or a green name.", "PvP",
            new Color("color", "Color", 0xFF55FF55, false, false),
            new Toggle("throughWalls", "Through walls", true),
            new Toggle("greenNames", "Green names count", true));

        // Visual
        plain(mods, "blockOutline", "Block Outline", "Color and width of the box on the block you aim at.", "Visual",
            new Color("color", "Color", 0x66000000, true, false),
            new Slider("width", "Width", 2f, 1f, 6f, 0.5f, ""),
            new Toggle("fill", "Fill", false),
            new Color("fillColor", "Fill color", 0x22FFFFFF, true, false).onlyWith("fill"));
        plain(mods, "nametags", "Nametags", "Name tag background and shadow; your own in F5.", "Visual",
            new Toggle("showOwn", "Your own in F5", true),
            new Slider("background", "Background", 25f, 0f, 100f, 5f, "%"),
            new Toggle("shadow", "Text shadow", false));
        plain(mods, "glint", "Glint Colorizer", "Color of the enchantment shine.", "Visual",
            new Color("color", "Color", 0xFF8040CC, false, false));
        plain(mods, "shinyPots", "Shiny Pots", "Potions shine in their own color.", "Visual");
        plain(mods, "leanBadge", "Lean Badge", "The Lean icon by other Lean players' names. On by default.", "Visual",
            new Toggle("showMine", "Show mine to others", true),
            new Toggle("tabList", "In the tab list", true));
        plain(mods, "lunarBadge", "Lunar Badge", "A moon by players who have used Lunar Client. Off by default.", "Visual",
            new Toggle("tabList", "In the tab list", true));
        plain(mods, "motionBlur", "Motion Blur", "Blur when you turn. Costs some FPS.", "Visual",
            new Slider("amount", "Strength", 50f, 10f, 90f, 5f, "%"));
        plain(mods, "menuBlur", "Menu Blur", "Blur the world behind menus.", "Visual");

        // World
        plain(mods, "particles", "Particle Changer", "Fewer particles for FPS, or more crit particles.", "World",
            new Slider("amount", "All particles", 100f, 0f, 100f, 5f, "%"),
            new Slider("splash", "Potion particles", 100f, 0f, 100f, 5f, "%"),
            new Slider("crits", "Crits per hit", 1f, 1f, 5f, 1f, "x"));
        plain(mods, "weather", "Weather Changer", "Your own weather, on your screen only.", "World",
            new Choice("mode", "Weather", "clear", new String[] {"clear", "rain", "thunder"}, new String[] {"Clear", "Rain", "Thunder"}));
        plain(mods, "time", "Time Changer", "Your own time of day, on your screen only.", "World",
            new Slider("hour", "Time", 12f, 0f, 23f, 1f, ":00"));
        plain(mods, "tntTimer", "TNT Countdown", "Seconds left over lit TNT.", "World");
        plain(mods, "itemPhysics", "Item Physics", "Dropped items lie still on the ground.", "World");
        plain(mods, "items2d", "2D Items", "Dropped items drawn flat. Saves FPS.", "World");

        // Chat
        plain(mods, "chat", "Chat", "Longer history, timestamps, stacked repeats, filters.", "Chat",
            new Slider("history", "History", 500f, 100f, 1000f, 50f, " lines"),
            new Toggle("timestamps", "Timestamps", true),
            new Choice("timeFormat", "Time format", "24h", new String[] {"24h", "12h"}, new String[] {"24-hour", "12-hour"}).onlyWith("timestamps"),
            new Toggle("compact", "Stack repeats", true),
            new Text("filter", "Hide messages with (a, b, c)", "", 120),
            new Slider("background", "Background", 100f, 0f, 100f, 5f, "%"));

        // Sketchy: things some servers count as an unfair edge.
        plain(mods, "hitboxes", "Hitboxes", "Boxes around players. Some servers flag this.", Mod.SKETCHY,
            new Color("color", "Color", 0xFFFFFFFF, false, false),
            new Toggle("playersOnly", "Players only", true),
            new Toggle("lookLine", "Where they look", true));
        plain(mods, "chunkBorders", "Chunk Borders", "Lines on chunk edges. Some servers flag this.", Mod.SKETCHY);
        plain(mods, "healthBars", "Enemy Health", "Health over players. Many servers ban this.", Mod.SKETCHY,
            new Choice("format", "Show as", "hearts", new String[] {"hearts", "health"}, new String[] {"Hearts", "Health"}));
        hudModIn(mods, hud, Mod.SKETCHY, "minimap", "Minimap", "Map with player and mob dots. Radar is banned on many servers.",
            new Slider("size", "Size", 80f, 48f, 160f, 8f, " px"),
            new Slider("range", "Range", 32f, 16f, 64f, 8f, " blocks"),
            new Toggle("rotate", "Turn with you", true),
            new Toggle("players", "Player dots", true),
            new Toggle("mobs", "Mob dots", false));
    }

    private static void plain(List<Mod> mods, String id, String name, String description, String category, Option... own) {
        mods.add(new Mod(id, name, description, category, null, Arrays.asList(own), Collections.<Option>emptyList()));
    }

    private static void hudMod(List<Mod> mods, List<HudElement> hud, String id, String name, String description, Option... own) {
        hudModIn(mods, hud, "HUD", id, name, description, own);
    }

    private static void hudModIn(List<Mod> mods, List<HudElement> hud, String category, String id, String name, String description, Option... own) {
        HudElement element = null;
        for (HudElement e : hud) {
            if (e.id().equals(id)) {
                element = e;
            }
        }
        List<Option> look = element != null ? element.style().options() : Collections.<Option>emptyList();
        mods.add(new Mod(id, name, description, category, element, Arrays.asList(own), look));
    }
}
