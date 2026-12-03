//! The Home banner's scenery: a blocky Minecraft skyline under a sky that is day, night, or
//! cycles between them once a minute (sun and moon cross, stars fade, clouds drift).
//!
//! Only the cycle animates, and only while the window has focus, at about 10 frames a second
//! (about 6% of one core). Day, the default, and Night are still pictures that cost nothing.

use crate::theme::{self, Palette};
use eframe::egui::{pos2, vec2, Color32, Painter, Pos2, Rect, Shape, Stroke};

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Sky {
    Cycle,
    Day,
    Night,
}

impl Sky {
    pub fn from_name(s: Option<&str>) -> Self {
        match s {
            Some("cycle") => Sky::Cycle,
            Some("night") => Sky::Night,
            _ => Sky::Day,
        }
    }
    /// For launcher.json; None is the default (Day).
    pub fn name(self) -> Option<String> {
        match self {
            Sky::Day => None,
            Sky::Cycle => Some("cycle".into()),
            Sky::Night => Some("night".into()),
        }
    }
}

const CYCLE_SECONDS: f64 = 60.0;

/// Linear interpolation through keyframes (position 0 to 1, value).
fn keys(u: f32, k: &[(f32, f32)]) -> f32 {
    for w in k.windows(2) {
        if u <= w[1].0 {
            let span = (w[1].0 - w[0].0).max(1e-6);
            return w[0].1 + (w[1].1 - w[0].1) * ((u - w[0].0) / span).clamp(0.0, 1.0);
        }
    }
    k.last().map(|x| x.1).unwrap_or(0.0)
}

fn day_k(u: f32) -> f32 {
    keys(u, &[(0.0, 0.0), (0.06, 0.0), (0.14, 1.0), (0.52, 1.0), (0.60, 0.0), (1.0, 0.0)])
}

/// Sun (or moon) position at cycle point `u`: left edge and bottom edge, as fractions.
fn body_at(u: f32) -> (f32, f32) {
    let x = keys(u, &[(0.0, -0.06), (0.08, 0.06), (0.58, 0.88), (0.66, 1.02), (1.0, 1.02)]);
    let y = if u < 0.08 {
        keys(u, &[(0.0, 0.08), (0.08, 0.27)])
    } else if u < 0.33 {
        let k = (u - 0.08) / 0.25;
        0.27 + (0.70 - 0.27) * (1.0 - (1.0 - k) * (1.0 - k)) // ease out
    } else if u < 0.58 {
        let k = (u - 0.33) / 0.25;
        0.70 - (0.70 - 0.27) * k * k // ease in
    } else {
        keys(u, &[(0.58, 0.27), (0.66, 0.08), (1.0, 0.08)])
    };
    (x, y)
}

fn rgb(hex: u32) -> Color32 {
    Color32::from_rgb((hex >> 16) as u8, (hex >> 8) as u8, hex as u8)
}

fn rgba(r: u8, g: u8, b: u8, a: f32) -> Color32 {
    Color32::from_rgba_unmultiplied(r, g, b, (a.clamp(0.0, 1.0) * 255.0) as u8)
}

/// A stepped skyline (the design's clip-path points, in percent of `bx`), filled with `color`.
fn skyline(painter: &Painter, bx: Rect, pts: &[(f32, f32)], color: Color32) {
    for w in pts.windows(2) {
        let ((x0, y0), (x1, y1)) = (w[0], w[1]);
        if (y0 - y1).abs() < 0.01 && x1 > x0 {
            let r = Rect::from_min_max(
                pos2(bx.left() + bx.width() * x0 / 100.0, bx.top() + bx.height() * y0 / 100.0),
                pos2(bx.left() + bx.width() * x1 / 100.0 + 0.5, bx.bottom()),
            );
            painter.rect_filled(r, 0.0, color);
        }
    }
}

/// Paints the banner into `rect` (rounded by `r`). `time` is in seconds. Returns true while it
/// animates (Cycle), so the caller knows to schedule the next frame.
pub fn paint(painter: &Painter, rect: Rect, r: f32, sky: Sky, time: f64, p: &Palette) -> bool {
    let clip = painter.with_clip_rect(rect.intersect(painter.clip_rect()));
    let painter = &clip;
    let (w, h) = (rect.width(), rect.height());
    let at = |x: f32, y: f32| pos2(rect.left() + w * x, rect.top() + h * y);
    let cycle = sky == Sky::Cycle;
    let u = if cycle { ((time % CYCLE_SECONDS) / CYCLE_SECONDS) as f32 } else { 0.0 };
    let day = match sky {
        Sky::Cycle => day_k(u),
        Sky::Day => 1.0,
        Sky::Night => 0.0,
    };
    let sunset = if cycle { keys(u, &[(0.0, 0.0), (0.04, 0.0), (0.09, 1.0), (0.16, 0.0), (0.50, 0.0), (0.57, 1.0), (0.64, 0.0), (1.0, 0.0)]) } else { 0.0 };
    let stars = match sky {
        Sky::Cycle => keys(u, &[(0.0, 1.0), (0.06, 1.0), (0.12, 0.0), (0.54, 0.0), (0.62, 1.0), (1.0, 1.0)]),
        Sky::Day => 0.0,
        Sky::Night => 1.0,
    };

    // Night sky with an accent glow low on the right, then the day sky over it.
    theme::v_gradient(painter, rect, r, r, |t| theme::stops(t, &[(0.0, rgb(0x05060c)), (0.45, rgb(0x0c1124)), (0.70, rgb(0x1d1a30)), (1.0, rgb(0x1d1a30))]));
    theme::radial(painter, at(0.76, 0.68), vec2(w * 0.55, h * 0.45) * 0.7, p.glow);
    if day > 0.0 {
        let a = day;
        theme::v_gradient(painter, rect, r, r, |t| {
            theme::mul_alpha(theme::stops(t, &[(0.0, rgb(0x3f78c9)), (0.45, rgb(0x79a9e3)), (0.70, rgb(0xbcd6f0)), (1.0, rgb(0xbcd6f0))]), a)
        });
    }
    if sunset > 0.0 {
        theme::radial(painter, at(0.5, 0.74), vec2(w * 0.7, h * 0.55) * 0.7, rgba(255, 150, 80, 0.75 * sunset));
        theme::v_gradient(painter, rect, r, r, |t| rgba(255, 110, 90, 0.35 * sunset * ((t - 0.3) / 0.4).clamp(0.0, 1.0)));
    }
    if stars > 0.0 {
        let twinkle = if cycle { 0.775 + 0.225 * ((time / 5.0 * std::f64::consts::TAU).cos() as f32) } else { 1.0 };
        const STARS: [(f32, f32, f32, f32); 12] = [
            (8.0, 14.0, 1.5, 0.85), (18.0, 32.0, 1.0, 0.6), (31.0, 9.0, 1.5, 0.75), (44.0, 24.0, 1.0, 0.55),
            (52.0, 6.0, 1.0, 0.7), (63.0, 18.0, 1.5, 0.8), (71.0, 36.0, 1.0, 0.5), (84.0, 10.0, 1.5, 0.8),
            (93.0, 27.0, 1.0, 0.6), (38.0, 42.0, 1.0, 0.45), (24.0, 54.0, 1.0, 0.4), (90.0, 46.0, 1.5, 0.5),
        ];
        for (x, y, size, a) in STARS {
            let c = at(x / 100.0, 0.62 * y / 100.0);
            painter.circle_filled(c, size * 0.6, Color32::from_white_alpha((255.0 * a * stars * twinkle) as u8));
        }
    }

    // Sun and moon: pixel squares that rise on the left and set on the right.
    let square = |left: f32, bottom: f32, size: f32| Rect::from_min_size(pos2(rect.left() + w * left, rect.bottom() - h * bottom - size), vec2(size, size));
    let (sun, moon) = match sky {
        Sky::Cycle => (body_at(u), body_at((u + 0.5) % 1.0)),
        Sky::Day => ((0.70, 0.64), (0.72, 0.08)),
        Sky::Night => ((0.70, 0.08), (0.72, 0.60)),
    };
    let sun = square(sun.0, sun.1, 46.0);
    theme::glow(painter, sun, 0.0, rgba(255, 190, 80, 0.35), 120.0);
    theme::glow(painter, sun, 0.0, rgba(255, 215, 94, 0.75), 36.0);
    painter.rect_filled(sun, 0.0, rgb(0xffd75e));
    let moon = square(moon.0, moon.1, 40.0);
    theme::glow(painter, moon, 0.0, p.soft_glow, 120.0);
    theme::glow(painter, moon, 0.0, p.glow, 36.0);
    painter.rect_filled(moon, 0.0, p.c);
    let spot = |x: f32, y: f32, sw: f32, sh: f32| Rect::from_min_size(moon.min + vec2(moon.width() * x, moon.height() * y), vec2(moon.width() * sw, moon.height() * sh));
    painter.rect_filled(spot(0.18, 0.22, 0.22, 0.22), 0.0, Color32::from_black_alpha(31));
    painter.rect_filled(spot(0.54, 0.62, 0.30, 0.18), 0.0, Color32::from_black_alpha(26));

    // Clouds drift right to left (held still outside the cycle).
    let cloud_a = 0.08 + (0.7 - 0.08) * day;
    for (top, cw, ch, period, delay, start) in [(0.12, 0.14, 0.035, 80.0, 10.0, 0.30), (0.24, 0.09, 0.026, 110.0, 64.0, 0.60), (0.07, 0.11, 0.03, 95.0, 38.0, 0.80)] {
        let left = if cycle { 1.0 - 1.22 * (((time + delay) % period) / period) as f32 } else { start };
        let c = Rect::from_min_size(at(left, top), vec2(w * cw, h * ch));
        let color = Color32::from_white_alpha((255.0 * cloud_a) as u8);
        painter.rect_filled(c, 0.0, color);
        let bump = Rect::from_min_size(pos2(c.left() + c.width() * 0.25, c.top() - c.height() * 0.8), vec2(c.width() * 0.45, c.height() * 0.8));
        painter.rect_filled(bump, 0.0, color);
    }

    // Hills, far to near, then the ground.
    let tint = |night: u32, dayc: u32| theme::lerp(rgb(night), rgb(dayc), day);
    let band = |bottom: f32, height: f32| Rect::from_min_max(at(0.0, 1.0 - bottom - height), at(1.0, 1.0 - bottom));
    skyline(painter, band(0.295, 0.26), &[
        (0.0, 100.0), (0.0, 62.0), (5.0, 62.0), (5.0, 44.0), (11.0, 44.0), (11.0, 58.0), (18.0, 58.0), (18.0, 30.0), (25.0, 30.0), (25.0, 48.0),
        (33.0, 48.0), (33.0, 22.0), (40.0, 22.0), (40.0, 42.0), (48.0, 42.0), (48.0, 34.0), (56.0, 34.0), (56.0, 56.0), (64.0, 56.0), (64.0, 38.0),
        (70.0, 38.0), (70.0, 60.0), (79.0, 60.0), (79.0, 46.0), (86.0, 46.0), (86.0, 28.0), (93.0, 28.0), (93.0, 52.0), (100.0, 52.0), (100.0, 100.0),
    ], tint(0x161b36, 0x7f9cc0));
    skyline(painter, band(0.295, 0.14), &[
        (0.0, 100.0), (0.0, 45.0), (7.0, 45.0), (7.0, 20.0), (14.0, 20.0), (14.0, 55.0), (23.0, 55.0), (23.0, 35.0), (30.0, 35.0), (30.0, 65.0),
        (41.0, 65.0), (41.0, 25.0), (47.0, 25.0), (47.0, 50.0), (58.0, 50.0), (58.0, 15.0), (63.0, 15.0), (63.0, 45.0), (74.0, 45.0), (74.0, 30.0),
        (82.0, 30.0), (82.0, 60.0), (91.0, 60.0), (91.0, 35.0), (100.0, 35.0), (100.0, 100.0),
    ], tint(0x10142a, 0x5f8a63));
    skyline(painter, band(0.295, 0.05), &[
        (0.0, 100.0), (0.0, 40.0), (3.0, 40.0), (3.0, 0.0), (6.0, 0.0), (6.0, 50.0), (16.0, 50.0), (16.0, 20.0), (19.0, 20.0), (19.0, 60.0),
        (37.0, 60.0), (37.0, 10.0), (40.0, 10.0), (40.0, 55.0), (61.0, 55.0), (61.0, 15.0), (64.0, 15.0), (64.0, 50.0), (81.0, 50.0), (81.0, 5.0),
        (84.0, 5.0), (84.0, 45.0), (100.0, 45.0), (100.0, 100.0),
    ], tint(0x0b0e1c, 0x3e6a3b));
    let ground = band(0.0, 0.30);
    let g = tint(0x0c110d, 0x4f7d33);
    let (g_top, g_bottom) = (theme::lerp(g, Color32::WHITE, 0.05), theme::lerp(g, Color32::BLACK, 0.4));
    theme::v_gradient(painter, ground, 0.0, r, |t| theme::lerp(g_top, g_bottom, t));
    ground_grid(painter, ground, r);

    // Darken the left and the bottom, where the text sits.
    theme::h_gradient(painter, rect, r, |t| rgba(8, 8, 10, keys(t, &[(0.0, 0.86), (0.38, 0.5), (0.66, 0.0), (1.0, 0.0)])));
    let low = Rect::from_min_max(at(0.0, 0.54), rect.max);
    theme::v_gradient(painter, low, 0.0, r, |t| rgba(8, 8, 10, 0.72 * t));
    cycle
}

/// The ground's block grid, in perspective (the design's `perspective(420px) rotateX(60deg)`).
fn ground_grid(painter: &Painter, ground: Rect, r: f32) {
    let clip = painter.with_clip_rect(Rect::from_min_max(ground.min + vec2(2.0, 0.0), ground.max - vec2(2.0, r * 0.5)).intersect(painter.clip_rect()));
    let stroke = Stroke::new(1.0_f32, Color32::from_black_alpha(46));
    let (d, cell) = (420.0_f32, 36.0_f32);
    let (sin, cos) = (60f32.to_radians().sin(), 60f32.to_radians().cos());
    let depth = ground.height() * 1.5;
    let project = |u: f32, v: f32| -> Pos2 {
        let k = d / (d - v * sin);
        pos2(ground.center().x + u * k, ground.top() + v * cos * k)
    };
    let mut v = 0.0;
    while v <= depth {
        let half = ground.width() * 1.1;
        clip.add(Shape::line_segment([project(-half, v), project(half, v)], stroke));
        v += cell;
    }
    let mut u = -ground.width() * 1.1;
    while u <= ground.width() * 1.1 {
        clip.add(Shape::line_segment([project(u, 0.0), project(u, depth)], stroke));
        u += cell;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cycle_keyframes() {
        assert_eq!(day_k(0.0), 0.0);
        assert_eq!(day_k(0.3), 1.0);
        assert!((day_k(0.10) - 0.5).abs() < 1e-4);
        let (x, y) = body_at(0.33);
        assert!(x > 0.4 && x < 0.5 && (y - 0.70).abs() < 1e-4);
        for sky in [Sky::Day, Sky::Night, Sky::Cycle] {
            assert_eq!(Sky::from_name(sky.name().as_deref()), sky);
        }
        assert_eq!(Sky::from_name(None), Sky::Day);
    }
}
