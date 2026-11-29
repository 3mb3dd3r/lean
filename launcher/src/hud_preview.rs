//! The HUD preview on the Profiles page: a sketch of the game screen with every HUD mod the
//! profile has on, drawn with its look (scale, text color or rainbow, shadow, brackets,
//! alignment, background, border, padding) the way the client draws it. Elements can be dragged.
//! Sizes are in the game's GUI pixels (a 9-pixel font) scaled to the preview.

use crate::profile::Profile;
use crate::theme::{self, icons::Icon, white, Palette};
use eframe::egui::{self, pos2, text::LayoutJob, vec2, Color32, FontId, Rect, Sense, Stroke, TextFormat, Ui, Vec2};
use serde_json::Value;

/// HUD elements: profile section, on by default, default position (percent of the screen).
const ELEMENTS: &[(&str, bool, f64, f64)] = &[
    ("toggleSprint", true, 0.5, 1.0),
    ("cps", true, 0.5, 5.0),
    ("coords", true, 0.5, 9.5),
    ("potCounter", true, 0.5, 18.0),
    ("itemCounter", false, 0.5, 22.5),
    ("armorStatus", true, 100.0, 60.0),
    ("potionEffects", true, 100.0, 12.0),
    ("keystrokes", false, 0.5, 37.0),
    ("fps", false, 100.0, 1.0),
    ("ping", false, 100.0, 5.0),
];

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
    }
}

pub fn hud_preview(ui: &mut Ui, prof: &mut Profile, p: &Palette) -> bool {
    let w = ui.available_width();
    let (rect, _) = ui.allocate_exact_size(vec2(w, (w * 9.0 / 16.0).round()), Sense::hover());
    let painter = ui.painter().clone();
    scenery(&painter, rect, w, prof, p);

    // One GUI pixel in preview pixels: the game's 240-pixel-high GUI on this preview.
    let unit = rect.height() / 240.0 * 0.95;
    // The 9-pixel game font at one preview pixel per GUI pixel; scaled per element when drawn.
    let base = theme::semibold(9.0);
    let mut v = match serde_json::to_value(&*prof) {
        Ok(v) => v,
        Err(_) => return false,
    };
    let hud_color = hex_color(prof.hud.color.as_str()).unwrap_or(Color32::WHITE);
    let hud_shadow = prof.hud.shadow;
    let mut changed = false;
    for (i, &(id, on_default, dx, dy)) in ELEMENTS.iter().enumerate() {
        let sec = Sec(&v[id]);
        if !sec.flag("enabled", on_default) {
            continue;
        }
        let Some(b) = body(id, &sec) else { continue };
        let look = Look::read(&sec, hud_color, hud_shadow, if id == "toggleSprint" { "square" } else { "none" });
        let inset = look.inset();
        let content = content_size(ui, &b, &look, &base);
        let k = unit * look.scale;
        let size = (content + Vec2::splat(2.0 * inset)) * k;
        let (mut x, mut y) = (sec.num("x", dx), sec.num("y", dy));
        let max_x = ((rect.width() - size.x) / rect.width() * 100.0).max(0.0) as f64;
        let max_y = ((rect.height() - size.y) / rect.height() * 100.0).max(0.0) as f64;
        let place = |x: f64, y: f64| Rect::from_min_size(pos2(rect.left() + x.min(max_x) as f32 / 100.0 * rect.width(), rect.top() + y.min(max_y) as f32 / 100.0 * rect.height()), size);
        let resp = ui.interact(place(x, y), ui.id().with(("hud", i)), Sense::drag());
        if resp.dragged() {
            let d = resp.drag_delta();
            x = (((x + (d.x / rect.width() * 100.0) as f64).clamp(0.0, max_x)) * 10.0).round() / 10.0;
            y = (((y + (d.y / rect.height() * 100.0) as f64).clamp(0.0, max_y)) * 10.0).round() / 10.0;
            if let Some(s) = v[id].as_object_mut() {
                s.insert("x".into(), x.into());
                s.insert("y".into(), y.into());
            } else {
                v[id] = serde_json::json!({ "x": x, "y": y });
            }
            changed = true;
        }
        let el = place(x, y);
        if let Some(bg) = look.background {
            painter.rect_filled(el, 0.0, bg);
        }
        if let Some((c, bw, rainbow)) = look.border {
            let c = if rainbow { Color32::from(egui::ecolor::Hsva::new(0.6, 0.75, 1.0, c.a() as f32 / 255.0)) } else { c };
            painter.rect_stroke(el.shrink(bw * k / 2.0), 0.0, Stroke::new(bw * k, c));
        }
        paint_body(ui, &painter, el.min + Vec2::splat(inset * k), &b, &look, k, &base);
        if resp.hovered() || resp.dragged() {
            painter.rect_stroke(el.expand(2.0), 2.0, Stroke::new(1.0_f32, white(200)));
        }
        resp.on_hover_cursor(egui::CursorIcon::Grab);
    }
    if changed {
        if let Ok(updated) = serde_json::from_value(v) {
            *prof = updated;
        }
    }
    painter.rect_stroke(rect, 16.0, Stroke::new(1.0_f32, white(40)));
    // The hint sits under the preview, where it covers no element.
    ui.add_space(4.0);
    ui.label(egui::RichText::new("Drag to move. In game, Right Shift opens the layout editor and each mod's settings (scale, colors, background...).").size(12.0).color(theme::TEXT_3));
    changed
}

/// Sky, ground, crosshair, hotbar and a waypoint marker.
fn scenery(painter: &egui::Painter, rect: Rect, w: f32, prof: &Profile, p: &Palette) {
    theme::glow(painter, rect, 16.0, Color32::from_black_alpha(120), 40.0);
    theme::glow(painter, rect, 16.0, theme::mul_alpha(p.soft_glow, 0.35), 24.0);
    let horizon = rect.top() + rect.height() * 0.47;
    let sky = Rect::from_min_max(rect.min, pos2(rect.right(), horizon));
    let ground = Rect::from_min_max(pos2(rect.left(), horizon), rect.max);
    painter.rect_filled(sky, egui::Rounding { nw: 16.0, ne: 16.0, sw: 0.0, se: 0.0 }, Color32::from_rgb(52, 74, 106));
    let sky_light = painter.with_clip_rect(sky.intersect(painter.clip_rect()));
    theme::radial(&sky_light, pos2(rect.center().x, horizon), vec2(rect.width() * 0.6, rect.height() * 0.45), Color32::from_rgba_unmultiplied(120, 160, 205, 150));
    painter.rect_filled(ground, egui::Rounding { nw: 0.0, ne: 0.0, sw: 16.0, se: 16.0 }, Color32::from_rgb(33, 45, 30));
    let stripes = 12;
    for i in (0..stripes).step_by(2) {
        let x0 = ground.left() + ground.width() * i as f32 / stripes as f32;
        let r = Rect::from_min_max(pos2(x0, horizon), pos2(x0 + ground.width() / stripes as f32, horizon + 6.0));
        painter.rect_filled(r, 0.0, Color32::from_black_alpha(40));
    }
    let c = rect.center();
    painter.line_segment([c - vec2(7.0, 0.0), c + vec2(7.0, 0.0)], Stroke::new(2.0_f32, white(200)));
    painter.line_segment([c - vec2(0.0, 7.0), c + vec2(0.0, 7.0)], Stroke::new(2.0_f32, white(200)));
    let hb = Rect::from_center_size(pos2(c.x, rect.bottom() - rect.height() * 0.08), vec2(w * 0.44, w * 0.44 / 9.0));
    painter.rect_filled(hb, 0.0, Color32::from_black_alpha(110));
    painter.rect_stroke(hb, 0.0, Stroke::new(2.0_f32, Color32::from_black_alpha(160)));
    for i in 1..9 {
        let x = hb.left() + hb.width() * i as f32 / 9.0;
        painter.line_segment([pos2(x, hb.top()), pos2(x, hb.bottom())], Stroke::new(1.0_f32, white(30)));
    }
    painter.rect_stroke(Rect::from_min_size(hb.min, vec2(hb.width() / 9.0, hb.height())).expand(1.0), 0.0, Stroke::new(2.0_f32, Color32::WHITE));
    if prof.waypoints.enabled {
        let m = pos2(rect.left() + w * 0.64, rect.top() + rect.height() * 0.36);
        theme::icons::paint(painter, Icon::Pin, Rect::from_center_size(m, Vec2::splat(20.0)), p.c);
        let label = if prof.waypoints.show_distance { "Base · 31 m" } else { "Base" };
        painter.text(m + vec2(0.0, 18.0), egui::Align2::CENTER_CENTER, label, theme::semibold(11.0), Color32::WHITE);
    }
}
