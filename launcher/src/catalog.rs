//! Every mod the client has (`client/.../mod/Mods.java`), for the Profiles page: name, category,
//! description, whether it is a HUD element, its on/off default (as `Profile.defaults()` in the
//! client), its on/off options and its keys. Sliders, colors and choices are left to the in-game
//! menu. A test checks this list against the client's source.

use crate::profile::Profile;
use serde_json::Value;

pub const CATEGORIES: [&str; 6] = ["HUD", "PvP", "Visual", "World", "Chat", "Sketchy"];

pub struct Mod {
    pub id: &'static str,
    pub name: &'static str,
    pub desc: &'static str,
    pub cat: &'static str,
    /// HUD element with its default position (percent of the screen).
    pub hud: Option<(f64, f64)>,
    /// On unless the profile says otherwise.
    pub on: bool,
    /// Icon path on a 24 x 24 grid.
    pub icon: &'static str,
    pub toggles: &'static [Toggle],
    pub keys: &'static [Key],
    /// It also has sliders, colors or choices (set in game).
    pub more: bool,
}

pub struct Toggle {
    pub key: &'static str,
    pub label: &'static str,
    pub def: bool,
    /// Only does something while this other toggle is on.
    pub needs: Option<&'static str>,
}

pub struct Key {
    /// Entry in the profile's `keys` section.
    pub key: &'static str,
    pub label: &'static str,
    pub def: &'static str,
}

const fn t(key: &'static str, label: &'static str, def: bool) -> Toggle {
    Toggle { key, label, def, needs: None }
}
const fn tn(key: &'static str, label: &'static str, def: bool, needs: &'static str) -> Toggle {
    Toggle { key, label, def, needs: Some(needs) }
}

/// Icon paths (24 x 24, stroked).
pub mod ico {
    pub const SPRINT: &str = "M13 2 4 14h7l-1 8 9-12h-7l1-8Z";
    pub const MOUSE: &str = "M12 3a6 6 0 0 1 6 6v6a6 6 0 0 1-12 0V9a6 6 0 0 1 6-6Z M12 3v6";
    pub const COMPASS: &str = "M12 3a9 9 0 1 1 0 18a9 9 0 1 1 0-18Z M15.5 8.5l-2 5-5 2 2-5 5-2Z";
    pub const FLASK: &str = "M9 3h6 M10 3v5.5L5.5 17a2.5 2.5 0 0 0 2.2 3.7h8.6a2.5 2.5 0 0 0 2.2-3.7L14 8.5V3 M7.5 14h9";
    pub const KEYS: &str = "M9 4h6v6H9Z M3 12h6v6H3Z M9 12h6v6H9Z M15 12h6v6h-6Z";
    pub const SHIELD: &str = "M12 3l8 3v6c0 4.5-3.4 8.2-8 9-4.6-.8-8-4.5-8-9V6l8-3Z";
    pub const DROP: &str = "M12 3c3 4 6 7 6 11a6 6 0 0 1-12 0c0-4 3-7 6-11Z";
    pub const GAUGE: &str = "M4 17a8 8 0 1 1 16 0 M12 17l4-5";
    pub const SIGNAL: &str = "M5 19v-3 M10 19v-7 M15 19V8 M20 19V4";
    pub const COMBO: &str = "M6 13l6-6 6 6 M6 19l6-6 6 6";
    pub const RULER: &str = "M3 17 17 3l4 4L7 21l-4-4Z M7 13l2 2 M10 10l2 2 M13 7l2 2";
    pub const NAV: &str = "M12 2l7 19-7-4-7 4 7-19Z";
    pub const CLOCK: &str = "M12 3a9 9 0 1 1 0 18a9 9 0 1 1 0-18Z M12 7v5l3 2";
    pub const SERVER: &str = "M4 4h16v6H4Z M4 14h16v6H4Z M8 7h.01 M8 17h.01";
    pub const APPLE: &str = "M12 7c-2-3-7-2-7 3 0 5 3 10 5 10 1 0 1.3-.6 2-.6s1 .6 2 .6c2 0 5-5 5-10 0-5-5-6-7-3Z M12 7c0-2 1-4 3-4";
    pub const PIN: &str = "M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21Z M12 7a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0-5Z";
    pub const SWORD: &str = "M20 4 9 15 M15 4h5v5 M7 13l4 4 M4 20l3.5-3.5";
    pub const HEART: &str = "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10Z";
    pub const CROSS: &str = "M12 3v6 M12 15v6 M3 12h6 M15 12h6";
    pub const CUBE: &str = "M12 2.5l8.5 4.75v9.5L12 21.5l-8.5-4.75v-9.5L12 2.5Z M3.5 7.25 12 12l8.5-4.75 M12 12v9.5";
    pub const CAMERA: &str = "M4 7h4l2-2h4l2 2h4v12H4Z M12 10a3 3 0 1 1 0 6a3 3 0 1 1 0-6Z";
    pub const TAG: &str = "M3 12V4h8l10 10-8 8-10-10Z M7.5 7.5h.01";
    pub const SPARK: &str = "M12 3v4 M12 17v4 M3 12h4 M17 12h4 M6 6l2 2 M16 16l2 2 M18 6l-2 2 M8 16l-2 2";
    pub const SUN: &str = "M12 8a4 4 0 1 1 0 8a4 4 0 1 1 0-8Z M12 2v2 M12 20v2 M2 12h2 M20 12h2 M4.9 4.9l1.4 1.4 M17.7 17.7l1.4 1.4 M19.1 4.9l-1.4 1.4 M6.3 17.7l-1.4 1.4";
    pub const BLOCK: &str = "M5 5h14v14H5Z M9 9h6v6H9Z";
    pub const GLASS: &str = "M4 4h16v16H4Z M12 4v16 M4 12h16";
    pub const WIND: &str = "M3 8h11 M3 12h16 M3 16h9";
    pub const MOON: &str = "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5Z";
    pub const FALL: &str = "M8 3h8v8H8Z M5 21h14 M12 14v4";
    pub const ZOOM: &str = "M10.5 4a6.5 6.5 0 1 1 0 13a6.5 6.5 0 1 1 0-13Z M15.5 15.5 20 20";
    pub const EYE: &str = "M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Z M12 9a3 3 0 1 1 0 6a3 3 0 1 1 0-6Z";
    pub const CHAT: &str = "M4 5h16v11H9l-5 4V5Z M8 9h8 M8 12h5";
    pub const CHIP: &str = "M6 6h12v12H6Z M9 2v4 M15 2v4 M9 18v4 M15 18v4 M2 9h4 M2 15h4 M18 9h4 M18 15h4";
    pub const LAYERS: &str = "M12 3 21 8 12 13 3 8Z M3 13l9 5 9-5";
    pub const LIST: &str = "M4 5h16v14H4Z M8 9h8 M8 13h8";
    pub const TIMER: &str = "M12 8a6.5 6.5 0 1 1 0 13a6.5 6.5 0 1 1 0-13Z M12 11v3.5 M10 3h4 M12 3v5";
    pub const HOURGLASS: &str = "M7 3h10 M7 21h10 M8 3c0 5 8 5 8 9s-8 4-8 9 M16 3c0 5-8 5-8 9s8 4 8 9";
    pub const USERS: &str = "M9 11a3.5 3.5 0 1 1 0-7a3.5 3.5 0 1 1 0 7Z M2.5 20c.8-3.2 3.3-5 6.5-5s5.7 1.8 6.5 5 M16 4.5a3.5 3.5 0 0 1 0 6.5 M18 15c1.8.6 3 2.4 3.5 5";
    pub const CLOUD: &str = "M7 18h10a4 4 0 0 0 0-8 6 6 0 0 0-11.5 1.5A3.3 3.3 0 0 0 7 18Z";
    pub const BOMB: &str = "M12 9a6 6 0 1 1 0 12a6 6 0 1 1 0-12Z M12 9V6 M12 6c0-2 2-3 4-2";
    pub const SQUARE: &str = "M5 5h14v14H5Z";
    pub const MAP: &str = "M3 6l6-3 6 3 6-3v15l-6 3-6-3-6 3Z M9 3v15 M15 6v15";
    pub const BADGE: &str = "M6 6h12v12H6Z M6 10h12 M10 6v12";
    pub const BLUR: &str = "M4 7h16 M4 12h16 M4 17h16 M7 4v16";
    pub const DRUMSTICK: &str = "M15 4a5 5 0 0 1 3 9l-5 5-6-6 5-5a5 5 0 0 1 3-3Z M7 12l-3 3a2 2 0 0 0 3 3l3-3";
    // Launcher UI.
    pub const STAR: &str = "M12 3l2.6 5.6 6 .7-4.5 4.1 1.2 6L12 16.4l-5.3 3 1.2-6-4.5-4.1 6-.7L12 3Z";
    pub const PALETTE: &str = "M12 3a9 9 0 1 0 0 18c1.1 0 1.5-.8 1.5-1.6 0-1-.8-1.4-.8-2.4 0-1 .8-1.6 1.8-1.6H17a4 4 0 0 0 4-4c0-4.7-4-8.4-9-8.4Z M7.5 11h.01 M10 7.5h.01 M14.5 7.5h.01";
    pub const CYCLE: &str = "M20 12a8 8 0 1 1-2.3-5.7 M20 4v4h-4";
    pub const SEARCH: &str = "M10.5 4a6.5 6.5 0 1 1 0 13a6.5 6.5 0 1 1 0-13Z M15.5 15.5 20 20";
    pub const LAYOUT: &str = "M4 4h16v16H4Z M4 9h16 M9 9v11";
    pub const PENCIL: &str = "M4 20h4L19 9l-4-4L4 16v4Z M13.5 6.5l4 4";
    pub const COPY: &str = "M8 8h12v12H8Z M16 8V4H4v12h4";
    pub const EXPORT: &str = "M12 15V3 M7 8l5-5 5 5 M5 21h14";
    pub const TRASH: &str = "M4 7h16 M9 7V4h6v3 M6 7l1 13h10l1-13";
    pub const UNDO: &str = "M9 14 4 9l5-5 M4 9h11a5 5 0 0 1 0 10h-3";
    pub const REDO: &str = "M15 14l5-5-5-5 M20 9H9a5 5 0 0 0 0 10h3";
    pub const MAGNET: &str = "M6 3v8a6 6 0 0 0 12 0V3 M6 7h4 M14 7h4";
    pub const GRID: &str = "M4 4h16v16H4Z M4 12h16 M12 4v16";
    pub const RESET: &str = "M4 12a8 8 0 1 0 2.3-5.7 M4 4v4h4";
    pub const PLUS: &str = "M12 5v14 M5 12h14";
    pub const USER: &str = "M12 4a4 4 0 1 1 0 8a4 4 0 1 1 0-8Z M4 21c1.5-4 4.5-6 8-6s6.5 2 8 6";
}

pub static MODS: &[Mod] = &[
    // The first set (positions and on/off as Profile.defaults()).
    Mod { id: "toggleSprint", name: "Toggle Sprint", desc: "Tap sprint once to keep sprinting.", cat: "PvP", hud: Some((0.5, 1.0)), on: true, icon: ico::SPRINT, toggles: &[t("showStatus", "Show status", true)], keys: &[], more: true },
    Mod { id: "cps", name: "CPS", desc: "Clicks per second.", cat: "HUD", hud: Some((0.5, 5.0)), on: true, icon: ico::MOUSE, toggles: &[t("showRight", "Right clicks", true)], keys: &[], more: true },
    Mod { id: "coords", name: "Coordinates", desc: "Where you are and where you face.", cat: "HUD", hud: Some((0.5, 9.5)), on: true, icon: ico::COMPASS, toggles: &[t("showDirection", "Direction", true), tn("showAxis", "Axis (+X / -Z)", false, "showDirection"), t("showBiome", "Biome", false)], keys: &[], more: true },
    Mod { id: "potCounter", name: "Pot Counter", desc: "Instant Health splash potions left.", cat: "HUD", hud: Some((0.5, 18.0)), on: true, icon: ico::FLASK, toggles: &[], keys: &[], more: true },
    Mod { id: "itemCounter", name: "Item Counter", desc: "Gapples, pearls and debuff pots left.", cat: "HUD", hud: Some((0.5, 22.5)), on: false, icon: ico::APPLE, toggles: &[t("gapples", "Golden apples", true), t("pearls", "Ender pearls", true), t("debuffs", "Debuff potions", true), t("hideZero", "Hide when none", false)], keys: &[], more: true },
    Mod { id: "armorStatus", name: "Armor Status", desc: "Armor and held item durability.", cat: "HUD", hud: Some((100.0, 60.0)), on: true, icon: ico::SHIELD, toggles: &[t("showDurability", "Durability", true), t("showHeldItem", "Held item", true), t("durabilityColors", "Color by durability", true)], keys: &[], more: true },
    Mod { id: "potionEffects", name: "Potion Effects", desc: "Active effects and time left.", cat: "HUD", hud: Some((100.0, 12.0)), on: true, icon: ico::DROP, toggles: &[t("showIcon", "Icons", false), t("showName", "Name", true), t("showLevel", "Level", true), t("showDuration", "Time left", true), t("effectColors", "Effect colors", false), t("blink", "Blink under 10s", true)], keys: &[], more: false },
    Mod { id: "keystrokes", name: "Keystrokes", desc: "WASD, mouse and jump, lit while held.", cat: "HUD", hud: Some((0.5, 37.0)), on: false, icon: ico::KEYS, toggles: &[t("showMouse", "Mouse buttons", true), tn("showCps", "CPS on buttons", false, "showMouse"), t("showSpace", "Spacebar", true)], keys: &[], more: true },
    Mod { id: "fps", name: "FPS", desc: "Frames per second.", cat: "HUD", hud: Some((100.0, 1.0)), on: false, icon: ico::GAUGE, toggles: &[], keys: &[], more: true },
    Mod { id: "ping", name: "Ping", desc: "Your latency to the server.", cat: "HUD", hud: Some((100.0, 5.0)), on: false, icon: ico::SIGNAL, toggles: &[t("colorByPing", "Color by ping", false)], keys: &[], more: true },
    Mod { id: "zoom", name: "Zoom", desc: "Hold to zoom, scroll to zoom further.", cat: "Visual", hud: None, on: true, icon: ico::ZOOM, toggles: &[t("smooth", "Smooth camera", true), t("scroll", "Scroll to zoom", true)], keys: &[Key { key: "zoom", label: "Key", def: "C" }], more: true },
    Mod { id: "fullbright", name: "Fullbright", desc: "See in the dark; free on FPS.", cat: "Visual", hud: None, on: false, icon: ico::SUN, toggles: &[], keys: &[], more: false },
    Mod { id: "waypoints", name: "Waypoints", desc: "Marks you can see through walls.", cat: "World", hud: None, on: true, icon: ico::PIN, toggles: &[t("showDistance", "Distance", true)], keys: &[Key { key: "addWaypoint", label: "Add key", def: "B" }, Key { key: "waypointMenu", label: "List key", def: "M" }], more: false },
    // Added later: all off by default, except Lean Badge.
    Mod { id: "compass", name: "Direction HUD", desc: "A compass strip that follows where you look.", cat: "HUD", hud: Some((36.0, 1.0)), on: false, icon: ico::NAV, toggles: &[t("showDegrees", "Degrees", true)], keys: &[], more: true },
    Mod { id: "saturation", name: "Saturation", desc: "Hidden hunger: food left before your bar drops.", cat: "HUD", hud: Some((22.0, 26.0)), on: false, icon: ico::DRUMSTICK, toggles: &[], keys: &[], more: true },
    Mod { id: "clock", name: "Clock", desc: "The time on your computer.", cat: "HUD", hud: Some((22.0, 30.0)), on: false, icon: ico::CLOCK, toggles: &[t("seconds", "Seconds", false)], keys: &[], more: true },
    Mod { id: "memory", name: "Memory", desc: "How much memory the game is using.", cat: "HUD", hud: Some((22.0, 34.0)), on: false, icon: ico::CHIP, toggles: &[], keys: &[], more: true },
    Mod { id: "serverAddress", name: "Server Address", desc: "The server you are playing on.", cat: "HUD", hud: Some((22.0, 38.0)), on: false, icon: ico::SERVER, toggles: &[], keys: &[], more: false },
    Mod { id: "playtime", name: "Playtime", desc: "Time since you joined this server.", cat: "HUD", hud: Some((22.0, 42.0)), on: false, icon: ico::HOURGLASS, toggles: &[], keys: &[], more: true },
    Mod { id: "stopwatch", name: "Stopwatch", desc: "Press its key to start, stop, then reset.", cat: "HUD", hud: Some((22.0, 46.0)), on: false, icon: ico::TIMER, toggles: &[], keys: &[Key { key: "stopwatch", label: "Key", def: "NONE" }], more: true },
    Mod { id: "packDisplay", name: "Pack Display", desc: "The resource pack you are using.", cat: "HUD", hud: Some((22.0, 50.0)), on: false, icon: ico::LAYERS, toggles: &[t("showAll", "All packs", false)], keys: &[], more: false },
    Mod { id: "scoreboard", name: "Scoreboard", desc: "Move and scale the sidebar; hide the red numbers.", cat: "HUD", hud: Some((100.0, 38.0)), on: false, icon: ico::LIST, toggles: &[t("hideNumbers", "Hide numbers", true)], keys: &[], more: true },
    Mod { id: "cooldowns", name: "Cooldowns", desc: "Pearl and golden apple timers, from when you use one.", cat: "PvP", hud: Some((22.0, 18.0)), on: false, icon: ico::HOURGLASS, toggles: &[], keys: &[], more: true },
    Mod { id: "combo", name: "Combo Counter", desc: "Hits in a row without getting hit.", cat: "PvP", hud: Some((22.0, 10.0)), on: false, icon: ico::COMBO, toggles: &[t("hideZero", "Hide at 0", false)], keys: &[], more: true },
    Mod { id: "reach", name: "Reach Display", desc: "How far away your last hit landed.", cat: "PvP", hud: Some((22.0, 14.0)), on: false, icon: ico::RULER, toggles: &[t("hideIdle", "Hide when not fighting", false)], keys: &[], more: true },
    Mod { id: "hitColor", name: "Hit Color", desc: "Recolor the red flash on players you hit.", cat: "PvP", hud: None, on: false, icon: ico::SWORD, toggles: &[], keys: &[], more: true },
    Mod { id: "crosshair", name: "Crosshair", desc: "Your own crosshair shape, size and color.", cat: "PvP", hud: None, on: false, icon: ico::CROSS, toggles: &[t("dot", "Center dot", false), t("outline", "Outline", true)], keys: &[], more: true },
    Mod { id: "hurtCam", name: "Hurt Cam", desc: "Less or no screen shake when you take damage.", cat: "PvP", hud: None, on: false, icon: ico::CAMERA, toggles: &[], keys: &[], more: true },
    Mod { id: "freelook", name: "Freelook", desc: "Look around without turning. Some servers ban it.", cat: "PvP", hud: None, on: false, icon: ico::EYE, toggles: &[], keys: &[Key { key: "freelook", label: "Key", def: "LMENU" }], more: true },
    Mod { id: "teamView", name: "Team View", desc: "A marker over teammates: same team or a green name.", cat: "PvP", hud: None, on: false, icon: ico::USERS, toggles: &[t("throughWalls", "Through walls", true), t("greenNames", "Green names count", true)], keys: &[], more: true },
    Mod { id: "blockOutline", name: "Block Outline", desc: "Color and width of the box on the block you aim at.", cat: "Visual", hud: None, on: false, icon: ico::BLOCK, toggles: &[t("fill", "Fill", false)], keys: &[], more: true },
    Mod { id: "nametags", name: "Nametags", desc: "Name tag background and shadow; your own in F5.", cat: "Visual", hud: None, on: false, icon: ico::TAG, toggles: &[t("showOwn", "Your own in F5", true), t("shadow", "Text shadow", false)], keys: &[], more: true },
    Mod { id: "glint", name: "Glint Colorizer", desc: "Color of the enchantment shine.", cat: "Visual", hud: None, on: false, icon: ico::SPARK, toggles: &[], keys: &[], more: true },
    Mod { id: "shinyPots", name: "Shiny Pots", desc: "Potions shine in their own color.", cat: "Visual", hud: None, on: false, icon: ico::FLASK, toggles: &[], keys: &[], more: false },
    Mod { id: "leanBadge", name: "Lean Badge", desc: "The Lean icon by other Lean players' names. On by default.", cat: "Visual", hud: None, on: true, icon: ico::BADGE, toggles: &[t("showMine", "Show mine to others", true), t("tabList", "In the tab list", true)], keys: &[], more: false },
    Mod { id: "lunarBadge", name: "Lunar Badge", desc: "A moon by players who have used Lunar Client. Off by default.", cat: "Visual", hud: None, on: false, icon: ico::MOON, toggles: &[t("tabList", "In the tab list", true)], keys: &[], more: false },
    Mod { id: "motionBlur", name: "Motion Blur", desc: "Blur when you turn. Costs some FPS.", cat: "Visual", hud: None, on: false, icon: ico::WIND, toggles: &[], keys: &[], more: true },
    Mod { id: "menuBlur", name: "Menu Blur", desc: "Blur the world behind menus.", cat: "Visual", hud: None, on: false, icon: ico::BLUR, toggles: &[], keys: &[], more: false },
    Mod { id: "particles", name: "Particle Changer", desc: "Fewer particles for FPS, or more crit particles.", cat: "World", hud: None, on: false, icon: ico::SPARK, toggles: &[], keys: &[], more: true },
    Mod { id: "weather", name: "Weather Changer", desc: "Your own weather, on your screen only.", cat: "World", hud: None, on: false, icon: ico::CLOUD, toggles: &[], keys: &[], more: true },
    Mod { id: "time", name: "Time Changer", desc: "Your own time of day, on your screen only.", cat: "World", hud: None, on: false, icon: ico::MOON, toggles: &[], keys: &[], more: true },
    Mod { id: "tntTimer", name: "TNT Countdown", desc: "Seconds left over lit TNT.", cat: "World", hud: None, on: false, icon: ico::BOMB, toggles: &[], keys: &[], more: false },
    Mod { id: "itemPhysics", name: "Item Physics", desc: "Dropped items lie still on the ground.", cat: "World", hud: None, on: false, icon: ico::FALL, toggles: &[], keys: &[], more: false },
    Mod { id: "items2d", name: "2D Items", desc: "Dropped items drawn flat. Saves FPS.", cat: "World", hud: None, on: false, icon: ico::SQUARE, toggles: &[], keys: &[], more: false },
    Mod { id: "chat", name: "Chat", desc: "Longer history, timestamps, stacked repeats, filters.", cat: "Chat", hud: None, on: false, icon: ico::CHAT, toggles: &[t("timestamps", "Timestamps", true), t("compact", "Stack repeats", true)], keys: &[], more: true },
    Mod { id: "hitboxes", name: "Hitboxes", desc: "Boxes around players. Some servers flag this.", cat: "Sketchy", hud: None, on: false, icon: ico::CUBE, toggles: &[t("playersOnly", "Players only", true), t("lookLine", "Where they look", true)], keys: &[], more: true },
    Mod { id: "chunkBorders", name: "Chunk Borders", desc: "Lines on chunk edges. Some servers flag this.", cat: "Sketchy", hud: None, on: false, icon: ico::GLASS, toggles: &[], keys: &[], more: false },
    Mod { id: "healthBars", name: "Enemy Health", desc: "Health over players. Many servers ban this.", cat: "Sketchy", hud: None, on: false, icon: ico::HEART, toggles: &[], keys: &[], more: true },
    Mod { id: "minimap", name: "Minimap", desc: "Map with player and mob dots. Radar is banned on many servers.", cat: "Sketchy", hud: Some((100.0, 1.0)), on: false, icon: ico::MAP, toggles: &[t("rotate", "Turn with you", true), t("players", "Player dots", true), t("mobs", "Mob dots", false)], keys: &[], more: true },
];

pub fn find(id: &str) -> Option<&'static Mod> {
    MODS.iter().find(|m| m.id == id)
}

/// The profile as JSON, for reading the sections the launcher has no typed field for.
pub fn to_value(p: &Profile) -> Value {
    serde_json::to_value(p).unwrap_or(Value::Null)
}

/// Changes the profile through its JSON form. Returns whether anything changed.
pub fn edit(p: &mut Profile, f: impl FnOnce(&mut Value)) -> bool {
    let mut v = to_value(p);
    let before = v.clone();
    f(&mut v);
    if v == before {
        return false;
    }
    match serde_json::from_value::<Profile>(v) {
        Ok(next) => {
            *p = next;
            true
        }
        Err(_) => false,
    }
}

/// Sets `section.key` (creating the section).
pub fn set(v: &mut Value, section: &str, key: &str, value: Value) {
    if !v[section].is_object() {
        v[section] = Value::Object(Default::default());
    }
    v[section][key] = value;
}

impl Mod {
    pub fn enabled(&self, v: &Value) -> bool {
        v[self.id]["enabled"].as_bool().unwrap_or(self.on)
    }
    pub fn flag(&self, v: &Value, key: &str, def: bool) -> bool {
        v[self.id][key].as_bool().unwrap_or(def)
    }
    pub fn key_of(&self, v: &Value, k: &Key) -> String {
        v["keys"][k.key].as_str().unwrap_or(k.def).to_string()
    }
}

/// How many mods are on.
pub fn on_count(v: &Value) -> usize {
    MODS.iter().filter(|m| m.enabled(v)).count()
}

#[cfg(test)]
mod tests {
    use super::*;

    /// The ids and categories here match the client's Mods.java.
    #[test]
    fn matches_client_mods() {
        let path = concat!(env!("CARGO_MANIFEST_DIR"), "/../client/src/main/java/lean/client/mod/Mods.java");
        let Ok(src) = std::fs::read_to_string(path) else { return };
        let mut ids = Vec::new();
        for line in src.lines() {
            let l = line.trim();
            let (cat, rest) = if let Some(r) = l.strip_prefix("hudMod(mods, hud, ") {
                ("HUD", r)
            } else if let Some(r) = l.strip_prefix("hudModIn(mods, hud, ") {
                let (c, r) = r.split_once(", ").unwrap();
                (if c == "Mod.SKETCHY" { "Sketchy" } else { c.trim_matches('"') }, r)
            } else if let Some(r) = l.strip_prefix("plain(mods, ").or_else(|| l.strip_prefix("mods.add(new Mod(")) {
                // id, name, description, then the category.
                let parts: Vec<&str> = r.split('"').collect();
                if !r.starts_with('"') || parts.len() < 7 {
                    continue; // the helper's own body, not a mod
                }
                let cat = if l.contains("Mod.SKETCHY") { "Sketchy" } else { parts.get(7).copied().unwrap_or("") };
                ids.push((parts[1].to_string(), cat.to_string()));
                continue;
            } else {
                continue;
            };
            let Some(id) = rest.strip_prefix('"').and_then(|r| r.split('"').next()) else { continue };
            ids.push((id.to_string(), cat.to_string()));
        }
        assert!(ids.len() > 40, "parsed only {} mods", ids.len());
        for (id, cat) in &ids {
            let m = find(id).unwrap_or_else(|| panic!("{id} is in Mods.java but not in the launcher catalog"));
            assert_eq!(m.cat, cat, "category of {id}");
            assert!(CATEGORIES.contains(&m.cat));
        }
        let missing: Vec<&str> = MODS.iter().map(|m| m.id).filter(|id| !ids.iter().any(|(i, _)| i == id)).collect();
        assert!(missing.is_empty(), "in the launcher catalog but not in Mods.java: {missing:?}");
    }

    #[test]
    fn icons_parse() {
        for m in MODS {
            assert!(!crate::theme::icons::flatten(m.icon).is_empty(), "{}", m.id);
        }
    }

    #[test]
    fn defaults_count_like_the_profile() {
        // As Profile.defaults() in the client: the first five, Armor Status, Potion Effects,
        // Zoom, Waypoints and Lean Badge.
        assert_eq!(on_count(&to_value(&Profile::default())), 9);
    }
}
