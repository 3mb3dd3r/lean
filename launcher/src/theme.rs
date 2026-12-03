//! The launcher's look: accent palettes, fonts, egui visuals, and the custom painting the
//! window uses (ambient gradients, glows, icons, the LEAN wordmark, switches).
//!
//! Everything here is drawn by egui itself. Nothing animates while the window is idle, so it
//! costs nothing between frames; the only continuous redraws are short hover animations.

use eframe::egui::{
    self, epaint, pos2, vec2, Color32, FontData, FontDefinitions, FontFamily, FontId, Mesh, Painter, Pos2, Rect,
    Response, Rounding, Sense, Shape, Stroke, TextStyle, TextureHandle, Ui, Vec2,
};

// ---------------------------------------------------------------- palette

pub const BG: Color32 = Color32::from_rgb(19, 19, 24);
/// How much of [`BG`] covers the acrylic backdrop (1.0 would hide it).
pub const GLASS_TINT: f32 = 0.7;
pub const TEXT: Color32 = Color32::from_rgb(244, 244, 246);
pub const TEXT_2: Color32 = Color32::from_rgb(161, 161, 170);
pub const TEXT_3: Color32 = Color32::from_rgb(141, 141, 151);
pub const GREEN: Color32 = Color32::from_rgb(61, 220, 132);
pub const AMBER: Color32 = Color32::from_rgb(245, 165, 36);
pub const ERROR: Color32 = Color32::from_rgb(255, 128, 140);

/// White at `a` (0 to 255) alpha.
pub const fn white(a: u8) -> Color32 {
    Color32::from_rgba_premultiplied(a, a, a, a)
}

/// The launcher's accent: any hue (Red, Blue and Purple are presets on the hue slider), or Mono.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Accent {
    /// Hue in degrees, 0..360.
    Hue(u16),
    Mono,
}

impl Accent {
    pub const RED: Accent = Accent::Hue(354);
    pub const PRESETS: [(&'static str, Accent); 4] =
        [("Red", Accent::RED), ("Blue", Accent::Hue(219)), ("Purple", Accent::Hue(265)), ("Mono", Accent::Mono)];

    /// From `launcher.json`: a preset name or `hue:<degrees>`; red when missing or unknown.
    pub fn from_name(s: Option<&str>) -> Self {
        let Some(s) = s else { return Accent::RED };
        if let Some(h) = s.strip_prefix("hue:").and_then(|h| h.trim().parse::<u16>().ok()) {
            return Accent::Hue(h % 360);
        }
        Self::PRESETS.iter().find(|(name, _)| name.eq_ignore_ascii_case(s)).map(|p| p.1).unwrap_or(Accent::RED)
    }
    pub fn name(self) -> String {
        match Self::PRESETS.iter().find(|p| p.1 == self) {
            Some((name, _)) => name.to_lowercase(),
            None => match self {
                Accent::Hue(h) => format!("hue:{h}"),
                Accent::Mono => "mono".into(),
            },
        }
    }
    pub fn palette(self) -> Palette {
        let rgba = Color32::from_rgba_unmultiplied;
        let Accent::Hue(h) = self else {
            return Palette {
                c: Color32::from_rgb(230, 230, 234),
                dark: Color32::from_rgb(58, 58, 66),
                deep: rgba(110, 110, 120, 90),
                btn_end: Color32::from_rgb(92, 92, 102),
                soft: rgba(255, 255, 255, 20),
                soft_glow: rgba(255, 255, 255, 20),
                glow: rgba(255, 255, 255, 56),
                icon: Color32::from_rgb(230, 230, 234),
                ink: Color32::from_rgb(11, 11, 13),
            };
        };
        // Saturation and value per shade, fitted to the original red.
        let c = hsv(h, 0.76, 1.0);
        let alpha = |color: Color32, a: u8| rgba(color.r(), color.g(), color.b(), a);
        // Bright hues (yellow, green, cyan) get dark text on solid accent fills.
        let luma = 0.299 * c.r() as f32 + 0.587 * c.g() as f32 + 0.114 * c.b() as f32;
        Palette {
            c,
            dark: hsv(h, 0.9, 0.48),
            deep: alpha(hsv(h, 0.9, 0.67), 140),
            btn_end: hsv(h, 0.84, 0.94),
            soft: alpha(c, 36),
            soft_glow: alpha(c, 46),
            glow: alpha(c, 115),
            icon: hsv(h, 0.58, 1.0),
            ink: if luma > 170.0 { Color32::from_rgb(11, 11, 13) } else { Color32::WHITE },
        }
    }
}

/// An sRGB colour from hue (degrees), saturation and value.
pub fn hsv(hue: u16, s: f32, v: f32) -> Color32 {
    let h = (hue % 360) as f32 / 60.0;
    let c = v * s;
    let x = c * (1.0 - (h % 2.0 - 1.0).abs());
    let (r, g, b) = match h as u8 {
        0 => (c, x, 0.0),
        1 => (x, c, 0.0),
        2 => (0.0, c, x),
        3 => (0.0, x, c),
        4 => (x, 0.0, c),
        _ => (c, 0.0, x),
    };
    let m = v - c;
    let byte = |f: f32| ((f + m) * 255.0).round() as u8;
    Color32::from_rgb(byte(r), byte(g), byte(b))
}

/// One accent's colours. Alpha colours are given unmultiplied above and stored premultiplied.
#[derive(Clone, Copy)]
pub struct Palette {
    pub c: Color32,
    pub dark: Color32,
    pub deep: Color32,
    pub btn_end: Color32,
    pub soft: Color32,
    pub soft_glow: Color32,
    pub glow: Color32,
    pub icon: Color32,
    /// Text on a solid accent fill.
    pub ink: Color32,
}

// ---------------------------------------------------------------- fonts and visuals

pub const LIGHT: &str = "light";
pub const SEMIBOLD: &str = "semibold";

pub fn semibold(size: f32) -> FontId {
    FontId::new(size, FontFamily::Name(SEMIBOLD.into()))
}
pub fn regular(size: f32) -> FontId {
    FontId::proportional(size)
}

/// Segoe UI from the Windows fonts folder (every Windows install has it; it is not bundled).
/// Falls back to egui's own font where a file is missing.
pub fn install_fonts(ctx: &egui::Context) {
    let mut defs = FontDefinitions::default();
    let dir = std::env::var_os("WINDIR").map(std::path::PathBuf::from).unwrap_or_else(|| "C:\\Windows".into()).join("Fonts");
    let mut load = |key: &str, file: &str| -> bool {
        match std::fs::read(dir.join(file)) {
            Ok(bytes) => {
                defs.font_data.insert(key.to_string(), FontData::from_owned(bytes));
                true
            }
            Err(_) => false,
        }
    };
    let regular = load("segoe", "segoeui.ttf");
    let light = load("segoe-light", "segoeuisl.ttf") || load("segoe-light", "segoeuil.ttf");
    let semi = load("segoe-semibold", "seguisb.ttf");
    let base = defs.families.get(&FontFamily::Proportional).cloned().unwrap_or_default();
    let with = |first: Option<&str>| -> Vec<String> {
        let mut v: Vec<String> = first.map(|f| vec![f.to_string()]).unwrap_or_default();
        v.extend(base.iter().cloned());
        v
    };
    if regular {
        defs.families.insert(FontFamily::Proportional, with(Some("segoe")));
    }
    let regular_or_none = regular.then_some("segoe");
    defs.families.insert(FontFamily::Name(LIGHT.into()), with(if light { Some("segoe-light") } else { regular_or_none }));
    defs.families.insert(FontFamily::Name(SEMIBOLD.into()), with(if semi { Some("segoe-semibold") } else { regular_or_none }));
    ctx.set_fonts(defs);
}

pub fn apply_style(ctx: &egui::Context, accent: Accent) {
    let p = accent.palette();
    let mut style = (*ctx.style()).clone();
    style.text_styles = [
        (TextStyle::Small, regular(11.5)),
        (TextStyle::Body, regular(13.0)),
        (TextStyle::Button, regular(12.5)),
        (TextStyle::Heading, semibold(20.0)),
        (TextStyle::Monospace, FontId::monospace(13.0)),
    ]
    .into();
    style.spacing.item_spacing = vec2(8.0, 8.0);
    style.spacing.button_padding = vec2(12.0, 6.0);
    style.spacing.interact_size.y = 30.0;
    style.spacing.slider_width = 260.0;
    style.spacing.scroll = egui::style::ScrollStyle::thin();

    let v = &mut style.visuals;
    *v = egui::Visuals::dark();
    v.override_text_color = None;
    v.panel_fill = Color32::TRANSPARENT;
    v.window_fill = Color32::from_rgb(18, 18, 22);
    v.window_stroke = Stroke::new(1.0_f32, white(26));
    v.window_rounding = Rounding::same(16.0);
    v.menu_rounding = Rounding::same(12.0);
    v.window_shadow = epaint::Shadow { offset: vec2(0.0, 18.0), blur: 50.0, spread: 0.0, color: Color32::from_black_alpha(150) };
    v.popup_shadow = epaint::Shadow { offset: vec2(0.0, 10.0), blur: 30.0, spread: 0.0, color: Color32::from_black_alpha(140) };
    v.extreme_bg_color = Color32::from_black_alpha(90);
    v.faint_bg_color = white(6);
    v.code_bg_color = white(8);
    v.hyperlink_color = p.icon;
    v.selection.bg_fill = mul_alpha(p.c, 0.55);
    v.selection.stroke = Stroke::new(1.0_f32, p.c);
    v.slider_trailing_fill = true;
    v.handle_shape = egui::style::HandleShape::Circle;
    let w = &mut v.widgets;
    let r = Rounding::same(8.0);
    w.noninteractive.bg_stroke = Stroke::new(1.0_f32, white(18));
    w.noninteractive.fg_stroke = Stroke::new(1.0_f32, Color32::from_rgb(214, 214, 220));
    w.noninteractive.rounding = r;
    w.inactive.bg_fill = white(14);
    w.inactive.weak_bg_fill = white(10);
    w.inactive.bg_stroke = Stroke::new(1.0_f32, white(30));
    w.inactive.fg_stroke = Stroke::new(1.0_f32, Color32::from_rgb(228, 228, 232));
    w.inactive.rounding = r;
    w.hovered.bg_fill = white(22);
    w.hovered.weak_bg_fill = white(18);
    w.hovered.bg_stroke = Stroke::new(1.0_f32, white(60));
    w.hovered.fg_stroke = Stroke::new(1.0_f32, TEXT);
    w.hovered.rounding = r;
    w.hovered.expansion = 0.0;
    w.active.bg_fill = white(30);
    w.active.weak_bg_fill = white(26);
    w.active.bg_stroke = Stroke::new(1.0_f32, p.c);
    w.active.fg_stroke = Stroke::new(1.0_f32, TEXT);
    w.active.rounding = r;
    w.active.expansion = 0.0;
    w.open = w.hovered;
    ctx.set_style(style);
}

pub fn mul_alpha(c: Color32, f: f32) -> Color32 {
    c.gamma_multiply(f)
}

fn lerp_color(a: Color32, b: Color32, t: f32) -> Color32 {
    let t = t.clamp(0.0, 1.0);
    let l = |x: u8, y: u8| (x as f32 + (y as f32 - x as f32) * t).round() as u8;
    Color32::from_rgba_premultiplied(l(a.r(), b.r()), l(a.g(), b.g()), l(a.b(), b.b()), l(a.a(), b.a()))
}


// ---------------------------------------------------------------- gradients and glow

/// A soft elliptical glow: `color` at the centre fading to nothing at `radius`.
pub fn radial(painter: &Painter, center: Pos2, radius: Vec2, color: Color32) {
    const SEG: usize = 48;
    const RINGS: [(f32, f32); 4] = [(0.0, 1.0), (0.35, 0.62), (0.7, 0.22), (1.0, 0.0)];
    let mut mesh = Mesh::default();
    mesh.colored_vertex(center, color);
    for &(r, k) in &RINGS[1..] {
        for i in 0..SEG {
            let a = i as f32 / SEG as f32 * std::f32::consts::TAU;
            mesh.colored_vertex(center + vec2(a.cos() * radius.x * r, a.sin() * radius.y * r), mul_alpha(color, k));
        }
    }
    for i in 0..SEG as u32 {
        let j = (i + 1) % SEG as u32;
        mesh.add_triangle(0, 1 + i, 1 + j);
        for ring in 0..2u32 {
            let a = 1 + ring * SEG as u32;
            let b = a + SEG as u32;
            mesh.add_triangle(a + i, a + j, b + i);
            mesh.add_triangle(a + j, b + j, b + i);
        }
    }
    painter.add(Shape::mesh(mesh));
}

/// Fills a rounded rect with a colour that varies left to right (`f(t)`, t from 0 to 1).
/// Built from thin vertical strips, so any curve works, not only linear blends.
pub fn h_gradient(painter: &Painter, rect: Rect, radius: f32, f: impl Fn(f32) -> Color32) {
    let r = radius.min(rect.height() / 2.0).min(rect.width() / 2.0);
    let mut xs: Vec<f32> = Vec::new();
    for i in 0..=8 {
        xs.push(rect.left() + r * i as f32 / 8.0);
    }
    let mid_steps = ((rect.width() - 2.0 * r) / 10.0).ceil().max(1.0) as usize;
    for i in 1..mid_steps {
        xs.push(rect.left() + r + (rect.width() - 2.0 * r) * i as f32 / mid_steps as f32);
    }
    for i in 0..=8 {
        xs.push(rect.right() - r + r * i as f32 / 8.0);
    }
    let inset = |x: f32| -> f32 {
        let dx = if x < rect.left() + r {
            rect.left() + r - x
        } else if x > rect.right() - r {
            x - (rect.right() - r)
        } else {
            0.0
        };
        r - (r * r - dx.min(r) * dx.min(r)).max(0.0).sqrt()
    };
    let mut mesh = Mesh::default();
    for &x in &xs {
        let c = f((x - rect.left()) / rect.width());
        let h = inset(x);
        mesh.colored_vertex(pos2(x, rect.top() + h), c);
        mesh.colored_vertex(pos2(x, rect.bottom() - h), c);
    }
    for i in 0..(xs.len() as u32 - 1) {
        let a = i * 2;
        mesh.add_triangle(a, a + 1, a + 2);
        mesh.add_triangle(a + 1, a + 3, a + 2);
    }
    painter.add(Shape::mesh(mesh));
}

/// A soft accent-coloured glow around `rect`.
pub fn glow(painter: &Painter, rect: Rect, radius: f32, color: Color32, blur: f32) {
    let shadow = epaint::Shadow { offset: Vec2::ZERO, blur, spread: 0.0, color };
    painter.add(shadow.as_shape(rect, radius));
}

/// The window's ambient background: near black with accent light from two corners.
/// With `glass` the base is see-through, so the blurred desktop behind tints the window.
pub fn background(painter: &Painter, screen: Rect, p: &Palette, glass: bool) {
    painter.rect_filled(screen, 0.0, if glass { mul_alpha(BG, GLASS_TINT) } else { BG });
    radial(painter, screen.left_top() + vec2(-40.0, -60.0), vec2(700.0, 520.0), mul_alpha(p.deep, 0.42));
    radial(painter, screen.right_bottom() + vec2(60.0, 80.0), vec2(600.0, 440.0), mul_alpha(p.deep, 0.36));
    radial(painter, pos2(screen.right() - 160.0, screen.top() + 30.0), vec2(420.0, 300.0), white(6));
    // Two faint arcs, like light catching the edge of a lens.
    let arc = |c: Pos2, r: f32, from: f32, to: f32, color: Color32| {
        let pts: Vec<Pos2> = (0..=64)
            .map(|i| {
                let a = from + (to - from) * i as f32 / 64.0;
                c + vec2(a.cos(), a.sin()) * r
            })
            .collect();
        painter.add(Shape::line(pts, Stroke::new(1.0_f32, color)));
    };
    let pi = std::f32::consts::PI;
    arc(pos2(screen.right() + 420.0, screen.top() + 120.0), 700.0, 0.62 * pi, 1.12 * pi, white(12));
    arc(pos2(screen.left() - 300.0, screen.bottom() + 420.0), 620.0, 1.55 * pi, 1.95 * pi, mul_alpha(p.c, 0.12));
}

/// The fill of cards and panels: near black at 60%, so the background light shows through.
pub const CARD_FILL: Color32 = Color32::from_rgba_premultiplied(8, 8, 10, 153);
/// The same, more solid, behind the Profiles page's dense panels.
pub const PANEL_FILL: Color32 = Color32::from_rgba_premultiplied(11, 11, 13, 209);

/// A card: dark glass with a thin white outline.
pub fn card_frame() -> egui::Frame {
    egui::Frame::none()
        .fill(CARD_FILL)
        .stroke(Stroke::new(1.0_f32, white(20)))
        .rounding(14.0)
        .inner_margin(egui::Margin::same(16.0))
}

/// Fills a rounded rect with a colour that varies top to bottom (`f(t)`, t from 0 to 1).
/// `top` and `bottom` are the corner radii at each end.
pub fn v_gradient(painter: &Painter, rect: Rect, top: f32, bottom: f32, f: impl Fn(f32) -> Color32) {
    let h = rect.height();
    let (top, bottom) = (top.min(h / 2.0).min(rect.width() / 2.0), bottom.min(h / 2.0).min(rect.width() / 2.0));
    let mut ys: Vec<f32> = Vec::new();
    for i in 0..=6 {
        ys.push(rect.top() + top * i as f32 / 6.0);
    }
    let mid = ((h - top - bottom) / 8.0).ceil().max(1.0) as usize;
    for i in 1..mid {
        ys.push(rect.top() + top + (h - top - bottom) * i as f32 / mid as f32);
    }
    for i in 0..=6 {
        ys.push(rect.bottom() - bottom + bottom * i as f32 / 6.0);
    }
    let inset = |y: f32| -> f32 {
        let (r, dy) = if y < rect.top() + top {
            (top, rect.top() + top - y)
        } else if y > rect.bottom() - bottom {
            (bottom, y - (rect.bottom() - bottom))
        } else {
            return 0.0;
        };
        r - (r * r - dy.min(r) * dy.min(r)).max(0.0).sqrt()
    };
    let mut mesh = Mesh::default();
    for &y in &ys {
        let c = f((y - rect.top()) / h);
        let w = inset(y);
        mesh.colored_vertex(pos2(rect.left() + w, y), c);
        mesh.colored_vertex(pos2(rect.right() - w, y), c);
    }
    for i in 0..(ys.len() as u32 - 1) {
        let a = i * 2;
        mesh.add_triangle(a, a + 1, a + 2);
        mesh.add_triangle(a + 1, a + 3, a + 2);
    }
    painter.add(Shape::mesh(mesh));
}

/// Colour at `t` along gradient stops (position, colour), positions rising from 0 to 1.
pub fn stops(t: f32, s: &[(f32, Color32)]) -> Color32 {
    let t = t.clamp(0.0, 1.0);
    for w in s.windows(2) {
        let ((a, ca), (b, cb)) = (w[0], w[1]);
        if t <= b {
            return lerp_color(ca, cb, if b > a { (t - a) / (b - a) } else { 1.0 });
        }
    }
    s.last().map(|x| x.1).unwrap_or(Color32::TRANSPARENT)
}

pub fn lerp(a: Color32, b: Color32, t: f32) -> Color32 {
    lerp_color(a, b, t)
}

/// A keyboard key label ("Right Shift"), drawn at `left_center`; returns its width.
pub fn kbd(painter: &Painter, left_center: Pos2, text: &str, size: f32, color: Color32) -> f32 {
    let galley = painter.layout_no_wrap(text.to_string(), regular(size), color);
    let rect = Rect::from_min_size(pos2(left_center.x, left_center.y - galley.size().y / 2.0 - 2.0), galley.size() + vec2(12.0, 4.0));
    painter.rect_stroke(rect, 5.0, Stroke::new(1.0_f32, white(41)));
    painter.galley(rect.min + vec2(6.0, 2.0), galley, color);
    rect.width()
}

// ---------------------------------------------------------------- the Play button

pub enum PlayLabel<'a> {
    /// "Play <profile>", with the play icon.
    Play(&'a str),
}

/// The Play button: an accent gradient that deepens to the right, a thin light outline and an
/// accent glow. Hovering brightens it.
pub fn play_button(ui: &mut Ui, p: &Palette, label: PlayLabel, size: Vec2) -> Response {
    let (rect, resp) = ui.allocate_exact_size(size, Sense::click());
    if !ui.is_rect_visible(rect) {
        return resp;
    }
    let ctx = ui.ctx();
    let hover = ctx.animate_bool_with_time(resp.id.with("hover"), resp.hovered(), 0.15);
    let press = ctx.animate_bool_with_time(resp.id.with("press"), resp.is_pointer_button_down_on(), 0.08);
    let radius = 11.0;
    let painter = ui.painter();
    glow(painter, rect.translate(vec2(0.0, 12.0)), radius, mul_alpha(p.soft_glow, 0.5 + 0.3 * hover), 36.0);
    glow(painter, rect, radius, mul_alpha(p.glow, 0.3 + 0.25 * hover), 24.0);
    // A dark base, so the background light doesn't show through the translucent start.
    painter.rect_filled(rect, radius, Color32::from_rgb(20, 20, 24));
    let (deep, end) = (p.deep, p.btn_end);
    let k = 1.0 - 0.25 * press;
    h_gradient(painter, rect, radius, |t| {
        let c = stops(t, &[(0.0, white(15)), (0.4, deep), (1.0, end)]);
        let c = lerp_color(c, end, 0.18 * hover);
        Color32::from_rgba_premultiplied((c.r() as f32 * k) as u8, (c.g() as f32 * k) as u8, (c.b() as f32 * k) as u8, c.a())
    });
    painter.rect_stroke(rect, radius, Stroke::new(1.0_f32, white(46)));

    let text_color = Color32::WHITE;
    match label {
        PlayLabel::Play(name) => {
            let galley = painter.layout_no_wrap(format!("Play {name}"), semibold(15.0), text_color);
            let (icon, gap) = (13.0, 10.0);
            let total = (icon + gap + galley.size().x).min(rect.width() - 24.0);
            let left = rect.center().x - total / 2.0;
            let icon_rect = Rect::from_center_size(pos2(left + icon / 2.0, rect.center().y), Vec2::splat(icon));
            icons::paint(painter, icons::Icon::Play, icon_rect, text_color);
            let clip = painter.with_clip_rect(rect.shrink(8.0));
            clip.galley(pos2(left + icon + gap, rect.center().y - galley.size().y / 2.0), galley, text_color);
        }
    }
    resp.on_hover_cursor(egui::CursorIcon::PointingHand)
}

/// The launch progress, drawn in the Play button's place.
pub fn progress_bar(ui: &mut Ui, p: &Palette, frac: f32, status: &str, size: Vec2) {
    let (rect, _) = ui.allocate_exact_size(size, Sense::hover());
    let painter = ui.painter();
    let radius = 11.0;
    glow(painter, rect, radius, p.soft_glow, 30.0);
    painter.rect_filled(rect, radius, Color32::from_rgba_premultiplied(5, 5, 7, 166));
    painter.rect_stroke(rect, radius, Stroke::new(1.0_f32, white(36)));
    let inner = rect.shrink2(vec2(16.0, 0.0));
    let text_y = rect.center().y - 5.0;
    let clip = painter.with_clip_rect(inner.shrink2(vec2(0.0, -10.0)).with_max_x(inner.right() - 40.0));
    clip.text(pos2(inner.left(), text_y), egui::Align2::LEFT_CENTER, status, regular(12.5), TEXT);
    painter.text(pos2(inner.right(), text_y), egui::Align2::RIGHT_CENTER, format!("{:.0}%", frac * 100.0), regular(12.5), TEXT_2);
    let bar = Rect::from_min_size(pos2(inner.left(), rect.center().y + 9.0), vec2(inner.width(), 3.0));
    painter.rect_filled(bar, 1.5, white(26));
    let fill = Rect::from_min_size(bar.min, vec2(bar.width() * frac.clamp(0.0, 1.0), bar.height()));
    if fill.width() > 1.0 {
        glow(painter, fill, 1.5, p.glow, 12.0);
        h_gradient(painter, fill, 1.5, |t| lerp_color(p.dark, p.c, t));
    }
    ui.ctx().request_repaint_after(std::time::Duration::from_millis(100));
}

// ---------------------------------------------------------------- switch

/// An on/off switch. Returns the response; `on` flips when it is clicked.
pub fn switch(ui: &mut Ui, on: &mut bool, p: &Palette) -> Response {
    let (rect, mut resp) = ui.allocate_exact_size(SWITCH, Sense::click());
    if resp.clicked() {
        *on = !*on;
        resp.mark_changed();
    }
    resp.widget_info(|| egui::WidgetInfo::selected(egui::WidgetType::Checkbox, ui.is_enabled(), *on, ""));
    paint_switch(ui, rect, *on, resp.hovered(), resp.id, p);
    resp
}

/// The switch's size.
pub const SWITCH: Vec2 = vec2(26.0, 15.0);

/// Draws a switch in `rect` (26 x 15) without handling input: for rows that are clickable as a whole.
pub fn paint_switch(ui: &Ui, rect: Rect, on: bool, hovered: bool, id: egui::Id, p: &Palette) {
    let t = ui.ctx().animate_bool_with_time(id.with("switch"), on, 0.12);
    let painter = ui.painter();
    let r = rect.height() / 2.0;
    let off = if ui.is_enabled() { white(if hovered { 46 } else { 36 }) } else { white(18) };
    painter.rect_filled(rect, r, lerp_color(off, if ui.is_enabled() { p.c } else { mul_alpha(p.c, 0.4) }, t));
    let knob_x = egui::lerp((rect.left() + r)..=(rect.right() - r), t);
    // White knob, except on the light mono track, where it is dark.
    let knob = if t > 0.5 { p.ink } else { Color32::WHITE };
    painter.circle_filled(pos2(knob_x, rect.center().y), r - 2.0, knob);
}

// ---------------------------------------------------------------- logo and wordmark

/// The logo as two textures: its own colours (for the red preset) and a white copy tinted for
/// any other accent.
pub struct Logo {
    pub original: TextureHandle,
    pub white: TextureHandle,
}

pub const LOGO_PNG: &[u8] = include_bytes!("../assets/lean-logo.png");

pub fn decode_logo() -> Option<(usize, usize, Vec<u8>)> {
    let mut decoder = png::Decoder::new(std::io::Cursor::new(LOGO_PNG));
    decoder.set_transformations(png::Transformations::EXPAND);
    let mut reader = decoder.read_info().ok()?;
    let mut buf = vec![0; reader.output_buffer_size()?];
    let info = reader.next_frame(&mut buf).ok()?;
    buf.truncate(info.buffer_size());
    let (w, h) = (info.width as usize, info.height as usize);
    let rgba = match info.color_type {
        png::ColorType::Rgba => buf,
        png::ColorType::Rgb => buf.chunks(3).flat_map(|c| [c[0], c[1], c[2], 255]).collect(),
        _ => return None,
    };
    Some((w, h, rgba))
}

pub fn window_icon() -> Option<egui::IconData> {
    let (w, h, rgba) = decode_logo()?;
    Some(egui::IconData { rgba, width: w as u32, height: h as u32 })
}

impl Logo {
    pub fn load(ctx: &egui::Context) -> Option<Self> {
        let (w, h, rgba) = decode_logo()?;
        let original = egui::ColorImage::from_rgba_unmultiplied([w, h], &rgba);
        let whitened: Vec<u8> = rgba
            .chunks(4)
            .flat_map(|c| {
                let v = c[0].max(c[1]).max(c[2]);
                // Lift the darker faces a little so the shape still reads once tinted.
                let v = (v as f32).powf(0.85) * 255f32.powf(0.15);
                let v = v.min(255.0) as u8;
                [v, v, v, c[3]]
            })
            .collect();
        let white = egui::ColorImage::from_rgba_unmultiplied([w, h], &whitened);
        Some(Self {
            original: ctx.load_texture("logo", original, egui::TextureOptions::LINEAR),
            white: ctx.load_texture("logo-white", white, egui::TextureOptions::LINEAR),
        })
    }

    pub fn paint(&self, ui: &Ui, rect: Rect, accent: Accent) {
        let (tex, tint) = if accent == Accent::RED { (&self.original, Color32::WHITE) } else { (&self.white, accent.palette().c) };
        egui::Image::new((tex.id(), rect.size())).tint(tint).paint_at(ui, rect);
    }
}

// ---------------------------------------------------------------- icons

pub mod icons {
    use super::*;

    #[derive(Clone, Copy)]
    pub enum Icon {
        Home,
        Profiles,
        Settings,
        Play,
        Minimize,
        Maximize,
        Restore,
        Close,
        Pin,
        Chip,
        Spark,
        Cup,
        Power,
        File,
    }

    /// Draws `icon` (designed on a 24 x 24 grid, 1.6 stroke) into `rect`.
    pub fn paint(painter: &Painter, icon: Icon, rect: Rect, color: Color32) {
        let s = rect.width().min(rect.height()) / 24.0;
        let o = rect.center() - vec2(12.0 * s, 12.0 * s);
        let p = |x: f32, y: f32| o + vec2(x * s, y * s);
        let stroke = Stroke::new(1.6 * s.max(0.75), color);
        let line = |pts: &[(f32, f32)]| {
            painter.add(Shape::line(pts.iter().map(|&(x, y)| p(x, y)).collect(), stroke));
        };
        let closed = |pts: &[(f32, f32)]| {
            painter.add(Shape::closed_line(pts.iter().map(|&(x, y)| p(x, y)).collect(), stroke));
        };
        let circle = |x: f32, y: f32, r: f32| {
            painter.circle_stroke(p(x, y), r * s, stroke);
        };
        let arc = |cx: f32, cy: f32, r: f32, from: f32, to: f32| {
            let pts: Vec<Pos2> = (0..=24)
                .map(|i| {
                    let a = (from + (to - from) * i as f32 / 24.0).to_radians();
                    p(cx + a.cos() * r, cy + a.sin() * r)
                })
                .collect();
            painter.add(Shape::line(pts, stroke));
        };
        match icon {
            Icon::Home => {
                line(&[(3.0, 10.5), (12.0, 3.0), (21.0, 10.5)]);
                line(&[(5.0, 9.5), (5.0, 21.0), (19.0, 21.0), (19.0, 9.5)]);
                line(&[(10.0, 21.0), (10.0, 15.0), (14.0, 15.0), (14.0, 21.0)]);
            }
            Icon::Profiles => {
                closed(&[(12.0, 3.0), (21.0, 8.0), (12.0, 13.0), (3.0, 8.0)]);
                line(&[(3.0, 13.0), (12.0, 18.0), (21.0, 13.0)]);
            }
            Icon::Settings => {
                line(&[(4.0, 6.0), (14.0, 6.0)]);
                line(&[(18.0, 6.0), (20.0, 6.0)]);
                line(&[(4.0, 12.0), (8.0, 12.0)]);
                line(&[(12.0, 12.0), (20.0, 12.0)]);
                line(&[(4.0, 18.0), (16.0, 18.0)]);
                circle(16.0, 6.0, 2.0);
                circle(10.0, 12.0, 2.0);
                circle(18.0, 18.0, 2.0);
            }
            Icon::Play => {
                painter.add(Shape::convex_polygon(vec![p(6.5, 4.0), p(20.5, 12.0), p(6.5, 20.0)], color, Stroke::NONE));
            }
            Icon::Minimize => line(&[(5.0, 12.0), (19.0, 12.0)]),
            Icon::Maximize => closed(&[(6.0, 6.0), (18.0, 6.0), (18.0, 18.0), (6.0, 18.0)]),
            Icon::Restore => {
                closed(&[(5.0, 9.0), (15.0, 9.0), (15.0, 19.0), (5.0, 19.0)]);
                line(&[(9.0, 9.0), (9.0, 5.0), (19.0, 5.0), (19.0, 15.0), (15.0, 15.0)]);
            }
            Icon::Close => {
                line(&[(6.0, 6.0), (18.0, 18.0)]);
                line(&[(18.0, 6.0), (6.0, 18.0)]);
            }
            Icon::Pin => {
                closed(&[
                    (12.0, 21.0),
                    (8.0, 16.5),
                    (5.6, 12.6),
                    (5.0, 9.5),
                    (5.9, 6.0),
                    (8.4, 3.5),
                    (12.0, 2.5),
                    (15.6, 3.5),
                    (18.1, 6.0),
                    (19.0, 9.5),
                    (18.4, 12.6),
                    (16.0, 16.5),
                ]);
                circle(12.0, 9.5, 2.5);
            }
            Icon::Chip => {
                painter.rect_stroke(Rect::from_min_max(p(6.0, 6.0), p(18.0, 18.0)), 2.0 * s, stroke);
                for v in [9.0, 15.0] {
                    line(&[(v, 2.0), (v, 6.0)]);
                    line(&[(v, 18.0), (v, 22.0)]);
                    line(&[(2.0, v), (6.0, v)]);
                    line(&[(18.0, v), (22.0, v)]);
                }
            }
            Icon::Spark => {
                line(&[(12.0, 3.0), (12.0, 7.0)]);
                line(&[(12.0, 17.0), (12.0, 21.0)]);
                line(&[(3.0, 12.0), (7.0, 12.0)]);
                line(&[(17.0, 12.0), (21.0, 12.0)]);
                line(&[(5.6, 5.6), (8.4, 8.4)]);
                line(&[(15.6, 15.6), (18.4, 18.4)]);
                line(&[(18.4, 5.6), (15.6, 8.4)]);
                line(&[(8.4, 15.6), (5.6, 18.4)]);
            }
            Icon::Cup => {
                closed(&[(5.0, 9.0), (16.0, 9.0), (16.0, 14.0), (14.5, 17.5), (11.0, 19.0), (10.0, 19.0), (6.5, 17.5), (5.0, 14.0)]);
                line(&[(16.0, 11.0), (17.8, 11.0), (19.5, 12.4), (19.5, 14.6), (17.8, 16.0), (16.0, 16.0)]);
                line(&[(8.5, 3.0), (9.5, 4.5), (8.5, 6.0)]);
                line(&[(12.5, 3.0), (13.5, 4.5), (12.5, 6.0)]);
            }
            Icon::Power => {
                arc(12.0, 13.0, 8.0, -50.0, 230.0);
                line(&[(12.0, 3.0), (12.0, 12.0)]);
            }
            Icon::File => {
                closed(&[(14.0, 3.0), (7.0, 3.0), (5.0, 5.0), (5.0, 19.0), (7.0, 21.0), (17.0, 21.0), (19.0, 19.0), (19.0, 8.0)]);
                line(&[(14.0, 3.0), (14.0, 8.0), (19.0, 8.0)]);
            }
        }
    }

    /// Strokes an SVG path (`d`, on a 24 x 24 grid, like the design's icons) into `rect`.
    /// Supports M L H V C S A Z, absolute and relative. Round caps are approximated by egui's
    /// own line joins, which is close enough at icon sizes.
    pub fn path(painter: &Painter, d: &str, rect: Rect, color: Color32, width: f32) {
        let s = rect.width().min(rect.height()) / 24.0;
        let o = rect.center() - vec2(12.0 * s, 12.0 * s);
        let stroke = Stroke::new(width * s.max(0.75), color);
        for (pts, closed) in flatten(d) {
            let pts: Vec<Pos2> = pts.into_iter().map(|p| o + p.to_vec2() * s).collect();
            if pts.len() == 1 {
                painter.circle_filled(pts[0], stroke.width / 2.0, color); // a dot ("h.01")
            } else if closed {
                painter.add(Shape::closed_line(pts, stroke));
            } else {
                painter.add(Shape::line(pts, stroke));
            }
        }
    }

    /// The subpaths of `d` as polylines, with whether each is closed.
    pub fn flatten(d: &str) -> Vec<(Vec<Pos2>, bool)> {
        let toks = tokens(d);
        let mut out: Vec<(Vec<Pos2>, bool)> = Vec::new();
        let mut cur: Vec<Pos2> = Vec::new();
        let (mut pos, mut start, mut ctrl) = (Pos2::ZERO, Pos2::ZERO, None::<Pos2>);
        let mut i = 0;
        let mut cmd = 'M';
        let num = |i: &mut usize| -> Option<f32> {
            match toks.get(*i) {
                Some(Tok::Num(v)) => {
                    *i += 1;
                    Some(*v)
                }
                _ => None,
            }
        };
        let finish = |cur: &mut Vec<Pos2>, closed: bool, out: &mut Vec<(Vec<Pos2>, bool)>| {
            let collapsed = cur.len() == 2 && (cur[0] - cur[1]).length() < 0.05;
            if collapsed {
                cur.truncate(1);
            }
            if !cur.is_empty() && (cur.len() > 1 || collapsed) {
                out.push((std::mem::take(cur), closed));
            }
            cur.clear();
        };
        while i < toks.len() {
            if let Tok::Cmd(c) = toks[i] {
                cmd = c;
                i += 1;
                if c == 'Z' || c == 'z' {
                    finish(&mut cur, true, &mut out);
                    pos = start;
                    ctrl = None;
                    continue;
                }
            }
            let rel = cmd.is_ascii_lowercase();
            let base = if rel { pos.to_vec2() } else { Vec2::ZERO };
            match cmd.to_ascii_uppercase() {
                'M' => {
                    let (Some(x), Some(y)) = (num(&mut i), num(&mut i)) else { break };
                    finish(&mut cur, false, &mut out);
                    pos = pos2(x, y) + base;
                    start = pos;
                    cur.push(pos);
                    cmd = if rel { 'l' } else { 'L' }; // later pairs are line-tos
                    ctrl = None;
                }
                'L' => {
                    let (Some(x), Some(y)) = (num(&mut i), num(&mut i)) else { break };
                    pos = pos2(x, y) + base;
                    cur.push(pos);
                    ctrl = None;
                }
                'H' => {
                    let Some(x) = num(&mut i) else { break };
                    pos.x = if rel { pos.x + x } else { x };
                    cur.push(pos);
                    ctrl = None;
                }
                'V' => {
                    let Some(y) = num(&mut i) else { break };
                    pos.y = if rel { pos.y + y } else { y };
                    cur.push(pos);
                    ctrl = None;
                }
                'C' | 'S' => {
                    let c1 = if cmd.to_ascii_uppercase() == 'C' {
                        let (Some(x), Some(y)) = (num(&mut i), num(&mut i)) else { break };
                        pos2(x, y) + base
                    } else {
                        ctrl.map(|c| pos + (pos - c)).unwrap_or(pos)
                    };
                    let (Some(x2), Some(y2), Some(x), Some(y)) = (num(&mut i), num(&mut i), num(&mut i), num(&mut i)) else { break };
                    let (c2, end) = (pos2(x2, y2) + base, pos2(x, y) + base);
                    for k in 1..=10 {
                        let t = k as f32 / 10.0;
                        let u = 1.0 - t;
                        let p = pos.to_vec2() * (u * u * u) + c1.to_vec2() * (3.0 * u * u * t) + c2.to_vec2() * (3.0 * u * t * t) + end.to_vec2() * (t * t * t);
                        cur.push(p.to_pos2());
                    }
                    pos = end;
                    ctrl = Some(c2);
                }
                'A' => {
                    let vals: Vec<f32> = (0..7).filter_map(|_| num(&mut i)).collect();
                    if vals.len() < 7 {
                        break;
                    }
                    let end = pos2(vals[5], vals[6]) + base;
                    arc_points(pos, end, vals[0], vals[1], vals[2], vals[3] != 0.0, vals[4] != 0.0, &mut cur);
                    pos = end;
                    ctrl = None;
                }
                _ => break,
            }
        }
        finish(&mut cur, false, &mut out);
        out
    }

    enum Tok {
        Cmd(char),
        Num(f32),
    }

    fn tokens(d: &str) -> Vec<Tok> {
        let b = d.as_bytes();
        let mut out = Vec::new();
        let mut i = 0;
        while i < b.len() {
            let c = b[i] as char;
            if c.is_ascii_alphabetic() {
                out.push(Tok::Cmd(c));
                i += 1;
            } else if c == '-' || c == '.' || c.is_ascii_digit() {
                let start = i;
                i += 1;
                let mut dot = c == '.';
                while i < b.len() {
                    let ch = b[i] as char;
                    if ch.is_ascii_digit() {
                        i += 1;
                    } else if ch == '.' && !dot {
                        dot = true;
                        i += 1;
                    } else {
                        break;
                    }
                }
                if let Ok(v) = d[start..i].parse() {
                    out.push(Tok::Num(v));
                }
            } else {
                i += 1;
            }
        }
        out
    }

    /// Points along an SVG elliptical arc from `a` to `b` (endpoint form), appended to `out`.
    #[allow(clippy::too_many_arguments)]
    fn arc_points(a: Pos2, b: Pos2, rx: f32, ry: f32, rot: f32, large: bool, sweep: bool, out: &mut Vec<Pos2>) {
        let (mut rx, mut ry) = (rx.abs(), ry.abs());
        if rx < 1e-4 || ry < 1e-4 || a == b {
            out.push(b);
            return;
        }
        let phi = rot.to_radians();
        let (cs, sn) = (phi.cos(), phi.sin());
        let d = (a - b) / 2.0;
        let x1 = cs * d.x + sn * d.y;
        let y1 = -sn * d.x + cs * d.y;
        let lambda = (x1 * x1) / (rx * rx) + (y1 * y1) / (ry * ry);
        if lambda > 1.0 {
            rx *= lambda.sqrt();
            ry *= lambda.sqrt();
        }
        let num = rx * rx * ry * ry - rx * rx * y1 * y1 - ry * ry * x1 * x1;
        let den = rx * rx * y1 * y1 + ry * ry * x1 * x1;
        let mut k = (num / den).max(0.0).sqrt();
        if large == sweep {
            k = -k;
        }
        let cx1 = k * rx * y1 / ry;
        let cy1 = -k * ry * x1 / rx;
        let m = (a.to_vec2() + b.to_vec2()) / 2.0;
        let c = vec2(cs * cx1 - sn * cy1 + m.x, sn * cx1 + cs * cy1 + m.y);
        let ang = |ux: f32, uy: f32| uy.atan2(ux);
        let t1 = ang((x1 - cx1) / rx, (y1 - cy1) / ry);
        let mut dt = ang((-x1 - cx1) / rx, (-y1 - cy1) / ry) - t1;
        let tau = std::f32::consts::TAU;
        if sweep && dt < 0.0 {
            dt += tau;
        } else if !sweep && dt > 0.0 {
            dt -= tau;
        }
        let steps = ((dt.abs() / tau * 32.0).ceil() as usize).max(2);
        for k in 1..=steps {
            let t = t1 + dt * k as f32 / steps as f32;
            let (x, y) = (rx * t.cos(), ry * t.sin());
            out.push(pos2(cs * x - sn * y + c.x, sn * x + cs * y + c.y));
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn accent_names_round_trip() {
        assert_eq!(Accent::from_name(None), Accent::RED);
        assert_eq!(Accent::from_name(Some("blue")), Accent::Hue(219));
        assert_eq!(Accent::from_name(Some("mono")), Accent::Mono);
        assert_eq!(Accent::from_name(Some("hue:120")), Accent::Hue(120));
        assert_eq!(Accent::from_name(Some("hue:400")), Accent::Hue(40));
        assert_eq!(Accent::from_name(Some("nonsense")), Accent::RED);
        for a in [Accent::RED, Accent::Hue(219), Accent::Hue(265), Accent::Mono, Accent::Hue(120)] {
            assert_eq!(Accent::from_name(Some(&a.name())), a);
        }
        // Yellow is bright enough for dark text on it; red keeps white.
        assert_ne!(Accent::Hue(55).palette().ink, Color32::WHITE);
        assert_eq!(Accent::RED.palette().ink, Color32::WHITE);
    }
}
