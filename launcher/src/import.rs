//! One-time import of the player's own setup from their Minecraft folder and Lunar Client:
//! game options (sensitivity, keybinds, video, sound, selected packs), OptiFine options, the
//! server list, resource packs (shared with `.minecraft`, not copied), Lunar profiles (as Lean
//! profiles) and Lunar waypoints. It only reads the other installs and runs only when asked;
//! files it replaces in Lean's folder are kept once as `<name>.before-import`.

use crate::paths::{write_json_atomic, Paths};
use crate::profile::{self, Profile};
use anyhow::{bail, Context, Result};
use serde_json::{json, Map, Value};
use std::collections::HashMap;
use std::path::{Path, PathBuf};

pub struct LunarProfile {
    /// The name shown in Lunar.
    pub name: String,
    pub dir: PathBuf,
    /// The profile Lunar uses right now.
    pub active: bool,
}

/// What was found on this PC.
#[derive(Default)]
pub struct Found {
    /// `.minecraft`, when it has options or resource packs.
    pub minecraft: Option<PathBuf>,
    /// Lunar's `settings\game` folder.
    pub lunar: Option<PathBuf>,
    pub profiles: Vec<LunarProfile>,
}

impl Found {
    pub fn locate() -> Self {
        let minecraft = dirs::data_dir().map(|d| d.join(".minecraft"));
        let lunar = dirs::home_dir().map(|h| h.join(".lunarclient").join("settings").join("game"));
        Self::in_dirs(minecraft, lunar)
    }

    pub fn in_dirs(minecraft: Option<PathBuf>, lunar: Option<PathBuf>) -> Self {
        let minecraft = minecraft.filter(|d| d.join("options.txt").is_file() || d.join("resourcepacks").is_dir());
        let lunar = lunar.filter(|d| d.is_dir());
        let profiles = lunar.as_deref().map(lunar_profiles).unwrap_or_default();
        Self { minecraft, lunar, profiles }
    }

    pub fn any(&self) -> bool {
        self.minecraft.is_some() || !self.profiles.is_empty() || self.waypoints_file().is_some()
    }

    pub fn waypoints_file(&self) -> Option<PathBuf> {
        self.lunar.as_ref().map(|d| d.join("waypoints.json")).filter(|p| p.is_file())
    }

    fn minecraft_file(&self, name: &str) -> Option<PathBuf> {
        self.minecraft.as_ref().map(|d| d.join(name)).filter(|p| p.exists())
    }
}

fn lunar_profiles(dir: &Path) -> Vec<LunarProfile> {
    let listed = read_json(&dir.join("profile_manager.json")).and_then(|v| v.as_array().cloned()).unwrap_or_default();
    let mut out = Vec::new();
    for v in listed {
        let Some(folder) = v["name"].as_str() else { continue };
        // The folder name comes from Lunar's file: only a plain child folder is read.
        if folder.is_empty() || folder.contains(['/', '\\', ':']) || folder == "." || folder == ".." {
            continue;
        }
        let pdir = dir.join(folder);
        if !pdir.join("mods.json").is_file() {
            continue;
        }
        let name = v["displayName"].as_str().map(str::trim).filter(|s| !s.is_empty()).unwrap_or(folder).to_string();
        out.push(LunarProfile { name, dir: pdir, active: v["active"].as_bool().unwrap_or(false) });
    }
    out
}

/// What to bring over.
pub struct Choice {
    pub options: bool,
    pub packs: bool,
    pub servers: bool,
    pub waypoints: bool,
    /// One per `Found::profiles`.
    pub profiles: Vec<bool>,
}

impl Choice {
    /// Everything, and of the Lunar profiles only the one in use.
    pub fn defaults(found: &Found) -> Self {
        Self {
            options: found.minecraft_file("options.txt").is_some(),
            packs: found.minecraft_file("resourcepacks").is_some(),
            servers: found.minecraft_file("servers.dat").is_some(),
            waypoints: found.waypoints_file().is_some(),
            profiles: found.profiles.iter().map(|p| p.active).collect(),
        }
    }
}

#[derive(Default)]
pub struct Report {
    pub done: Vec<String>,
    pub problems: Vec<String>,
    /// Imported profiles, saved already (new ones and updated ones).
    pub profiles: Vec<Profile>,
    /// The profile Lunar was using, to select it.
    pub select: Option<String>,
}

impl Report {
    pub fn summary(&self) -> String {
        let mut s = if self.done.is_empty() { "Nothing was imported.".to_string() } else { format!("Imported {}.", join_and(&self.done)) };
        if !self.problems.is_empty() {
            s.push_str(&format!(" Could not import {}.", join_and(&self.problems)));
        }
        s
    }
}

fn step(r: &mut Report, what: &str, res: Result<Option<String>>) {
    match res {
        Ok(Some(done)) => r.done.push(done),
        Ok(None) => {}
        Err(e) => {
            crate::log::warn(format!("import: {what}: {e:#}"));
            r.problems.push(what.to_string());
        }
    }
}

fn join_and(items: &[String]) -> String {
    match items {
        [] => String::new(),
        [a] => a.clone(),
        [rest @ .., last] => format!("{} and {last}", rest.join(", ")),
    }
}

/// Runs the import. `screen` is the monitor size in pixels, used to place Lunar's HUD
/// positions (Lunar stores pixel offsets, Lean stores percentages of the screen).
pub fn run(paths: &Paths, found: &Found, choice: &Choice, existing: &[Profile], screen: [u32; 2]) -> Report {
    let mut r = Report::default();
    let game = paths.game_dir();
    if let Err(e) = std::fs::create_dir_all(&game) {
        r.problems.push(format!("anything ({e})"));
        return r;
    }
    let source_options = found.minecraft_file("options.txt").and_then(|p| std::fs::read(p).ok());
    if choice.options {
        if let Some(src) = &source_options {
            let res = merge_options_file(src, &game.join("options.txt")).map(|_| Some("game settings".to_string()));
            step(&mut r, "game settings", res);
            if !is_modern(&parse_options(src)) {
                if let Some(of) = found.minecraft_file("optionsof.txt") {
                    let res = std::fs::read(of).map_err(Into::into).and_then(|b| merge_options_file(&b, &game.join("optionsof.txt")));
                    step(&mut r, "OptiFine settings", res.map(|_| None));
                }
            }
        }
    }
    if choice.packs {
        if let Some(src) = found.minecraft_file("resourcepacks") {
            step(&mut r, "resource packs", share_packs(&src, &game.join("resourcepacks")));
        }
    }
    if choice.servers {
        if let Some(src) = found.minecraft_file("servers.dat") {
            let res = replace_file(&src, &game.join("servers.dat")).map(|_| Some("servers".to_string()));
            step(&mut r, "servers", res);
        }
    }
    if choice.waypoints {
        if let Some(src) = found.waypoints_file() {
            step(&mut r, "waypoints", import_waypoints(&src, &game.join("lean").join("waypoints.json")));
        }
    }
    let gui_scale = source_options.as_deref().map(parse_options).and_then(|o| value(&o, "guiScale")).and_then(|v| v.parse().ok()).unwrap_or(0);
    let scaled = scaled_screen(screen, gui_scale);
    let mut ids: Vec<String> = existing.iter().map(|p| p.id.clone()).collect();
    let mut count = 0;
    for (lp, _) in found.profiles.iter().zip(&choice.profiles).filter(|(_, on)| **on) {
        let current = existing.iter().find(|p| p.name.eq_ignore_ascii_case(&lp.name));
        let base = match current {
            Some(p) => p.clone(),
            None => {
                let id = profile::unique_id(&profile::slugify(&lp.name), &ids);
                ids.push(id.clone());
                Profile::new(&id, &lp.name)
            }
        };
        let res = read_json(&lp.dir.join("mods.json"))
            .context("mods.json is unreadable")
            .and_then(|mods| apply_lunar_mods(base, &mods, scaled))
            .and_then(|p| profile::save(paths, &p).map(|_| p));
        match res {
            Ok(p) => {
                if lp.active {
                    r.select = Some(p.id.clone());
                }
                r.profiles.push(p);
                count += 1;
            }
            Err(e) => {
                crate::log::warn(format!("import: Lunar profile {}: {e:#}", lp.name));
                r.problems.push(format!("the {} profile", lp.name));
            }
        }
    }
    if count > 0 {
        r.done.push(if count == 1 { "1 Lunar profile".into() } else { format!("{count} Lunar profiles") });
    }
    r
}

// ------------------------------------------------------------ options.txt

/// `key:value` lines as raw bytes: 1.7.10 reads and writes this file in the system code page
/// (pack names keep their `§` codes as single bytes), so nothing here decodes it as UTF-8.
type Options = Vec<(Vec<u8>, Vec<u8>)>;

fn parse_options(bytes: &[u8]) -> Options {
    bytes
        .split(|&b| b == b'\n')
        .filter_map(|line| {
            let line = line.strip_suffix(b"\r").unwrap_or(line);
            let i = line.iter().position(|&b| b == b':')?;
            Some((line[..i].to_vec(), line[i + 1..].to_vec()))
        })
        .collect()
}

fn write_options(options: &Options) -> Vec<u8> {
    let mut out = Vec::new();
    for (k, v) in options {
        out.extend_from_slice(k);
        out.push(b':');
        out.extend_from_slice(v);
        out.push(b'\n');
    }
    out
}

fn value(options: &Options, key: &str) -> Option<String> {
    options.iter().find(|(k, _)| k == key.as_bytes()).map(|(_, v)| String::from_utf8_lossy(v).into_owned())
}

/// Written by Minecraft 1.13 or later (UTF-8, named keys, packs as `file/<name>`).
fn is_modern(options: &Options) -> bool {
    value(options, "version").and_then(|v| v.trim().parse::<u32>().ok()).is_some_and(|v| v >= 1000)
}

#[derive(PartialEq)]
enum Kind {
    Bool,
    Int,
    Float,
    Other,
}

fn kind(v: &[u8]) -> Kind {
    let s = String::from_utf8_lossy(v);
    let s = s.trim();
    if s == "true" || s == "false" {
        Kind::Bool
    } else if s.parse::<i64>().is_ok() {
        Kind::Int
    } else if s.parse::<f64>().is_ok() {
        Kind::Float
    } else {
        Kind::Other
    }
}

/// The source value converted for 1.7.10, or None when it does not fit.
fn convert(key: &[u8], target: Option<&[u8]>, src: &[u8], modern: bool) -> Option<Vec<u8>> {
    if key == b"resourcePacks" {
        return Some(packs_value(src, modern));
    }
    if modern && (key == b"lang" || key.starts_with(b"key_")) {
        return None; // other names and key codes since 1.13
    }
    let src = if modern { latin1(src)? } else { src.to_vec() };
    if key == b"fov" {
        // The same scale in every version, but 1.7.10 has no FOV below 70.
        let f: f64 = String::from_utf8_lossy(&src).trim().parse().ok()?;
        return Some(format!("{}", f.clamp(0.0, 1.0)).into_bytes());
    }
    match target.map(kind) {
        None => Some(src),
        Some(Kind::Other) => Some(src),
        Some(Kind::Float) => matches!(kind(&src), Kind::Float | Kind::Int).then_some(src),
        Some(k) => (kind(&src) == k).then_some(src),
    }
}

/// UTF-8 text as the single-byte code page 1.7.10 uses; None for letters it cannot hold.
fn latin1(v: &[u8]) -> Option<Vec<u8>> {
    let s = std::str::from_utf8(v).ok()?;
    s.chars().map(|c| u8::try_from(u32::from(c)).ok()).collect()
}

/// `resourcePacks` as 1.7.10 lists it: top pack first, plain file names.
fn packs_value(src: &[u8], modern: bool) -> Vec<u8> {
    let mut names = json_strings(src);
    if modern {
        names = names.into_iter().filter_map(|n| n.strip_prefix(b"file/").map(<[u8]>::to_vec)).filter_map(|n| latin1(&n)).collect();
        names.reverse(); // newer versions list packs bottom first
    }
    let mut out = b"[".to_vec();
    for (i, n) in names.iter().enumerate() {
        if i > 0 {
            out.push(b',');
        }
        out.push(b'"');
        for &b in n {
            if b == b'"' || b == b'\\' {
                out.push(b'\\');
            }
            out.push(b);
        }
        out.push(b'"');
    }
    out.push(b']');
    out
}

/// The strings of a JSON string array, as raw bytes.
fn json_strings(v: &[u8]) -> Vec<Vec<u8>> {
    let mut out = Vec::new();
    let mut cur: Option<Vec<u8>> = None;
    let mut escaped = false;
    for &b in v {
        if let Some(s) = cur.as_mut() {
            if escaped {
                s.push(b);
                escaped = false;
            } else if b == b'\\' {
                escaped = true;
            } else if b == b'"' {
                out.push(cur.take().unwrap());
            } else {
                s.push(b);
            }
        } else if b == b'"' {
            cur = Some(Vec::new());
        }
    }
    out
}

/// Source options over target options: every key Lean's game already has takes the source's
/// value when it fits; a game that never ran gets the source's lines.
fn merge_options(src: &[u8], target: Option<&[u8]>) -> Vec<u8> {
    let source = parse_options(src);
    let modern = is_modern(&source);
    let lookup: HashMap<&[u8], &[u8]> = source.iter().map(|(k, v)| (k.as_slice(), v.as_slice())).collect();
    let merged: Options = match target {
        Some(t) => parse_options(t)
            .into_iter()
            .map(|(k, v)| {
                let new = lookup.get(k.as_slice()).and_then(|s| convert(&k, Some(&v), s, modern));
                (k, new.unwrap_or(v))
            })
            .collect(),
        None => source
            .iter()
            .filter(|(k, _)| k != b"version")
            .filter_map(|(k, v)| convert(k, None, v, modern).map(|v| (k.clone(), v)))
            .collect(),
    };
    write_options(&merged)
}

fn merge_options_file(src: &[u8], target: &Path) -> Result<()> {
    let current = std::fs::read(target).ok();
    let merged = merge_options(src, current.as_deref());
    if current.as_deref() == Some(merged.as_slice()) {
        return Ok(());
    }
    if current.is_some() {
        backup(target)?;
    }
    write_atomic(target, &merged)
}

// ------------------------------------------------------------ files

/// Keeps the first version of a Lean file the import replaces.
fn backup(path: &Path) -> Result<()> {
    let mut name = path.file_name().unwrap_or_default().to_os_string();
    name.push(".before-import");
    let b = path.with_file_name(name);
    if !b.exists() {
        std::fs::copy(path, &b).with_context(|| format!("backing up {}", path.display()))?;
    }
    Ok(())
}

fn write_atomic(path: &Path, bytes: &[u8]) -> Result<()> {
    let tmp = path.with_extension("import-tmp");
    std::fs::write(&tmp, bytes).with_context(|| format!("writing {}", tmp.display()))?;
    std::fs::rename(&tmp, path).with_context(|| format!("replacing {}", path.display()))
}

fn replace_file(src: &Path, target: &Path) -> Result<()> {
    let bytes = std::fs::read(src).with_context(|| format!("reading {}", src.display()))?;
    if std::fs::read(target).ok().as_deref() == Some(bytes.as_slice()) {
        return Ok(());
    }
    if target.exists() {
        backup(target)?;
    }
    write_atomic(target, &bytes)
}

fn read_json(path: &Path) -> Option<Value> {
    serde_json::from_slice(&std::fs::read(path).ok()?).ok()
}

// ------------------------------------------------------------ resource packs

/// Makes Lean's `resourcepacks` folder a link to `.minecraft\resourcepacks`, so packs are on
/// disk once and a pack added in either client shows up in both. Packs already in Lean's folder
/// are moved over (a name that exists there stays in `resourcepacks.before-import`).
fn share_packs(src: &Path, dst: &Path) -> Result<Option<String>> {
    let done = || {
        let count = std::fs::read_dir(src).map(|rd| rd.count()).unwrap_or(0);
        Some(format!("{count} resource packs (shared with .minecraft)"))
    };
    if let Ok(link) = std::fs::read_link(dst) {
        if same_dir(&link, src) {
            return Ok(done());
        }
        std::fs::remove_dir(dst).with_context(|| format!("removing the old link {}", dst.display()))?;
    } else if dst.is_dir() {
        let mut left = 0;
        for entry in std::fs::read_dir(dst)?.flatten() {
            let to = src.join(entry.file_name());
            if to.exists() || std::fs::rename(entry.path(), &to).is_err() {
                left += 1;
            }
        }
        if left == 0 {
            std::fs::remove_dir(dst)?;
        } else {
            let keep = dst.with_file_name("resourcepacks.before-import");
            if keep.exists() {
                bail!("{} is in the way", keep.display());
            }
            std::fs::rename(dst, &keep)?;
        }
    } else if dst.exists() {
        bail!("{} is not a folder", dst.display());
    }
    junction(dst, src)?;
    Ok(done())
}

fn same_dir(a: &Path, b: &Path) -> bool {
    let strip = |p: &Path| p.to_string_lossy().trim_start_matches(r"\\?\").trim_end_matches('\\').to_lowercase();
    strip(a) == strip(b)
}

/// A directory junction: works without admin rights or developer mode, unlike a symlink.
fn junction(link: &Path, target: &Path) -> Result<()> {
    use std::os::windows::process::CommandExt;
    const CREATE_NO_WINDOW: u32 = 0x0800_0000;
    let out = std::process::Command::new("cmd")
        .arg("/C")
        .arg("mklink")
        .arg("/J")
        .arg(link)
        .arg(target)
        .creation_flags(CREATE_NO_WINDOW)
        .output()
        .context("running mklink")?;
    if !out.status.success() || !link.is_dir() {
        bail!("mklink failed: {}", String::from_utf8_lossy(&out.stderr).trim());
    }
    Ok(())
}

// ------------------------------------------------------------ waypoints

/// Lunar keeps waypoints per server and per map; a server's newest map is taken (HCF maps
/// change every season). Death markers and hidden waypoints are left out, and waypoints Lean
/// already has are not added twice.
fn import_waypoints(src: &Path, target: &Path) -> Result<Option<String>> {
    let lunar = read_json(src).context("Lunar's waypoints.json is unreadable")?;
    let mut root = read_json(target).filter(Value::is_object).unwrap_or_else(|| json!({ "schema": 1, "worlds": {} }));
    if !root["worlds"].is_object() {
        root["worlds"] = json!({});
    }
    let mut added = 0;
    let Some(servers) = lunar["waypoints"].as_object() else { return Ok(None) };
    for (key, maps) in servers {
        if !(key.starts_with("mp:") || key.starts_with("sp:")) {
            continue;
        }
        let Some(maps) = maps.as_object() else { continue };
        let newest = maps.values().filter_map(Value::as_object).max_by_key(|m| {
            m.values().filter_map(|w| w["addedAtMs"].as_i64()).max().unwrap_or(0)
        });
        let Some(points) = newest else { continue };
        let list = root["worlds"]
            .as_object_mut()
            .unwrap()
            .entry(key.to_lowercase())
            .or_insert_with(|| json!([]));
        if !list.is_array() {
            *list = json!([]);
        }
        let list = list.as_array_mut().unwrap();
        let mut points: Vec<&Value> = points.values().collect();
        points.sort_by_key(|w| w["addedAtMs"].as_i64().unwrap_or(0));
        for w in points {
            if w["isDeathWaypoint"].as_bool() == Some(true) || w["type"].as_str() == Some("death") || w["visible"].as_bool() == Some(false) {
                continue;
            }
            let (Some(name), Some(x), Some(y), Some(z)) = (w["name"].as_str(), w["location"]["x"].as_f64(), w["location"]["y"].as_f64(), w["location"]["z"].as_f64()) else {
                continue;
            };
            let (x, y, z) = (x.floor() as i64, y.floor() as i64, z.floor() as i64);
            let dim = match w["dimensionKey"].as_str() {
                Some("minecraft:the_nether") => -1,
                Some("minecraft:the_end") => 1,
                _ => w["dimension"].as_i64().filter(|d| [-1, 0, 1].contains(d)).unwrap_or(0),
            };
            let name = name.trim();
            if list.iter().any(|e| e["name"].as_str() == Some(name) && e["x"] == x && e["y"] == y && e["z"] == z) {
                continue;
            }
            let color = w["renderConfig"]["color"]["value"].as_i64().map(|c| c as u32 & 0xFF_FFFF).unwrap_or(0x55FFFF);
            list.push(json!({ "name": name, "x": x, "y": y, "z": z, "dim": dim, "color": format!("{color:06X}") }));
            added += 1;
        }
    }
    if added == 0 {
        return Ok(None);
    }
    if target.exists() {
        backup(target)?;
    } else if let Some(dir) = target.parent() {
        std::fs::create_dir_all(dir)?;
    }
    write_json_atomic(target, &root)?;
    Ok(Some(if added == 1 { "1 waypoint".into() } else { format!("{added} waypoints") }))
}

// ------------------------------------------------------------ Lunar profiles

/// Lunar mod, Lean profile section, and whether Lunar has the mod on when its file says nothing
/// (Lunar only writes what was changed).
const MODS: &[(&str, &str, bool)] = &[
    ("TOGGLE_SNEAK", "toggleSprint", true),
    ("CPS", "cps", false),
    ("COORDINATES", "coords", true),
    ("POTION_COUNTER", "potCounter", false),
    ("WAYPOINTS", "waypoints", true),
    ("ARMORSTATUS", "armorStatus", true),
    ("POTION_EFFECTS", "potionEffects", true),
    ("KEYSTROKES", "keystrokes", false),
    ("FPS", "fps", false),
    ("PING", "ping", false),
    ("ZOOM", "zoom", true),
];

/// The main monitor in pixels (the game is played full screen there).
pub fn screen_size() -> [u32; 2] {
    use windows_sys::Win32::UI::WindowsAndMessaging::{GetSystemMetrics, SM_CXSCREEN, SM_CYSCREEN};
    let (w, h) = unsafe { (GetSystemMetrics(SM_CXSCREEN), GetSystemMetrics(SM_CYSCREEN)) };
    if w > 0 && h > 0 { [w as u32, h as u32] } else { [1920, 1080] }
}

/// The GUI-scaled screen size, the space Lunar's HUD offsets are in.
pub fn scaled_screen(screen: [u32; 2], gui_scale: u32) -> [f64; 2] {
    let [w, h] = [screen[0].max(320), screen[1].max(240)];
    // Minecraft's own rule: the largest scale that keeps at least 320x240, capped by the setting.
    let mut scale = 1;
    while (gui_scale == 0 || scale < gui_scale) && w / (scale + 1) >= 320 && h / (scale + 1) >= 240 {
        scale += 1;
    }
    [f64::from(w) / f64::from(scale), f64::from(h) / f64::from(scale)]
}

/// A Lunar HUD position as Lean's percentages, or None when the mod was never moved.
fn lunar_position(m: &Value, scaled: [f64; 2]) -> Option<(f64, f64)> {
    let anchor = m["position"].as_str();
    let (x, y) = (m["x"].as_f64(), m["y"].as_f64());
    if anchor.is_none() && x.is_none() && y.is_none() {
        return None;
    }
    let anchor = anchor.unwrap_or("topLeft").to_ascii_lowercase();
    let [w, h] = scaled;
    let (x, y) = (x.unwrap_or(0.0), y.unwrap_or(0.0));
    let px = if anchor.contains("left") { x } else if anchor.contains("right") { w - x } else { w / 2.0 + x };
    let py = if anchor.contains("top") { y } else if anchor.contains("bottom") { h - y } else { h / 2.0 + y };
    let pct = |v: f64, max: f64| ((v / max * 100.0).clamp(0.0, 100.0) * 10.0).round() / 10.0;
    Some((pct(px, w), pct(py, h)))
}

/// Lunar's mod switches and HUD positions onto a Lean profile; everything else is kept.
fn apply_lunar_mods(base: Profile, mods: &Value, scaled: [f64; 2]) -> Result<Profile> {
    let mut v = serde_json::to_value(&base)?;
    let obj = v.as_object_mut().context("profile is not an object")?;
    for (lunar, lean, default_on) in MODS {
        let m = &mods[*lunar];
        let section = obj.entry(*lean).or_insert_with(|| Value::Object(Map::new()));
        if !section.is_object() {
            *section = Value::Object(Map::new());
        }
        let s = section.as_object_mut().unwrap();
        s.insert("enabled".into(), Value::Bool(m["enabled"].as_bool().unwrap_or(*default_on)));
        if matches!(*lean, "waypoints" | "zoom") {
            continue;
        }
        if let Some((x, y)) = lunar_position(m, scaled) {
            s.insert("x".into(), json!(x));
            s.insert("y".into(), json!(y));
        }
        if let Some(opts) = m["options"].as_object() {
            lunar_options(lean, opts, s);
        }
    }
    // Key bindings Lunar keeps in mod options.
    for (lunar, option, lean) in [("ZOOM", "zoomKeybind", "zoom"), ("WAYPOINTS", "addWaypoint", "addWaypoint"), ("WAYPOINTS", "waypointMenu", "waypointMenu")] {
        if let Some(key) = mods[lunar]["options"][option].as_str().and_then(lunar_key) {
            let keys = obj.entry("keys").or_insert_with(|| Value::Object(Map::new()));
            if let Some(keys) = keys.as_object_mut() {
                keys.insert(lean.into(), Value::String(key));
            }
        }
    }
    Ok(serde_json::from_value(v)?)
}

/// "KEY_Z" (Lunar) as an LWJGL key name ("Z"), "NONE" for unbound; None when Lean has no such key.
fn lunar_key(name: &str) -> Option<String> {
    crate::keys::normalize(name.strip_prefix("KEY_").unwrap_or(name))
}

/// A Lunar color ({"value": signed ARGB, "chroma": bool}) as Lean's "AARRGGBB" and rainbow flag.
fn lunar_color(v: &Value) -> Option<(String, bool)> {
    let argb = v["value"].as_i64()? as u32;
    Some((format!("{argb:08X}"), v["chroma"].as_bool().unwrap_or(false)))
}

/// The per-mod settings Lean has an equivalent for (the look every HUD mod shares, plus a few
/// mod-specific ones); the rest of Lunar's options have no Lean counterpart and are skipped.
fn lunar_options(lean: &str, opts: &Map<String, Value>, s: &mut Map<String, Value>) {
    let keystrokes = lean == "keystrokes";
    for (k, v) in opts {
        match (k.as_str(), v) {
            ("scale", Value::Number(n)) => {
                if let Some(f) = n.as_f64() {
                    s.insert("scale".into(), json!(((f.clamp(0.5, 2.5) * 20.0).round() / 20.0)));
                }
            }
            ("textShadow", Value::Bool(b)) => {
                s.insert("shadow".into(), json!(b));
            }
            ("background", Value::Bool(b)) if !keystrokes => {
                s.insert("background".into(), json!(b));
            }
            ("textColor", c) => {
                if let Some((hex, chroma)) = lunar_color(c) {
                    s.insert("textColor".into(), json!(hex));
                    if chroma {
                        s.insert("textColorChroma".into(), json!(true));
                    }
                }
            }
            ("backgroundColor", c) => {
                if let Some((hex, _)) = lunar_color(c) {
                    s.insert(if keystrokes { "idleColor" } else { "backgroundColor" }.into(), json!(hex));
                }
            }
            ("backgroundPressedColor", c) if keystrokes => {
                if let Some((hex, _)) = lunar_color(c) {
                    s.insert("pressedColor".into(), json!(hex));
                }
            }
            ("textPressedColor", c) if keystrokes => {
                if let Some((hex, _)) = lunar_color(c) {
                    s.insert("pressedTextColor".into(), json!(hex));
                }
            }
            ("rightClick", Value::Bool(b)) if lean == "cps" => {
                s.insert("showRight".into(), json!(b));
            }
            ("showDirection", Value::Bool(b)) if lean == "coords" => {
                s.insert("showDirection".into(), json!(b));
            }
            ("showAxisLabels", Value::Bool(b)) if lean == "coords" => {
                s.insert("showAxis".into(), json!(b));
            }
            ("mode", Value::String(m)) if lean == "coords" => {
                s.insert("layout".into(), json!(if m == "vertical" { "stacked" } else { "inline" }));
            }
            ("durabilityPosition", Value::String(p)) if lean == "armorStatus" && (p == "left" || p == "right") => {
                s.insert("durabilityPosition".into(), json!(p));
            }
            _ => {}
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn opts(s: &[u8]) -> Options {
        parse_options(s)
    }

    #[test]
    fn options_merge_keeps_bytes_and_types() {
        // Lunar on 1.7/1.8 writes the system code page: 0xA7 is the section sign.
        let src = b"mouseSensitivity:0.23\r\nguiScale:3\r\nkey_key.attack:-100\r\nfov:0.5\r\nresourcePacks:[\"\xA74Red.zip\"]\r\nlunarOnly:1\r\nfancyGraphics:yes\r\n";
        let target = b"mouseSensitivity:0.5\nguiScale:2\nkey_key.attack:-100\nfov:0.0\nresourcePacks:[]\nfancyGraphics:true\nrenderDistance:8\n";
        let out = opts(&merge_options(src, Some(target)));
        let get = |k: &str| out.iter().find(|(key, _)| key == k.as_bytes()).map(|(_, v)| v.clone()).unwrap();
        assert_eq!(get("mouseSensitivity"), b"0.23");
        assert_eq!(get("guiScale"), b"3");
        assert_eq!(get("resourcePacks"), b"[\"\xA74Red.zip\"]");
        assert_eq!(get("fancyGraphics"), b"true", "a value of the wrong type is not taken");
        assert_eq!(get("renderDistance"), b"8", "keys the source lacks stay");
        assert!(out.iter().all(|(k, _)| k != b"lunarOnly"), "keys 1.7.10 lacks are not added");
    }

    #[test]
    fn modern_options_are_converted() {
        let src = "version:3955\nmouseSensitivity:0.4\nkey_key.attack:key.mouse.left\nlang:en_us\nfov:-0.25\nresourcePacks:[\"vanilla\",\"file/A.zip\",\"file/\u{a7}bB.zip\"]\n";
        let target = b"mouseSensitivity:0.5\nkey_key.attack:-100\nlang:en_US\nfov:0.5\nresourcePacks:[]\n";
        let out = opts(&merge_options(src.as_bytes(), Some(target)));
        let get = |k: &str| out.iter().find(|(key, _)| key == k.as_bytes()).map(|(_, v)| v.clone()).unwrap();
        assert_eq!(get("mouseSensitivity"), b"0.4");
        assert_eq!(get("key_key.attack"), b"-100");
        assert_eq!(get("lang"), b"en_US");
        assert_eq!(get("fov"), b"0");
        assert_eq!(get("resourcePacks"), b"[\"\xA7bB.zip\",\"A.zip\"]", "top pack first, code page bytes");
    }

    #[test]
    fn fresh_game_folder_gets_source_lines() {
        let out = merge_options(b"version:2\nmouseSensitivity:0.2\n", None);
        assert_eq!(out, b"mouseSensitivity:0.2\n");
    }

    #[test]
    fn positions() {
        let scaled = scaled_screen([1920, 1080], 3);
        assert_eq!(scaled, [640.0, 360.0]);
        assert_eq!(scaled_screen([1920, 1080], 0), [480.0, 270.0]);
        assert_eq!(lunar_position(&json!({"y": 36.0, "position": "topLeft"}), scaled), Some((0.0, 10.0)));
        assert_eq!(lunar_position(&json!({"x": 64.0, "position": "middleRight"}), scaled), Some((90.0, 50.0)));
        assert_eq!(lunar_position(&json!({"seen": true}), scaled), None);
    }

    #[test]
    fn lunar_mods_map_onto_a_profile() {
        let mods = json!({
            "CPS": {"enabled": true, "y": 18.0, "position": "topLeft",
                "options": {"scale": 1.3, "rightClick": false, "textColor": {"value": -5570560}, "lineColor": {"value": 1}}},
            "COORDINATES": {"y": 36.0, "position": "topLeft", "options": {"mode": "vertical", "showAxisLabels": true}},
            "KEYSTROKES": {"y": 35.0, "position": "topLeft",
                "options": {"scale": 1.41, "backgroundColor": {"value": 1543767044, "chroma": true}, "backgroundPressedColor": {"value": -1778384897}}},
            "ARMORSTATUS": {"enabled": false, "options": {"durabilityPosition": "left"}},
            "PING": {"enabled": true},
            "ZOOM": {"options": {"zoomKeybind": "KEY_Z"}},
            "WAYPOINTS": {"options": {"addWaypoint": "KEY_NONE", "waypointMenu": "KEY_BOGUS"}}
        });
        let mut base = Profile::new("hcf", "HCF");
        base.extra.insert("future".into(), json!(1));
        let p = apply_lunar_mods(base, &mods, [640.0, 360.0]).unwrap();
        assert!(p.cps.enabled);
        assert_eq!((p.cps.x, p.cps.y), (0.0, 5.0));
        assert!(p.coords.enabled, "on in Lunar unless turned off");
        assert!(!p.pot_counter.enabled, "off in Lunar unless turned on");
        assert_eq!(p.extra["keystrokes"]["enabled"], false);
        assert_eq!(p.extra["keystrokes"]["y"], 9.7);
        assert_eq!(p.extra["armorStatus"]["enabled"], false);
        assert_eq!(p.extra["ping"]["enabled"], true);
        assert_eq!(p.extra["future"], 1);
        assert_eq!(p.keys.hud_editor, "RSHIFT");
        // Per-mod options
        assert!(!p.cps.show_right);
        assert_eq!(p.cps.extra["scale"], 1.3);
        assert_eq!(p.cps.extra["textColor"], "FFAB0000");
        assert!(!p.cps.extra.contains_key("lineColor"));
        assert_eq!(p.coords.extra["layout"], "stacked");
        assert_eq!(p.coords.extra["showAxis"], true);
        assert_eq!(p.extra["keystrokes"]["scale"], 1.4);
        assert_eq!(p.extra["keystrokes"]["idleColor"], "5C040404");
        assert_eq!(p.extra["keystrokes"]["pressedColor"], "95FFFFFF");
        assert!(p.extra["keystrokes"].get("backgroundColor").is_none());
        assert_eq!(p.extra["armorStatus"]["durabilityPosition"], "left");
        assert_eq!(p.keys.extra["zoom"], "Z");
        assert_eq!(p.keys.add_waypoint, "NONE");
        assert_eq!(p.keys.waypoint_menu, "M", "a key Lean does not know is skipped");
    }

    #[test]
    fn waypoints_take_the_newest_map() {
        let dir = std::env::temp_dir().join(format!("lean-import-wp-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let wp = |name: &str, at: i64, extra: Value| {
            let mut w = json!({"name": name, "addedAtMs": at, "location": {"x": 10.7, "y": 64.2, "z": -3.5}, "dimension": 0,
                "renderConfig": {"color": {"value": -3864224}}, "visible": true, "type": "standard"});
            for (k, v) in extra.as_object().unwrap() {
                w[k] = v.clone();
            }
            w
        };
        let lunar = json!({"waypoints": {
            "mp:Play.Example.net": {
                "old_map": {"a": wp("Old", 1, json!({}))},
                "new_map": {"b": wp("Koth", 5, json!({})), "c": wp("Hidden", 6, json!({"visible": false})), "d": wp("Nether", 7, json!({"dimensionKey": "minecraft:the_nether"}))}
            },
            "weird": {}
        }});
        let src = dir.join("lunar.json");
        std::fs::write(&src, lunar.to_string()).unwrap();
        let target = dir.join("lean").join("waypoints.json");
        assert_eq!(import_waypoints(&src, &target).unwrap().as_deref(), Some("2 waypoints"));
        assert_eq!(import_waypoints(&src, &target).unwrap(), None, "a second import adds nothing");
        let out = read_json(&target).unwrap();
        let _ = std::fs::remove_dir_all(&dir);
        let list = out["worlds"]["mp:play.example.net"].as_array().unwrap();
        assert_eq!(list.len(), 2);
        assert_eq!(list[0], json!({"name": "Koth", "x": 10, "y": 64, "z": -4, "dim": 0, "color": "C50960"}));
        assert_eq!(list[1]["dim"], -1);
    }

    /// Dev only: imports this PC's real Minecraft and Lunar data into a copy of Lean's game
    /// folder under %TEMP% and prints what came out. `cargo test real_data -- --ignored --nocapture`
    #[test]
    #[ignore]
    fn real_data_dry_run() {
        let root = std::env::temp_dir().join("lean-import-dry-run");
        let _ = std::fs::remove_dir_all(&root);
        let paths = Paths::from_root(root.clone());
        std::fs::create_dir_all(paths.game_dir()).unwrap();
        std::fs::create_dir_all(paths.profiles_dir()).unwrap();
        let real = Paths::new().unwrap();
        for f in ["options.txt", "optionsof.txt"] {
            let _ = std::fs::copy(real.game_dir().join(f), paths.game_dir().join(f));
        }
        let found = Found::locate();
        let mut choice = Choice::defaults(&found);
        choice.packs = false; // a link out of %TEMP% is not wanted here
        let existing = profile::list(&real);
        let r = run(&paths, &found, &choice, &existing, screen_size());
        println!("screen {:?}\n{}\nselect {:?}", screen_size(), r.summary(), r.select);
        for p in &r.profiles {
            println!("{}", serde_json::to_string_pretty(p).unwrap());
        }
        let before = std::fs::read(real.game_dir().join("options.txt")).unwrap_or_default();
        let after = std::fs::read(paths.game_dir().join("options.txt")).unwrap();
        for ((k, a), (_, b)) in parse_options(&before).iter().zip(parse_options(&after).iter()) {
            if a != b {
                println!("{}: {} -> {}", String::from_utf8_lossy(k), String::from_utf8_lossy(a), String::from_utf8_lossy(b));
            }
        }
    }

    #[test]
    fn packs_folder_becomes_a_link() {
        let dir = std::env::temp_dir().join(format!("lean-import-packs-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let (src, dst) = (dir.join("mc").join("resourcepacks"), dir.join("lean").join("resourcepacks"));
        std::fs::create_dir_all(&src).unwrap();
        std::fs::create_dir_all(&dst).unwrap();
        std::fs::write(src.join("a.zip"), b"a").unwrap();
        std::fs::write(dst.join("b.zip"), b"b").unwrap();
        std::fs::write(dst.join("a.zip"), b"lean's own a").unwrap();
        let done = share_packs(&src, &dst).unwrap();
        assert_eq!(done.as_deref(), Some("2 resource packs (shared with .minecraft)"));
        assert!(std::fs::read_link(&dst).is_ok());
        assert_eq!(std::fs::read(dst.join("b.zip")).unwrap(), b"b", "Lean's pack moved into the shared folder");
        assert_eq!(std::fs::read(dir.join("lean").join("resourcepacks.before-import").join("a.zip")).unwrap(), b"lean's own a");
        assert!(share_packs(&src, &dst).is_ok(), "running again is fine");
        std::fs::remove_dir(&dst).unwrap(); // removes the link, not the packs
        assert!(src.join("a.zip").exists());
        let _ = std::fs::remove_dir_all(&dir);
    }
}
