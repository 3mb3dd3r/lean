//! The HUD preview on the Profiles page: a sketch of the game screen with every HUD mod the
//! profile has on, drawn with its look (scale, text color or rainbow, shadow, brackets,
//! alignment, background, border, padding) the way the client draws it. Elements can be picked
//! and dragged, with optional snapping, a grid and a safe-area guide.
//! Sizes are in the game's GUI pixels (a 9-pixel font) scaled to the preview.

use crate::catalog;
use crate::profile::Profile;
use crate::theme::{self, icons::Icon, white, Palette};
use eframe::egui::{self, pos2, text::LayoutJob, vec2, Color32, FontId, Pos2, Rect, Sense, Shape, Stroke, TextFormat, Ui, Vec2};
use serde_json::Value;

/// One profile section, with the client's defaults for missing values.
struct Sec<'a>(&'a Value);

impl Sec<'_> {
    fn flag(&self, k: &str, def: bool) -> bool {
        self.0[k].as_bool().unwrap_or(def)
    }
    fn num(&self, k: &str, def: f64) -> f64 {
        self.0[k].as_f64().unwrap_or(def)
    }
    fn text<'b>(&'b self, k: &str, def: &'b str) -> &'b str {
        self.0[k].as_str().unwrap_or(def)
    }
    fn color(&self, k: &str, def: Color32) -> Color32 {
        self.0[k].as_str().and_then(hex_color).unwrap_or(def)
    }
}

/// "RRGGBB" (opaque) or "AARRGGBB".
fn hex_color(s: &str) -> Option<Color32> {
    let s = s.trim_start_matches('#');
    let v = u32::from_str_radix(s, 16).ok()?;
    let a = if s.len() == 8 { (v >> 24) as u8 } else if s.len() == 6 { 255 } else { return None };
    Some(Color32::from_rgba_unmultiplied((v >> 16) as u8, (v >> 8) as u8, v as u8, a))
}

fn argb(v: u32) -> Color32 {
    Color32::from_rgba_unmultiplied((v >> 16) as u8, (v >> 8) as u8, v as u8, (v >> 24) as u8)
}

/// The shared look, as HudStyle reads it in the client.
struct Look {
    scale: f32,
    text: Color32,
    rainbow: bool,
    shadow: bool,
    open: &'static str,
    close: &'static str,
    align: u8,
    background: Option<Color32>,
    border: Option<(Color32, f32, bool)>,
    padding: f32,
}

impl Look {
    fn read(s: &Sec, hud_color: Color32, hud_shadow: bool, brackets_default: &str) -> Self {
        let (open, close) = match s.text("brackets", brackets_default) {
            "square" => ("[", "]"),
            "round" => ("(", ")"),
            "angle" => ("<", ">"),
            _ => ("", ""),
        };
        Self {
            scale: s.num("scale", 1.0).clamp(0.5, 2.5) as f32,
            text: s.color("textColor", hud_color),
            rainbow: s.flag("textColorChroma", false),
            shadow: s.flag("shadow", hud_shadow),
            open,
            close,
            align: match s.text("align", "left") {
                "center" => 1,
                "right" => 2,
                _ => 0,
            },
            background: s.flag("background", false).then(|| s.color("backgroundColor", argb(0x6F000000))),
            border: s.flag("border", false).then(|| {
                (s.color("borderColor", argb(0xA0000000)), s.num("borderWidth", 1.0).clamp(0.5, 3.0) as f32, s.flag("borderColorChroma", false))
            }),
            padding: s.num("padding", 2.0).clamp(0.0, 10.0) as f32,
        }
    }

    /// GUI pixels between the box edge and the content.
    fn inset(&self) -> f32 {
        if self.background.is_some() || self.border.is_some() {
            self.padding + self.border.map(|b| b.1.ceil()).unwrap_or(0.0)
        } else {
            0.0
        }
    }
}

/// What an element shows: sample content like the client's HUD editor.
enum Body {
    /// Lines with an optional color each.
    Text(Vec<(String, Option<Color32>)>),
    /// Armor rows: durability text and its color, layout horizontal, text left of the icons.
    Armor(Vec<(String, Option<Color32>)>, bool, bool),
    Keys { mouse: bool, space: bool, cps: bool, idle: Color32, pressed: Color32, pressed_text: Color32 },
    /// A square map this many GUI pixels wide.
    Map(f32),
}

fn label(s: &Sec, name: &str, value: &str, def: &str) -> String {
    match s.text("label", def) {
        "after" => format!("{value} {name}"),
        "none" => value.to_string(),
        _ => format!("{name}: {value}"),
    }
}

/// Sample content for an element, from its options.
fn body(id: &str, s: &Sec) -> Option<Body> {
    let plain = |v: Vec<String>| Some(Body::Text(v.into_iter().map(|l| (l, None)).collect()));
    match id {
        "toggleSprint" => s.flag("showStatus", true).then(|| Body::Text(vec![(s.text("statusText", "Sprinting (Toggled)").to_string(), None)])),
        "cps" => {
            let v = if s.flag("showRight", true) { format!("9 {} 4", s.text("separator", "|")) } else { "9".into() };
            plain(vec![label(s, "CPS", &v, "after")])
        }
        "coords" => {
            let d = s.num("decimals", 0.0).round() as usize;
            let n = |v: f64| format!("{v:.d$}");
            let mut lines = if s.text("layout", "inline") == "stacked" {
                vec![format!("X: {}", n(112.0)), format!("Y: {}", n(64.0)), format!("Z: {}", n(-340.0))]
            } else {
                vec![format!("X: {}  Y: {}  Z: {}", n(112.0), n(64.0), n(-340.0))]
            };
            if s.flag("showDirection", true) {
                lines.push(if s.flag("showAxis", false) { "Facing: North (-Z)".into() } else { "Facing: North".into() });
            }
            if s.flag("showBiome", false) {
                lines.push("Biome: Plains".into());
            }
            plain(lines)
        }
        "potCounter" => {
            let warn = s.num("lowWarning", 0.0) >= 6.0;
            Some(Body::Text(vec![(label(s, "Pots", "6", "before"), warn.then(|| s.color("lowColor", argb(0xFFFF5555))))]))
        }
        "itemCounter" => {
            let mut lines = Vec::new();
            for (key, name, v) in [("gapples", "Gapples", "6"), ("pearls", "Pearls", "16"), ("debuffs", "Debuffs", "2")] {
                if s.flag(key, true) {
                    lines.push(label(s, name, v, "before"));
                }
            }
            (!lines.is_empty()).then(|| Body::Text(lines.into_iter().map(|l| (l, None)).collect()))
        }
        "potionEffects" => {
            let colors = s.flag("effectColors", false);
            let mut lines = Vec::new();
            for (name, level, time, c) in [("Speed", " II", "1:23", 0xFF7CAFC6u32), ("Fire Resistance", "", "7:41", 0xFFE49A3A)] {
                let mut l = String::new();
                if s.flag("showName", true) {
                    l.push_str(name);
                }
                if s.flag("showLevel", true) {
                    l.push_str(level);
                }
                if s.flag("showDuration", true) {
                    if !l.is_empty() {
                        l.push(' ');
                    }
                    l.push_str(time);
                }
                lines.push((l.trim().to_string(), colors.then(|| argb(c))));
            }
            Some(Body::Text(lines))
        }
        "fps" => plain(vec![label(s, "FPS", "240", "before")]),
        "ping" => Some(Body::Text(vec![(label(s, "Ping", "42 ms", "before"), s.flag("colorByPing", false).then(|| argb(0xFF55FF55)))])),
        "compass" => plain(vec![if s.flag("showDegrees", true) { "NW  ·  N 0°  ·  NE".into() } else { "NW  ·  N  ·  NE".into() }]),
        "saturation" => plain(vec![label(s, "Saturation", "7.2", "before")]),
        "clock" => {
            let secs = if s.flag("seconds", false) { ":07" } else { "" };
            plain(vec![if s.text("format", "12h") == "24h" { format!("21:41{secs}") } else { format!("9:41{secs} PM") }])
        }
        "memory" => plain(vec![label(s, "Memory", "38%", "before")]),
        "serverAddress" => plain(vec!["play.example.net".into()]),
        "playtime" => plain(vec![label(s, "Playtime", "1h 12m", "before")]),
        "stopwatch" => plain(vec![label(s, "Stopwatch", "1:23.4", "before")]),
        "packDisplay" => plain(if s.flag("showAll", false) { vec!["Faithful 32x".into(), "Default".into()] } else { vec!["Faithful 32x".into()] }),
        "scoreboard" => {
            let n = !s.flag("hideNumbers", true);
            let row = |t: &str, v: u32| if n { format!("{t}  {v}") } else { t.to_string() };
            Some(Body::Text(vec![("Practice".into(), Some(argb(0xFFFFAA00))), (row("Kills: 3", 3), None), (row("Wins: 12", 2), None), (row("play.example.net", 1), Some(argb(0xFFFFFF55)))]))
        }
        "cooldowns" => plain(vec![label(s, "Pearl", "12.4s", "before")]),
        "combo" => plain(vec![label(s, "Combo", "4", "before")]),
        "reach" => plain(vec![label(s, "Reach", "2.87", "before")]),
        "minimap" => Some(Body::Map(s.num("size", 80.0).clamp(48.0, 160.0) as f32)),
        "armorStatus" => {
            let colors = s.flag("durabilityColors", true);
            let format = s.text("format", "left");
            let mut rows = Vec::new();
            let items: &[(u32, u32)] = if s.flag("showHeldItem", true) { &[(363, 363), (528, 528), (495, 495), (49, 429), (1561, 1561)] } else { &[(363, 363), (528, 528), (495, 495), (49, 429)] };
            for &(left, max) in items {
                let max = if max == left { left + 40 } else { max };
                let text = if !s.flag("showDurability", true) {
                    String::new()
                } else if format == "percent" {
                    format!("{}%", left * 100 / max)
                } else if format == "both" {
                    format!("{left}/{max}")
                } else {
                    left.to_string()
                };
                let frac = left as f32 / max as f32;
                let c = colors.then(|| argb(if frac > 0.5 { 0xFF55FF55 } else if frac > 0.25 { 0xFFFFFF55 } else { 0xFFFF5555 }));
                rows.push((text, c));
            }
            Some(Body::Armor(rows, s.text("layout", "vertical") == "horizontal", s.text("durabilityPosition", "right") == "left"))
        }
        "keystrokes" => Some(Body::Keys {
            mouse: s.flag("showMouse", true),
            space: s.flag("showSpace", true),
            cps: s.flag("showCps", false),
            idle: s.color("idleColor", argb(0x70000000)),
            pressed: s.color("pressedColor", argb(0xC0FFFFFF)),
            pressed_text: s.color("pressedTextColor", argb(0xFF000000)),
        }),
        _ => None,
    }
}

/// Lays out text in the element's color, or a rainbow across the letters.
fn job(text: &str, font: FontId, color: Color32, rainbow: bool) -> LayoutJob {
    let mut job = LayoutJob::default();
    if !rainbow {
        job.append(text, 0.0, TextFormat::simple(font, color));
        return job;
    }
    let n = text.chars().count().max(1) as f32;
    for (i, ch) in text.chars().enumerate() {
        let c = egui::ecolor::Hsva::new(i as f32 / n, 0.75, 1.0, 1.0);
        job.append(&ch.to_string(), 0.0, TextFormat::simple(font.clone(), Color32::from(c)));
    }
    job
}

/// The text shadow color the game uses: a quarter of the brightness.
fn shadow_of(c: Color32) -> Color32 {
    Color32::from_rgba_unmultiplied(c.r() / 4, c.g() / 4, c.b() / 4, c.a())
}

/// Content size in GUI pixels (before scale and inset), and a painter for it at an origin with
/// `k` preview pixels per GUI pixel.
fn content_size(ui: &Ui, b: &Body, look: &Look, font: &FontId) -> Vec2 {
    match b {
        Body::Text(lines) => {
            let w = lines.iter().map(|(l, _)| text_width(ui, &format!("{}{l}{}", look.open, look.close), font)).fold(0.0, f32::max);
            vec2(w, lines.len() as f32 * 10.0 - 1.0)
        }
        Body::Armor(rows, horizontal, _) => {
            let widths: Vec<f32> = rows.iter().map(|(t, _)| text_width(ui, t, font)).collect();
            if *horizontal {
                let w: f32 = widths.iter().map(|w| if *w > 0.0 { 18.0 + w } else { 16.0 }).sum::<f32>() + 4.0 * (rows.len().saturating_sub(1)) as f32;
                vec2(w, 16.0)
            } else {
                let widest = widths.iter().cloned().fold(0.0, f32::max);
                vec2(if widest > 0.0 { 18.0 + widest } else { 16.0 }, rows.len() as f32 * 17.0 - 1.0)
            }
        }
        Body::Keys { mouse, space, .. } => vec2(56.0, 37.0 + if *mouse { 19.0 } else { 0.0 } + if *space { 11.0 } else { 0.0 }),
        Body::Map(size) => vec2(*size, *size),
    }
}

/// Width in GUI pixels of text in the 9-pixel font (font is the 1-GUI-pixel-per-unit font).
fn text_width(ui: &Ui, text: &str, font: &FontId) -> f32 {
    if text.is_empty() {
        return 0.0;
    }
    ui.painter().layout_no_wrap(text.to_string(), font.clone(), Color32::WHITE).size().x
}

fn paint_text(painter: &egui::Painter, at: egui::Pos2, text: &str, font: &FontId, color: Color32, rainbow: bool, shadow: bool, k: f32) {
    if shadow {
        let g = painter.layout_job(job(text, font.clone(), shadow_of(color), false));
        painter.galley(at + vec2(k, k), g, Color32::BLACK);
    }
    let g = painter.layout_job(job(text, font.clone(), color, rainbow));
    painter.galley(at, g, color);
}

fn paint_body(ui: &Ui, painter: &egui::Painter, origin: egui::Pos2, b: &Body, look: &Look, k: f32, base: &FontId) {
    let font = FontId::new(base.size * k, base.family.clone());
    let at = |x: f32, y: f32| origin + vec2(x * k, y * k);
    match b {
        Body::Text(lines) => {
            let texts: Vec<String> = lines.iter().map(|(l, _)| format!("{}{l}{}", look.open, look.close)).collect();
            let widths: Vec<f32> = texts.iter().map(|t| text_width(ui, t, base)).collect();
            let widest = widths.iter().cloned().fold(0.0, f32::max);
            for (i, (t, (_, c))) in texts.iter().zip(lines).enumerate() {
                let x = match look.align {
                    1 => (widest - widths[i]) / 2.0,
                    2 => widest - widths[i],
                    _ => 0.0,
                };
                let color = c.unwrap_or(look.text);
                paint_text(painter, at(x, i as f32 * 10.0), t, &font, color, look.rainbow && c.is_none(), look.shadow, k);
            }
        }
        Body::Armor(rows, horizontal, text_left) => {
            let widths: Vec<f32> = rows.iter().map(|(t, _)| text_width(ui, t, base)).collect();
            let widest = widths.iter().cloned().fold(0.0, f32::max);
            let mut x = 0.0;
            for (i, (t, c)) in rows.iter().enumerate() {
                let tw = widths[i];
                let (icon_x, icon_y, text_x, text_y) = if *horizontal {
                    let r = if *text_left { (x + if tw > 0.0 { tw + 2.0 } else { 0.0 }, 0.0, x, 4.0) } else { (x, 0.0, x + 18.0, 4.0) };
                    x += if tw > 0.0 { 18.0 + tw } else { 16.0 } + 4.0;
                    r
                } else if *text_left {
                    (if widest > 0.0 { widest + 2.0 } else { 0.0 }, i as f32 * 17.0, widest - tw, i as f32 * 17.0 + 4.0)
                } else {
                    (0.0, i as f32 * 17.0, 18.0, i as f32 * 17.0 + 4.0)
                };
                // A diamond-colored item tile stands in for the item icon.
                let icon = Rect::from_min_size(at(icon_x + 2.0, icon_y + 2.0), Vec2::splat(12.0 * k));
                painter.rect_filled(icon, 2.0 * k, Color32::from_rgb(78, 205, 196));
                painter.rect_stroke(icon, 2.0 * k, Stroke::new(k, Color32::from_rgb(28, 90, 88)));
                if !t.is_empty() {
                    paint_text(painter, at(text_x, text_y), t, &font, c.unwrap_or(look.text), look.rainbow && c.is_none(), look.shadow, k);
                }
            }
        }
        Body::Keys { mouse, space, cps, idle, pressed, pressed_text } => {
            const KEY: f32 = 18.0;
            let key = |x: f32, y: f32, w: f32, h: f32, label: &str, held: bool| {
                painter.rect_filled(Rect::from_min_size(at(x, y), vec2(w * k, h * k)), 0.0, if held { *pressed } else { *idle });
                if !label.is_empty() {
                    let lw = text_width(ui, label, base);
                    let c = if held { *pressed_text } else { look.text };
                    paint_text(painter, at(x + (w - lw) / 2.0, y + (h - 8.0) / 2.0), label, &font, c, look.rainbow && !held, look.shadow && !held, k);
                }
            };
            // W shown held, so the pressed colors are visible too.
            key(19.0, 0.0, KEY, KEY, "W", true);
            key(0.0, 19.0, KEY, KEY, "A", false);
            key(19.0, 19.0, KEY, KEY, "S", false);
            key(38.0, 19.0, KEY, KEY, "D", false);
            let mut y = 38.0;
            if *mouse {
                key(0.0, y, 27.0, KEY, if *cps { "" } else { "LMB" }, false);
                key(28.0, y, 28.0, KEY, if *cps { "" } else { "RMB" }, false);
                if *cps {
                    let small = FontId::new(font.size * 0.6, font.family.clone());
                    for (x, top, bottom) in [(0.0, "LMB", "9 CPS"), (28.0, "RMB", "4 CPS")] {
                        paint_text(painter, at(x + 13.5 - text_width(ui, top, base) / 2.0, y + 2.0), top, &font, look.text, look.rainbow, look.shadow, k);
                        let sw = text_width(ui, bottom, base) * 0.6;
                        paint_text(painter, at(x + 13.5 - sw / 2.0, y + 11.0), bottom, &small, look.text, false, false, k);
                    }
                }
                y += 19.0;
            }
            if *space {
                painter.rect_filled(Rect::from_min_size(at(0.0, y), vec2(56.0 * k, 10.0 * k)), 0.0, *idle);
                painter.rect_filled(Rect::from_min_size(at(18.0, y + 5.0), vec2(20.0 * k, k)), 0.0, look.text);
            }
        }
        Body::Map(size) => {
            let r = Rect::from_min_size(at(0.0, 0.0), vec2(size * k, size * k));
            painter.rect_filled(r, 0.0, Color32::from_rgb(70, 104, 52));
            painter.rect_filled(Rect::from_min_size(at(size * 0.55, size * 0.1), vec2(size * 0.3 * k, size * 0.25 * k)), 0.0, Color32::from_rgb(52, 92, 150));
            painter.rect_filled(Rect::from_min_size(at(size * 0.1, size * 0.6), vec2(size * 0.35 * k, size * 0.2 * k)), 0.0, Color32::from_rgb(98, 132, 66));
            painter.rect_stroke(r, 0.0, Stroke::new(k, Color32::from_black_alpha(160)));
            painter.circle_filled(r.center(), 2.0 * k, Color32::WHITE);
            painter.circle_filled(r.center() + vec2(size * 0.2 * k, -size * 0.15 * k), 1.5 * k, Color32::from_rgb(255, 85, 85));
        }
    }
}

/// What the preview shows besides the elements, and which element is picked.
pub struct View {
    pub snap: bool,
    pub grid: bool,
    pub safe: bool,
    /// The picked mod's id.
    pub selected: &'static str,
}

pub struct Outcome {
    /// An element moved (the profile changed).
    pub changed: bool,
    /// A drag began this frame (the moment to remember the layout for undo).
    pub drag_started: bool,
    /// HUD elements drawn.
    pub on_screen: usize,
    /// The picked element's size in percent of the screen, when it is on screen.
    pub selected_size: Option<Vec2>,
}

struct El {
    id: &'static str,
    name: &'static str,
    body: Body,
    look: Look,
    rect: Rect,
    k: f32,
    pos: (f64, f64),
}

/// Distance in preview pixels within which a dragged element snaps.
const SNAP: f32 = 5.0;

/// Moves `min` (an element of `size`) onto the nearest screen edge, center or other element's
/// edge within [`SNAP`]. Returns the new position and the guide lines (x, y) it snapped to.
fn snap(min: Pos2, size: Vec2, screen: Rect, others: &[Rect]) -> (Pos2, Option<f32>, Option<f32>) {
    let axis = |v: f32, len: f32, lo: f32, mid: f32, hi: f32, edges: &mut dyn Iterator<Item = (f32, f32, f32)>| -> (f32, Option<f32>) {
        // Candidates: (value for the element's min, guide line).
        let mut best: Option<(f32, f32, f32)> = None; // (distance, value, guide)
        let mut consider = |value: f32, guide: f32| {
            let d = (value - v).abs();
            if d <= SNAP && best.map_or(true, |b| d < b.0) {
                best = Some((d, value, guide));
            }
        };
        consider(lo, lo);
        consider(mid - len / 2.0, mid);
        consider(hi - len, hi);
        for (a, c, b) in edges {
            consider(a, a);
            consider(b - len, b);
            consider(c - len / 2.0, c);
            consider(b, b);
            consider(a - len, a);
        }
        match best {
            Some((_, value, guide)) => (value, Some(guide)),
            None => (v, None),
        }
    };
    let (x, gx) = axis(min.x, size.x, screen.left(), screen.center().x, screen.right(), &mut others.iter().map(|o| (o.left(), o.center().x, o.right())));
    let (y, gy) = axis(min.y, size.y, screen.top(), screen.center().y, screen.bottom(), &mut others.iter().map(|o| (o.top(), o.center().y, o.bottom())));
    (pos2(x, y), gx, gy)
}

fn dashed_rect(painter: &egui::Painter, r: Rect, stroke: Stroke) {
    let pts = [r.left_top(), r.right_top(), r.right_bottom(), r.left_bottom(), r.left_top()];
    painter.extend(Shape::dashed_line(&pts, stroke, 3.0, 3.0));
}

pub fn hud_preview(ui: &mut Ui, prof: &mut Profile, p: &Palette, view: &mut View) -> Outcome {
    let w = ui.available_width();
    let (rect, _) = ui.allocate_exact_size(vec2(w, (w * 9.0 / 16.0).round()), Sense::hover());
    let painter = ui.painter().clone();
    scenery(&painter, rect, prof, p);
    let screen = painter.with_clip_rect(rect.intersect(painter.clip_rect()));
    if view.grid {
        for i in 1..16 {
            let x = rect.left() + rect.width() * i as f32 / 16.0;
            screen.vline(x, rect.y_range(), Stroke::new(1.0_f32, white(26)));
        }
        for i in 1..9 {
            let y = rect.top() + rect.height() * i as f32 / 9.0;
            screen.hline(rect.x_range(), y, Stroke::new(1.0_f32, white(26)));
        }
    }
    if view.safe {
        let safe = rect.shrink2(rect.size() * 0.04);
        dashed_rect(&screen, safe, Stroke::new(1.0_f32, white(128)));
        screen.text(safe.left_bottom() + vec2(6.0, -4.0), egui::Align2::LEFT_BOTTOM, "Safe area", theme::regular(10.0), white(217));
    }

    // One GUI pixel in preview pixels: the game's 240-pixel-high GUI on this preview.
    let unit = rect.height() / 240.0 * 0.95;
    // The 9-pixel game font at one preview pixel per GUI pixel; scaled per element when drawn.
    let base = theme::semibold(9.0);
    let mut v = catalog::to_value(prof);
    let hud_color = hex_color(prof.hud.color.as_str()).unwrap_or(Color32::WHITE);
    let hud_shadow = prof.hud.shadow;
    let mut els: Vec<El> = Vec::new();
    for m in catalog::MODS {
        let Some((dx, dy)) = m.hud else { continue };
        if !m.enabled(&v) {
            continue;
        }
        let sec = Sec(&v[m.id]);
        let Some(b) = body(m.id, &sec) else { continue };
        let look = Look::read(&sec, hud_color, hud_shadow, if m.id == "toggleSprint" { "square" } else { "none" });
        let inset = look.inset();
        let content = content_size(ui, &b, &look, &base);
        let k = unit * look.scale;
        let size = (content + Vec2::splat(2.0 * inset)) * k;
        let (x, y) = (sec.num("x", dx), sec.num("y", dy));
        els.push(El { id: m.id, name: m.name, body: b, look, rect: place(rect, x, y, size), k, pos: (x, y) });
    }

    let mut out = Outcome { changed: false, drag_started: false, on_screen: els.len(), selected_size: None };
    let (mut guide_x, mut guide_y) = (None, None);
    for i in 0..els.len() {
        let id = ui.id().with(("hud", els[i].id));
        let resp = ui.interact(els[i].rect, id, Sense::click_and_drag());
        if resp.clicked() || resp.drag_started() {
            view.selected = els[i].id;
        }
        if resp.drag_started() {
            out.drag_started = true;
            if let Some(ptr) = resp.interact_pointer_pos() {
                let grab = ptr - els[i].rect.min;
                ui.data_mut(|d| d.insert_temp(id, grab));
            }
        }
        if resp.dragged() {
            if let Some(ptr) = resp.interact_pointer_pos() {
                let grab: Vec2 = ui.data(|d| d.get_temp(id)).unwrap_or_default();
                let size = els[i].rect.size();
                let max = (rect.max - size).max(rect.min);
                let mut min = (ptr - grab).clamp(rect.min, max);
                if view.snap {
                    let others: Vec<Rect> = els.iter().enumerate().filter(|(j, _)| *j != i).map(|(_, e)| e.rect).collect();
                    let (snapped, gx, gy) = snap(min, size, rect, &others);
                    min = snapped.clamp(rect.min, max);
                    (guide_x, guide_y) = (gx, gy);
                }
                let x = (((min.x - rect.left()) / rect.width() * 100.0) as f64 * 10.0).round() / 10.0;
                let y = (((min.y - rect.top()) / rect.height() * 100.0) as f64 * 10.0).round() / 10.0;
                if (x, y) != els[i].pos {
                    catalog::set(&mut v, els[i].id, "x", x.into());
                    catalog::set(&mut v, els[i].id, "y", y.into());
                    els[i].pos = (x, y);
                    els[i].rect = place(rect, x, y, size);
                    out.changed = true;
                }
            }
        }
        resp.on_hover_cursor(egui::CursorIcon::Grab);
    }

    let mut tag = None;
    if let Some(el) = els.iter().find(|e| e.id == view.selected) {
        out.selected_size = Some(el.rect.size() / rect.size() * 100.0);
    }
    for el in &els {
        let r = el.rect;
        if let Some(bg) = el.look.background {
            painter.rect_filled(r, 0.0, bg);
        }
        if let Some((c, bw, rainbow)) = el.look.border {
            let c = if rainbow { Color32::from(egui::ecolor::Hsva::new(0.6, 0.75, 1.0, c.a() as f32 / 255.0)) } else { c };
            painter.rect_stroke(r.shrink(bw * el.k / 2.0), 0.0, Stroke::new(bw * el.k, c));
        }
        let inset = el.look.inset();
        // Not clipped: scaled text can run a pixel past its measured box, as in the game.
        paint_body(ui, &painter, r.min + Vec2::splat(inset * el.k), &el.body, &el.look, el.k, &base);
        let outline = r.expand(2.0);
        if el.id == view.selected {
            screen.rect_stroke(outline, 1.0, Stroke::new(1.0_f32, p.c));
            for c in [outline.left_top(), outline.right_top(), outline.left_bottom(), outline.right_bottom()] {
                let h = Rect::from_center_size(c, Vec2::splat(5.0));
                screen.rect_filled(h, 0.0, Color32::WHITE);
                screen.rect_stroke(h, 0.0, Stroke::new(1.0_f32, p.c));
            }
            tag = Some((outline, format!("{} · {:.1}, {:.1}", el.name, el.pos.0, el.pos.1)));
        } else {
            dashed_rect(&screen, outline, Stroke::new(1.0_f32, white(77)));
        }
    }
    let guide = Stroke::new(1.0_f32, theme::mul_alpha(p.c, 0.85));
    if let Some(x) = guide_x {
        screen.extend(Shape::dashed_line(&[pos2(x, rect.top()), pos2(x, rect.bottom())], guide, 4.0, 3.0));
    }
    if let Some(y) = guide_y {
        screen.extend(Shape::dashed_line(&[pos2(rect.left(), y), pos2(rect.right(), y)], guide, 4.0, 3.0));
    }
    if let Some((r, text)) = tag {
        let galley = screen.layout_no_wrap(text, theme::semibold(10.0), p.ink);
        let size = galley.size() + vec2(12.0, 4.0);
        let below = r.center().y < rect.center().y;
        let mut min = if below { pos2(r.left(), r.bottom() + 5.0) } else { pos2(r.left(), r.top() - 5.0 - size.y) };
        min.x = min.x.min(rect.right() - size.x - 4.0).max(rect.left() + 4.0);
        let pill = Rect::from_min_size(min, size);
        theme::glow(&screen, pill, 4.0, p.glow, 14.0);
        screen.rect_filled(pill, 4.0, p.c);
        screen.galley(pill.min + vec2(6.0, 2.0), galley, p.ink);
    }
    if out.changed {
        if let Ok(updated) = serde_json::from_value(v) {
            *prof = updated;
        }
    }
    painter.rect_stroke(rect, 12.0, Stroke::new(1.0_f32, white(31)));
    out
}

/// An element's rect from its position (percent of the screen, kept inside it).
fn place(rect: Rect, x: f64, y: f64, size: Vec2) -> Rect {
    let max_x = ((rect.width() - size.x) / rect.width() * 100.0).max(0.0) as f64;
    let max_y = ((rect.height() - size.y) / rect.height() * 100.0).max(0.0) as f64;
    Rect::from_min_size(pos2(rect.left() + x.clamp(0.0, max_x) as f32 / 100.0 * rect.width(), rect.top() + y.clamp(0.0, max_y) as f32 / 100.0 * rect.height()), size)
}

/// Sky, hills, ground, another player, crosshair, health, hunger, XP and the hotbar.
fn scenery(painter: &egui::Painter, rect: Rect, prof: &Profile, p: &Palette) {
    let r = 12.0;
    theme::glow(painter, rect.translate(vec2(0.0, 18.0)), r, Color32::from_black_alpha(115), 50.0);
    theme::glow(painter, rect, r, p.soft_glow, 36.0);
    let (w, h) = (rect.width(), rect.height());
    let at = |x: f32, y: f32| pos2(rect.left() + w * x, rect.top() + h * y);
    let rgb = |hex: u32| Color32::from_rgb((hex >> 16) as u8, (hex >> 8) as u8, hex as u8);
    theme::v_gradient(painter, rect, r, r, |t| theme::stops(t, &[(0.0, rgb(0x4f7fc4)), (0.38, rgb(0x86b0e2)), (0.53, rgb(0xc4d9ef)), (1.0, rgb(0xc4d9ef))]));
    let band = |bottom: f32, height: f32| Rect::from_min_max(at(0.0, 1.0 - bottom - height), at(1.0, 1.0 - bottom));
    let steps = |bx: Rect, pts: &[(f32, f32)], color: Color32| {
        for s in pts.windows(2) {
            let ((x0, y0), (x1, y1)) = (s[0], s[1]);
            if (y0 - y1).abs() < 0.01 && x1 > x0 {
                painter.rect_filled(Rect::from_min_max(pos2(bx.left() + bx.width() * x0 / 100.0, bx.top() + bx.height() * y0 / 100.0), pos2(bx.left() + bx.width() * x1 / 100.0 + 0.5, bx.bottom())), 0.0, color);
            }
        }
    };
    steps(band(0.47, 0.13), &[
        (0.0, 100.0), (0.0, 60.0), (6.0, 60.0), (6.0, 40.0), (12.0, 40.0), (12.0, 55.0), (20.0, 55.0), (20.0, 30.0), (27.0, 30.0), (27.0, 50.0), (35.0, 50.0), (35.0, 20.0),
        (42.0, 20.0), (42.0, 45.0), (50.0, 45.0), (50.0, 35.0), (58.0, 35.0), (58.0, 55.0), (66.0, 55.0), (66.0, 25.0), (74.0, 25.0), (74.0, 48.0), (82.0, 48.0), (82.0, 38.0),
        (90.0, 38.0), (90.0, 58.0), (100.0, 58.0), (100.0, 100.0),
    ], rgb(0x8197b1));
    steps(band(0.47, 0.06), &[
        (0.0, 100.0), (0.0, 40.0), (4.0, 40.0), (4.0, 10.0), (9.0, 10.0), (9.0, 50.0), (15.0, 50.0), (15.0, 0.0), (19.0, 0.0), (19.0, 45.0), (28.0, 45.0), (28.0, 20.0),
        (33.0, 20.0), (33.0, 60.0), (44.0, 60.0), (44.0, 30.0), (49.0, 30.0), (49.0, 55.0), (61.0, 55.0), (61.0, 5.0), (66.0, 5.0), (66.0, 45.0), (75.0, 45.0), (75.0, 25.0),
        (81.0, 25.0), (81.0, 50.0), (90.0, 50.0), (90.0, 15.0), (95.0, 15.0), (95.0, 45.0), (100.0, 45.0), (100.0, 100.0),
    ], rgb(0x3d5b36));
    let ground = band(0.0, 0.47);
    theme::v_gradient(painter, ground, 0.0, r, |t| theme::stops(t, &[(0.0, rgb(0x5f8f3c)), (0.35, rgb(0x4a7531)), (1.0, rgb(0x34561f))]));
    // The ground's block grid, in perspective.
    {
        let clip = painter.with_clip_rect(Rect::from_min_max(ground.min + vec2(2.0, 0.0), ground.max - vec2(2.0, r * 0.5)).intersect(painter.clip_rect()));
        let stroke = Stroke::new(1.0_f32, Color32::from_black_alpha(43));
        let (d, cell) = (420.0_f32, 30.0 * w / 640.0);
        let (sin, cos) = (60f32.to_radians().sin(), 60f32.to_radians().cos());
        let depth = ground.height() * 1.5;
        let project = |u: f32, v: f32| {
            let k = d / (d - v * sin);
            pos2(ground.center().x + u * k, ground.top() + v * cos * k)
        };
        let half = ground.width() * 1.1;
        let mut v = 0.0;
        while v <= depth {
            clip.add(Shape::line_segment([project(-half, v), project(half, v)], stroke));
            v += cell;
        }
        let mut u = -half;
        while u <= half {
            clip.add(Shape::line_segment([project(u, 0.0), project(u, depth)], stroke));
            u += cell;
        }
    }
    // Another player, with a nametag.
    let body = Rect::from_min_max(at(0.57, 1.0 - 0.39 - 0.17), at(0.60, 1.0 - 0.39));
    let part = |top: f32, height: f32, width: f32, color: u32| {
        let pw = body.width() * width;
        painter.rect_filled(Rect::from_min_size(pos2(body.center().x - pw / 2.0, body.top() + body.height() * top), vec2(pw, body.height() * height)), 0.0, rgb(color));
    };
    part(0.0, 0.24, 0.72, 0xc49a74);
    part(0.24, 0.38, 1.0, 0x2f6f8f);
    part(0.62, 0.38, 0.72, 0x393f8c);
    let name = painter.layout_no_wrap("Opponent".into(), theme::semibold(9.0), Color32::WHITE);
    let tag = Rect::from_min_size(pos2(body.center().x - name.size().x / 2.0 - 4.0, body.top() - name.size().y - 6.0), name.size() + vec2(8.0, 2.0));
    painter.rect_filled(tag, 0.0, Color32::from_black_alpha(82));
    painter.galley(tag.min + vec2(4.0, 1.0), name, Color32::WHITE);
    // Crosshair.
    let c = rect.center();
    painter.line_segment([c - vec2(7.0, 0.0), c + vec2(7.0, 0.0)], Stroke::new(2.0_f32, white(217)));
    painter.line_segment([c - vec2(0.0, 7.0), c + vec2(0.0, 7.0)], Stroke::new(2.0_f32, white(217)));
    // Health and hunger, XP, hotbar.
    let bar_l = rect.left() + w * 0.30;
    let bar_w = w * 0.40;
    let cell = (bar_w * 0.46 - 9.0 * 2.0) / 10.0;
    let row_y = rect.bottom() - h * 0.136 - cell;
    for i in 0..10 {
        let x = bar_l + i as f32 * (cell + 2.0);
        let heart = Rect::from_min_size(pos2(x, row_y), Vec2::splat(cell));
        painter.rect_filled(heart, 0.0, if i < 8 { rgb(0xd9283e) } else { Color32::from_black_alpha(115) });
        let food = Rect::from_min_size(pos2(bar_l + bar_w - (10 - i) as f32 * (cell + 2.0) + 2.0, row_y), Vec2::splat(cell));
        painter.rect_filled(food, 0.0, rgb(0xb8742c));
    }
    let xp = Rect::from_min_size(pos2(bar_l, rect.bottom() - h * 0.116 - h * 0.011), vec2(bar_w, h * 0.011));
    painter.rect_filled(xp, 0.0, Color32::from_black_alpha(140));
    painter.rect_filled(Rect::from_min_size(xp.min, vec2(bar_w * 0.62, xp.height())), 0.0, rgb(0x7ed43a));
    let hb = Rect::from_min_size(pos2(bar_l, rect.bottom() - h * 0.02 - h * 0.086), vec2(bar_w, h * 0.086));
    painter.rect_filled(hb, 0.0, Color32::from_rgba_unmultiplied(40, 40, 40, 140));
    painter.rect_stroke(hb, 0.0, Stroke::new(2.0_f32, Color32::from_black_alpha(153)));
    let slot = hb.width() / 9.0;
    for i in 0..9 {
        let s = Rect::from_min_size(pos2(hb.left() + slot * i as f32, hb.top()), vec2(slot, hb.height()));
        if i > 0 {
            painter.vline(s.left(), s.y_range(), Stroke::new(1.0_f32, white(38)));
        }
        let item = match i {
            0 => None,
            1 => Some((rgb(0x1f8a78), true)),
            2 => Some((rgb(0x7cafc6), false)),
            _ => Some((rgb(0xf2445e), false)),
        };
        match item {
            None => {
                painter.line_segment([s.center() + vec2(-slot * 0.3, slot * 0.2), s.center() + vec2(slot * 0.3, -slot * 0.2)], Stroke::new(slot * 0.12, rgb(0x6fe3e1)));
            }
            Some((color, round)) => {
                let size = if round { vec2(slot * 0.42, slot * 0.42) } else { vec2(slot * 0.44, hb.height() * 0.5) };
                painter.rect_filled(Rect::from_center_size(s.center(), size), if round { size.x / 2.0 } else { size.x * 0.4 }, color);
            }
        }
    }
    painter.rect_stroke(Rect::from_min_size(hb.min, vec2(slot, hb.height())).expand(1.0), 0.0, Stroke::new(2.0_f32, Color32::WHITE));
    if prof.waypoints.enabled {
        let m = at(0.70, 0.36);
        theme::icons::paint(painter, Icon::Pin, Rect::from_center_size(m, Vec2::splat(18.0)), p.c);
        let label = if prof.waypoints.show_distance { "Base · 31 m" } else { "Base" };
        painter.text(m + vec2(0.0, 16.0), egui::Align2::CENTER_CENTER, label, theme::semibold(10.0), Color32::WHITE);
    }
}
