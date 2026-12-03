//! The launcher window (egui / eframe): a frameless window with a sidebar and three pages,
//! Home, Profiles and Settings. Look and custom painting live in `theme.rs`.

use crate::accounts::{self, Accounts};
use crate::catalog::{self, ico};
use crate::hud_preview::{hud_preview, View};
use crate::import;
use crate::keys;
use crate::launch;
use crate::log;
use crate::msauth::{self, AuthError, ClientIdSource, LoginEvent, Session};
use crate::paths::Paths;
use crate::prepare::{self, Progress};
use crate::profile::{self, Profile};
use crate::settings::{Settings, MEM_MAX, MEM_MIN, MEM_STEP};
use crate::backdrop;
use crate::sky::{self, Sky};
use crate::theme::{self, icons::Icon, white, Accent, Logo, Palette, PlayLabel, TEXT, TEXT_2, TEXT_3};
use serde_json::Value;
use eframe::egui::{self, pos2, vec2, Color32, Rect, RichText, Sense, Stroke, Ui, Vec2};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{channel, Receiver, TryRecvError};
use std::sync::Arc;
use std::time::{Duration, Instant};

const SAVE_DELAY: Duration = Duration::from_millis(400);

/// The size the layout is designed for, in points. The window can be resized: the whole UI is
/// scaled so this size fits, and any extra room in the other direction goes to the pages.
pub const WINDOW_SIZE: [f32; 2] = [1120.0, 720.0];
/// Smallest window (the UI is then drawn at 75%).
pub const MIN_WINDOW_SIZE: [f32; 2] = [840.0, 540.0];
/// Within this distance of the window edge the pointer resizes the window.
const RESIZE_MARGIN: f32 = 6.0;

#[derive(PartialEq, Clone, Copy)]
enum Tab {
    Home,
    Profiles,
    Settings,
}

enum Dialog {
    None,
    New,
    Rename,
    Delete,
    Import,
}

pub struct App {
    paths: Paths,
    settings: Settings,
    profiles: Vec<Profile>,
    sel: usize,
    tab: Tab,
    dialog: Dialog,
    dialog_text: String,
    /// Key fields being typed in, by key name, so a half-typed name isn't lost between frames.
    key_edit: std::collections::HashMap<String, String>,
    save_due: Option<Instant>,
    error: Option<String>,
    note: Option<String>,
    progress: Arc<Progress>,
    job: Option<Receiver<Result<u32, String>>>,
    optifine_jar: Option<String>,
    dev_shot: Option<DevShot>,
    /// Name of the signed-in Microsoft account; None when signed out or not decryptable.
    ms_name: Option<String>,
    client_id_buf: String,
    client_id_edit: bool,
    login: Option<Login>,
    accent: Accent,
    styled_for: Option<Accent>,
    logo: Option<Logo>,
    logo_tried: bool,
    /// Window size (points at 100%) while not maximized; saved on exit.
    window_size: Option<[f32; 2]>,
    /// The Windows acrylic backdrop is on, so the background is painted see-through.
    glass: bool,
    /// The backdrop state last asked of Windows (None before the first frame).
    backdrop_asked: Option<bool>,
    /// Minecraft and Lunar installs found at start, for the import.
    found: import::Found,
    import_choice: import::Choice,
    sky: Sky,
    /// The Profiles page: snap, grid, safe area, and the picked mod.
    hud_view: View,
    /// The picked HUD element's size (percent of the screen), from the last frame.
    sel_size: Option<Vec2>,
    on_screen: usize,
    mod_query: String,
    mod_cat: Option<&'static str>,
    /// Undo and redo for the profile shown on the Profiles page (`history_for`).
    history: Vec<Profile>,
    future: Vec<Profile>,
    history_for: String,
    last_change: Option<Instant>,
    /// Height of the title row last frame (the Profiles tabs can wrap).
    title_h: f32,
}

/// A Microsoft sign-in running on a background thread.
struct Login {
    rx: Receiver<LoginMsg>,
    cancel: Arc<AtomicBool>,
    code: Option<ShownCode>,
    status: String,
}

struct ShownCode {
    user_code: String,
    uri: String,
    /// Passed the sign-in address check, so the button may open it.
    uri_trusted: bool,
    expires: Instant,
}

enum LoginMsg {
    Event(LoginEvent),
    Done(Result<Session, AuthError>),
}

/// Dev only: `LEAN_DEV_SCREENSHOT=<file.png>` saves the Home page to that file, Profiles to
/// `<file>.profiles.png` and Settings to `<file>.settings.png`, then closes the window. Used to
/// check the UI without anyone looking at the screen.
struct DevShot {
    path: std::path::PathBuf,
    frame: u32,
    saved: u32,
}

impl App {
    pub fn new(paths: Paths, mut settings: Settings, mut profiles: Vec<Profile>) -> Self {
        let mut sel = profiles.iter().position(|p| p.id == settings.selected_profile).unwrap_or(0);
        // Dev only, with LEAN_DEV_SCREENSHOT: show this profile file (kept in memory, never saved).
        if let (Some(_), Some(file)) = (std::env::var_os("LEAN_DEV_SCREENSHOT"), std::env::var_os("LEAN_DEV_PROFILE")) {
            if let Some(p) = std::fs::read(file).ok().and_then(|b| serde_json::from_slice::<Profile>(&b).ok()) {
                profiles.push(p);
                sel = profiles.len() - 1;
            }
        }
        let optifine_jar = prepare::find_optifine(&paths)
            .and_then(|p| p.file_name().map(|n| n.to_string_lossy().into_owned()));
        if optifine_jar.is_none() {
            settings.use_optifine = false;
        }
        let accounts = Accounts::load(&paths);
        let settings_sky = settings.sky.clone();
        let found = import::Found::locate();
        Self {
            import_choice: import::Choice::defaults(&found),
            found,
            ms_name: accounts.session().map(|s| s.name),
            client_id_buf: String::new(),
            client_id_edit: false,
            login: None,
            accent: Accent::from_name(settings.accent.as_deref()),
            styled_for: None,
            logo: None,
            logo_tried: false,
            window_size: None,
            glass: false,
            backdrop_asked: None,
            paths,
            settings,
            profiles,
            sel,
            tab: Tab::Home,
            // Dev only: LEAN_DEV_IMPORT with LEAN_DEV_SCREENSHOT shows the import dialog in the shots.
            dialog: if std::env::var_os("LEAN_DEV_SCREENSHOT").is_some() && std::env::var_os("LEAN_DEV_IMPORT").is_some() { Dialog::Import } else { Dialog::None },
            dialog_text: String::new(),
            key_edit: Default::default(),
            save_due: None,
            error: None,
            note: None,
            progress: Arc::new(Progress::new()),
            job: None,
            optifine_jar,
            dev_shot: std::env::var_os("LEAN_DEV_SCREENSHOT").map(|p| DevShot { path: p.into(), frame: 0, saved: 0 }),
            // Dev only: LEAN_DEV_SKY=day|night with LEAN_DEV_SCREENSHOT shows that sky (not saved).
            sky: Sky::from_name(
                std::env::var("LEAN_DEV_SKY").ok().filter(|_| std::env::var_os("LEAN_DEV_SCREENSHOT").is_some()).or(settings_sky).as_deref(),
            ),
            hud_view: View { snap: true, grid: false, safe: false, selected: "toggleSprint" },
            sel_size: None,
            on_screen: 0,
            mod_query: String::new(),
            mod_cat: None,
            history: Vec::new(),
            future: Vec::new(),
            history_for: String::new(),
            last_change: None,
            title_h: TITLE_H,
        }
    }

    fn dev_screenshot(&mut self, ctx: &egui::Context) {
        let image = ctx.input(|i| {
            i.events.iter().find_map(|e| match e {
                egui::Event::Screenshot { image, .. } => Some(image.clone()),
                _ => None,
            })
        });
        let Some(shot) = self.dev_shot.as_mut() else { return };
        ctx.request_repaint();
        match image {
            None => {
                shot.frame += 1;
                if shot.frame == 10 {
                    ctx.send_viewport_cmd(egui::ViewportCommand::Screenshot);
                }
            }
            Some(image) => {
                let path = match shot.saved {
                    0 => shot.path.clone(),
                    1 => shot.path.with_extension("profiles.png"),
                    _ => shot.path.with_extension("settings.png"),
                };
                match save_png(&path, &image) {
                    Ok(()) => log::info(format!("dev screenshot saved: {}", path.display())),
                    Err(e) => log::error(format!("dev screenshot failed: {e:#}")),
                }
                shot.saved += 1;
                shot.frame = 0;
                match shot.saved {
                    1 => self.tab = Tab::Profiles,
                    2 => self.tab = Tab::Settings,
                    _ => ctx.send_viewport_cmd(egui::ViewportCommand::Close),
                }
            }
        }
    }

    fn busy(&self) -> bool {
        self.job.is_some()
    }

    fn save_settings(&mut self) {
        if let Err(e) = self.settings.save(&self.paths) {
            self.fail(format!("Could not save settings: {e:#}"));
        }
    }

    fn fail(&mut self, msg: String) {
        log::error(&msg);
        self.error = Some(msg);
    }

    fn save_profile_now(&mut self) {
        self.save_due = None;
        if let Some(p) = self.profiles.get(self.sel) {
            if let Err(e) = profile::save(&self.paths, p) {
                let msg = format!("Could not save profile: {e:#}");
                self.fail(msg);
            }
        }
    }

    fn select(&mut self, idx: usize) {
        if self.save_due.is_some() {
            self.save_profile_now();
        }
        self.sel = idx.min(self.profiles.len().saturating_sub(1));
        self.settings.selected_profile = self.profiles[self.sel].id.clone();
        self.save_settings();
    }

    fn add_profile(&mut self, p: Profile) {
        if let Err(e) = profile::save(&self.paths, &p) {
            self.fail(format!("Could not save profile: {e:#}"));
            return;
        }
        let id = p.id.clone();
        self.profiles.push(p);
        self.profiles.sort_by(|a, b| a.name.to_lowercase().cmp(&b.name.to_lowercase()).then(a.id.cmp(&b.id)));
        let idx = self.profiles.iter().position(|x| x.id == id).unwrap_or(0);
        self.select(idx);
    }

    fn open_import(&mut self) {
        self.found = import::Found::locate();
        self.import_choice = import::Choice::defaults(&self.found);
        self.dialog = Dialog::Import;
    }

    fn run_import(&mut self) {
        if self.save_due.is_some() {
            self.save_profile_now();
        }
        let report = import::run(&self.paths, &self.found, &self.import_choice, &self.profiles, import::screen_size());
        for p in &report.profiles {
            match self.profiles.iter_mut().find(|x| x.id == p.id) {
                Some(x) => *x = p.clone(),
                None => self.profiles.push(p.clone()),
            }
        }
        self.profiles.sort_by(|a, b| a.name.to_lowercase().cmp(&b.name.to_lowercase()).then(a.id.cmp(&b.id)));
        let select = report.select.clone().or_else(|| report.profiles.first().map(|p| p.id.clone()));
        let current = self.profiles.get(self.sel).map(|p| p.id.clone());
        let id = select.or(current);
        self.sel = id.and_then(|id| self.profiles.iter().position(|p| p.id == id)).unwrap_or(0);
        self.settings.selected_profile = self.profiles[self.sel].id.clone();
        self.key_edit.clear(); // the key fields show the selected profile again
        self.settings.import_offered = true;
        self.save_settings();
        if report.problems.is_empty() {
            log::info(report.summary());
            self.note = Some(report.summary());
        } else {
            self.fail(format!("{} Details are in the launcher log.", report.summary()));
        }
    }

    fn import_dialog(&mut self, ctx: &egui::Context) {
        let mut close = false;
        let mut confirm = false;
        let has_mc = self.found.minecraft.is_some();
        let c = &mut self.import_choice;
        // The list scrolls when the window is short, so Import and Cancel always stay in view.
        let list_max = (ctx.screen_rect().height() - 250.0).max(120.0);
        egui::Window::new("Import settings").collapsible(false).resizable(false).anchor(egui::Align2::CENTER_CENTER, [0.0, 0.0]).show(ctx, |ui| {
            ui.set_width(440.0);
            egui::ScrollArea::vertical().max_height(list_max).auto_shrink([false, true]).show(ui, |ui| {
                if has_mc {
                    ui.label(RichText::new("FROM .MINECRAFT").size(11.5).color(TEXT_3));
                    ui.checkbox(&mut c.options, "Game settings: sensitivity, keybinds, video, sound");
                    ui.checkbox(&mut c.packs, "Resource packs (shared with .minecraft, not copied)");
                    ui.checkbox(&mut c.servers, "Server list");
                    ui.add_space(8.0);
                }
                if self.found.lunar.is_some() {
                    ui.label(RichText::new("FROM LUNAR CLIENT").size(11.5).color(TEXT_3));
                    if self.found.waypoints_file().is_some() {
                        ui.checkbox(&mut c.waypoints, "Waypoints (each server's current map)");
                    }
                    ui.add_space(4.0);
                    ui.label(RichText::new("Profiles").color(TEXT_2));
                    egui::Grid::new("lunar-profiles").num_columns(2).spacing([16.0, 2.0]).show(ui, |ui| {
                        for (i, (lp, on)) in self.found.profiles.iter().zip(c.profiles.iter_mut()).enumerate() {
                            let label = if lp.active { format!("{} (in use)", lp.name) } else { lp.name.clone() };
                            ui.checkbox(on, label);
                            if i % 2 == 1 {
                                ui.end_row();
                            }
                        }
                    });
                    ui.add_space(4.0);
                    ui.label(RichText::new("Profiles bring each mod's on/off, HUD position and look. Fine-tune in game with Right Shift.").size(12.0).color(TEXT_3));
                }
            });
            ui.add_space(6.0);
            ui.label(RichText::new("Lean's own files that get replaced are kept as .before-import. Close Lean's game first; it saves its settings when it quits.").size(12.0).color(TEXT_3));
            ui.add_space(8.0);
            ui.horizontal(|ui| {
                let any = c.options || c.packs || c.servers || c.waypoints || c.profiles.iter().any(|b| *b);
                if ui.add_enabled(any, egui::Button::new(RichText::new("Import").strong())).clicked() {
                    confirm = true;
                }
                if ui.button("Cancel").clicked() {
                    close = true;
                }
            });
        });
        if confirm {
            self.run_import();
            close = true;
        }
        if close {
            self.dialog = Dialog::None;
        }
    }

    fn import_section(&mut self, ui: &mut Ui, p: &Palette) {
        let found = self.found.any();
        ui.label(if found {
            "Bring over your sensitivity, keybinds, resource packs, servers, waypoints and Lunar profiles."
        } else {
            "No Minecraft or Lunar Client install was found on this PC."
        });
        ui.add_space(8.0);
        if ui.add_enabled_ui(found, |ui| accent_button(ui, "Import from Lunar / Minecraft", p)).inner.clicked() {
            self.open_import();
        }
    }

    fn ids(&self) -> Vec<String> {
        self.profiles.iter().map(|p| p.id.clone()).collect()
    }

    fn duplicate(&mut self) {
        let Some(src) = self.profiles.get(self.sel).cloned() else { return };
        let name = format!("{} copy", src.name);
        let mut p = src;
        p.id = profile::unique_id(&profile::slugify(&name), &self.ids());
        p.name = name;
        self.add_profile(p);
    }

    fn delete_selected(&mut self) {
        if self.profiles.len() <= 1 {
            return;
        }
        let id = self.profiles[self.sel].id.clone();
        if let Err(e) = profile::delete(&self.paths, &id) {
            self.fail(format!("Could not delete profile: {e:#}"));
            return;
        }
        self.save_due = None;
        self.profiles.remove(self.sel);
        self.select(self.sel);
    }

    fn poll_job(&mut self, ctx: &egui::Context) {
        let Some(rx) = &self.job else { return };
        match rx.try_recv() {
            Ok(Ok(_pid)) => {
                // The game runs on its own now; nothing else should keep running beside it.
                ctx.send_viewport_cmd(egui::ViewportCommand::Close);
            }
            Ok(Err(msg)) => {
                self.job = None;
                // The launch may have renewed the sign-in, or dropped one Microsoft refused.
                self.reload_account();
                self.fail(msg);
            }
            Err(TryRecvError::Empty) => ctx.request_repaint_after(Duration::from_millis(100)),
            Err(TryRecvError::Disconnected) => {
                self.job = None;
                self.reload_account();
                self.fail("The launch task stopped unexpectedly".into());
            }
        }
    }

    fn start_play(&mut self, ctx: &egui::Context) {
        if self.save_due.is_some() {
            self.save_profile_now();
        }
        if self.ms_name.is_none() {
            self.tab = Tab::Settings;
            self.error = Some(accounts::NOT_SIGNED_IN.into());
            return;
        }
        let Some(profile) = self.profiles.get(self.sel).cloned() else { return };
        self.error = None;
        self.note = None;
        self.progress.reset();
        let (paths, settings, pg) = (self.paths.clone(), self.settings.clone(), self.progress.clone());
        let (tx, rx) = channel();
        let ctx2 = ctx.clone();
        std::thread::spawn(move || {
            let r = launch::play(&paths, &settings, &profile, &pg).map_err(|e| format!("{e:#}"));
            let _ = tx.send(r);
            ctx2.request_repaint();
        });
        self.job = Some(rx);
    }

    /// Changes the accent; `save` writes launcher.json (not while the hue slider is dragged).
    fn set_accent(&mut self, accent: Accent, save: bool) {
        self.accent = accent;
        self.settings.accent = (accent != Accent::RED).then(|| accent.name());
        if save {
            self.save_settings();
        }
    }

    // ------------------------------------------------------------ account

    fn reload_account(&mut self) {
        self.ms_name = Accounts::load(&self.paths).session().map(|s| s.name);
    }

    /// Read, change and save accounts.json, so a token the Play task renewed is never
    /// overwritten with an older copy.
    fn update_accounts(&mut self, change: impl FnOnce(&mut Accounts) -> anyhow::Result<()>) -> bool {
        let mut a = Accounts::load(&self.paths);
        match change(&mut a).and_then(|_| a.save(&self.paths)) {
            Ok(()) => true,
            Err(e) => {
                self.fail(format!("Could not save the account: {e:#}"));
                false
            }
        }
    }

    fn start_login(&mut self, ctx: &egui::Context, client_id: String) {
        let cancel = Arc::new(AtomicBool::new(false));
        let (tx, rx) = channel();
        let (cancel2, ctx2) = (cancel.clone(), ctx.clone());
        std::thread::spawn(move || {
            let events = tx.clone();
            let ctx3 = ctx2.clone();
            let result = msauth::sign_in(&client_id, &cancel2, &mut |event| {
                let _ = events.send(LoginMsg::Event(event));
                ctx3.request_repaint();
            });
            let _ = tx.send(LoginMsg::Done(result));
            ctx2.request_repaint();
        });
        self.error = None;
        self.note = None;
        self.login = Some(Login { rx, cancel, code: None, status: "Contacting Microsoft".into() });
    }

    /// Stops a sign-in in progress; its thread stores nothing and exits at the next check.
    fn cancel_login(&mut self) {
        if let Some(login) = self.login.take() {
            login.cancel.store(true, Ordering::Relaxed);
            log::info("Microsoft sign-in cancelled");
        }
    }

    fn poll_login(&mut self, ctx: &egui::Context) {
        let Some(login) = self.login.as_mut() else { return };
        let mut done = None;
        loop {
            match login.rx.try_recv() {
                Ok(LoginMsg::Event(LoginEvent::Code { user_code, verification_uri, expires_in })) => {
                    login.code = Some(ShownCode {
                        uri_trusted: msauth::checked_verification_uri(&verification_uri).is_some(),
                        user_code,
                        uri: verification_uri,
                        expires: Instant::now() + Duration::from_secs(expires_in),
                    });
                }
                Ok(LoginMsg::Event(LoginEvent::Status(s))) => login.status = s.to_string(),
                Ok(LoginMsg::Done(result)) => {
                    done = Some(result);
                    break;
                }
                Err(TryRecvError::Empty) => break,
                Err(TryRecvError::Disconnected) => {
                    done = Some(Err(AuthError::Failed("The sign-in task stopped unexpectedly.".into())));
                    break;
                }
            }
        }
        let Some(result) = done else {
            // Keeps the expiry countdown moving.
            ctx.request_repaint_after(Duration::from_millis(500));
            return;
        };
        self.login = None;
        match result {
            Ok(session) => self.finish_login(session),
            Err(AuthError::Cancelled) => {}
            Err(e) => self.fail(e.to_string()),
        }
    }

    fn finish_login(&mut self, session: Session) {
        let name = session.name.clone();
        let stored = self.update_accounts(|a| a.store(&session));
        if stored {
            log::info(format!("Microsoft sign-in complete: {name}"));
            self.error = None;
            self.note = Some(format!("Signed in as {name}"));
            self.ms_name = Some(name);
        }
    }

    fn sign_out(&mut self) {
        if self.update_accounts(|a| {
            a.sign_out();
            Ok(())
        }) {
            log::info("Signed out of the Microsoft account");
            self.ms_name = None;
            self.note = Some("Signed out".into());
        }
    }

    // ------------------------------------------------------------ frame: sidebar and title bar

    fn sidebar(&mut self, ui: &mut Ui, p: &Palette) {
        // Logo and name; dragging here moves the window.
        let (rect, resp) = ui.allocate_exact_size(vec2(ui.available_width(), 30.0), Sense::click_and_drag());
        if resp.drag_started_by(egui::PointerButton::Primary) {
            ui.ctx().send_viewport_cmd(egui::ViewportCommand::StartDrag);
        }
        let logo_rect = Rect::from_min_size(pos2(rect.left() + 6.0, rect.center().y - 14.0), Vec2::splat(28.0));
        theme::radial(ui.painter(), logo_rect.center(), vec2(34.0, 30.0), theme::mul_alpha(p.soft_glow, 0.8));
        if let Some(logo) = &self.logo {
            logo.paint(ui, logo_rect, self.accent);
        }
        let mut job = egui::text::LayoutJob::default();
        job.append("LEAN", 0.0, egui::TextFormat { font_id: theme::semibold(13.0), color: TEXT, extra_letter_spacing: 4.9, ..Default::default() });
        let galley = ui.painter().layout_job(job);
        ui.painter().galley(pos2(logo_rect.right() + 10.0, rect.center().y - galley.size().y / 2.0), galley, TEXT);
        ui.add_space(22.0);

        let busy = self.busy();
        ui.add_enabled_ui(!busy, |ui| {
            ui.spacing_mut().item_spacing.y = 2.0;
            for (tab, icon, label) in [(Tab::Home, Icon::Home, "Home"), (Tab::Profiles, Icon::Profiles, "Profiles"), (Tab::Settings, Icon::Settings, "Settings")] {
                if nav_item(ui, icon, label, self.tab == tab, p).clicked() {
                    self.tab = tab;
                }
            }
        });

        ui.with_layout(egui::Layout::bottom_up(egui::Align::Min), |ui| {
            let (dot, status) = if busy {
                (p.c, "Launching…")
            } else if self.ms_name.is_some() {
                (theme::GREEN, "Ready to play")
            } else {
                (theme::AMBER, "Sign in to play")
            };
            let (row, _) = ui.allocate_exact_size(vec2(ui.available_width(), 16.0), Sense::hover());
            let painter = ui.painter();
            let c = pos2(row.left() + 7.5, row.center().y);
            theme::glow(painter, Rect::from_center_size(c, Vec2::splat(7.0)), 3.5, theme::mul_alpha(dot, 0.7), 8.0);
            painter.circle_filled(c, 3.5, dot);
            painter.text(pos2(row.left() + 19.0, row.center().y), egui::Align2::LEFT_CENTER, status, theme::regular(11.5), TEXT_2);
            painter.hline(row.x_range(), row.top() - 12.0, Stroke::new(1.0_f32, white(18)));
            ui.add_space(20.0);
            if self.account_chip(ui, p).clicked() && !busy {
                self.tab = Tab::Settings;
            }
        });
    }

    fn account_chip(&self, ui: &mut Ui, p: &Palette) -> egui::Response {
        let (rect, resp) = ui.allocate_exact_size(vec2(ui.available_width(), 46.0), Sense::click());
        let painter = ui.painter();
        painter.rect_filled(rect, 11.0, white(if resp.hovered() { 13 } else { 8 }));
        painter.rect_stroke(rect, 11.0, Stroke::new(1.0_f32, white(if resp.hovered() { 36 } else { 20 })));
        let avatar = Rect::from_min_size(pos2(rect.left() + 8.0, rect.center().y - 15.0), Vec2::splat(30.0));
        avatar_tile(painter, avatar, 8.0, p, &initials(self.ms_name.as_deref()), 12.0);
        let (name, sub) = match &self.ms_name {
            Some(n) => (n.as_str(), "Microsoft account"),
            None => ("Not signed in", "Sign in under Settings"),
        };
        let x = avatar.right() + 10.0;
        painter.text(pos2(x, rect.center().y - 8.0), egui::Align2::LEFT_CENTER, name, theme::regular(13.0), TEXT);
        painter.text(pos2(x, rect.center().y + 8.0), egui::Align2::LEFT_CENTER, sub, theme::regular(11.0), TEXT_3);
        resp.on_hover_cursor(egui::CursorIcon::PointingHand)
    }

    /// The top row of the content area: the page's title (on Profiles also the profile tabs and
    /// actions), the window buttons, and empty space that drags the window.
    fn title_bar(&mut self, ui: &mut Ui, p: &Palette) {
        let full = ui.available_width();
        let top = ui.cursor().min;
        let row = Rect::from_min_size(top, vec2(full, self.title_h.max(TITLE_H)));
        // The drag area goes first, so everything drawn on it later takes the clicks.
        let drag = ui.interact(row, ui.id().with("title-drag"), Sense::click_and_drag());
        let maximized = is_maximized(ui.ctx());
        if drag.double_clicked() {
            ui.ctx().send_viewport_cmd(egui::ViewportCommand::Maximized(!maximized));
        } else if drag.drag_started_by(egui::PointerButton::Primary) {
            ui.ctx().send_viewport_cmd(egui::ViewportCommand::StartDrag);
        }
        let painter = ui.painter().clone();
        let mid = top.y + TITLE_H / 2.0;
        // Window buttons.
        let buttons = [
            (Icon::Minimize, "Minimize", egui::ViewportCommand::Minimized(true)),
            if maximized {
                (Icon::Restore, "Restore", egui::ViewportCommand::Maximized(false))
            } else {
                (Icon::Maximize, "Maximize", egui::ViewportCommand::Maximized(true))
            },
            (Icon::Close, "Close", egui::ViewportCommand::Close),
        ];
        let buttons_w = 32.0 * 3.0 + 4.0;
        for (i, (icon, label, cmd)) in buttons.into_iter().enumerate() {
            let b = Rect::from_min_size(pos2(top.x + full - buttons_w + i as f32 * 34.0, mid - 14.0), vec2(32.0, 28.0));
            let resp = ui.interact(b, ui.id().with(label), Sense::click()).on_hover_text(label);
            let is_close = matches!(icon, Icon::Close);
            if resp.hovered() {
                let fill = if is_close { Color32::from_rgba_unmultiplied(232, 17, 35, 210) } else { white(20) };
                painter.rect_filled(b, 7.0, fill);
            }
            let size = if matches!(icon, Icon::Maximize | Icon::Restore) { 11.0 } else { 14.0 };
            theme::icons::paint(&painter, icon, Rect::from_center_size(b.center(), Vec2::splat(size)), C4);
            if resp.clicked() {
                ui.ctx().send_viewport_cmd(cmd);
            }
        }
        let right = top.x + full - buttons_w - 14.0;
        let mut height = TITLE_H;
        match self.tab {
            Tab::Home => {
                let mut job = egui::text::LayoutJob::default();
                job.append("MINECRAFT 1.7.10 · POT PVP", 0.0, egui::TextFormat { font_id: theme::regular(11.5), color: TEXT_3, extra_letter_spacing: 1.6, ..Default::default() });
                let g = painter.layout_job(job);
                painter.galley(pos2(top.x, mid - g.size().y / 2.0), g, TEXT_3);
            }
            Tab::Settings => {
                painter.text(pos2(top.x, mid), egui::Align2::LEFT_CENTER, "Settings", theme::semibold(20.0), TEXT);
            }
            Tab::Profiles => height = self.profiles_header(ui, p, top, right),
        }
        self.title_h = height;
        ui.allocate_rect(Rect::from_min_size(top, vec2(full, height)), Sense::hover());
    }

    /// Profiles title row: the title, a tab per profile with its mod count, New, and the
    /// profile's actions. Returns the row's height (the tabs wrap when there are many).
    fn profiles_header(&mut self, ui: &mut Ui, p: &Palette, top: egui::Pos2, right: f32) -> f32 {
        let painter = ui.painter().clone();
        let mid = top.y + TITLE_H / 2.0;
        let title = painter.layout_no_wrap("Profiles".into(), theme::semibold(20.0), TEXT);
        let title_w = title.size().x;
        painter.galley(pos2(top.x, mid - title.size().y / 2.0), title, TEXT);
        let busy = self.busy();

        // Actions, right-aligned before the window buttons.
        let actions: [(&str, &str, bool); 4] = [(ico::PENCIL, "Rename", false), (ico::COPY, "Duplicate", false), (ico::EXPORT, "Export", false), (ico::TRASH, "Delete", true)];
        let actions_w = 4.0 * 30.0 + 3.0 * 4.0;
        let divider_x = right - 7.0;
        painter.vline(divider_x, (mid - 10.0)..=(mid + 10.0), Stroke::new(1.0_f32, white(20)));
        let mut x = divider_x - 14.0 - actions_w;
        let mut clicked = None;
        for (i, (icon, label, danger)) in actions.into_iter().enumerate() {
            let r = Rect::from_min_size(pos2(x, mid - 15.0), Vec2::splat(30.0));
            let enabled = !busy && (i != 3 || self.profiles.len() > 1);
            if icon_button(ui, r, icon, label, danger, enabled).clicked() {
                clicked = Some(i);
            }
            x += 34.0;
        }
        match clicked {
            Some(0) => {
                self.dialog_text = self.profiles.get(self.sel).map(|p| p.name.clone()).unwrap_or_default();
                self.dialog = Dialog::Rename;
            }
            Some(1) => self.duplicate(),
            Some(2) => self.export_selected(),
            Some(3) => self.dialog = Dialog::Delete,
            _ => {}
        }

        // Profile tabs in a pill, wrapping onto more rows when they don't fit.
        let x0 = top.x + title_w + 14.0;
        let x_max = divider_x - 14.0 - actions_w - 14.0;
        let items: Vec<(String, String)> = self.profiles.iter().map(|pr| (pr.name.clone(), catalog::on_count(&catalog::to_value(pr)).to_string())).collect();
        let name_font = theme::regular(12.5);
        let count_font = theme::regular(11.0);
        let widths: Vec<f32> = items
            .iter()
            .map(|(n, c)| 22.0 + painter.layout_no_wrap(n.clone(), name_font.clone(), TEXT).size().x + 7.0 + painter.layout_no_wrap(c.clone(), count_font.clone(), TEXT).size().x)
            .collect();
        let (pad, gap, h) = (3.0, 2.0, 28.0);
        let mut slots: Vec<Rect> = Vec::new();
        let (mut cx, mut cy, mut used_w) = (x0 + pad, top.y + pad, 0.0_f32);
        for w in widths.iter().copied().chain(std::iter::once(28.0)) {
            if cx + w > x_max - pad && cx > x0 + pad {
                cx = x0 + pad;
                cy += h + gap;
            }
            let r = Rect::from_min_size(pos2(cx, cy), vec2(w, h));
            used_w = used_w.max(r.right() - x0 + pad);
            slots.push(r);
            cx += w + gap;
        }
        let bottom = slots.last().map(|r| r.bottom()).unwrap_or(top.y + h) + pad;
        let pill = Rect::from_min_max(pos2(x0, top.y), pos2(x0 + used_w, bottom));
        painter.rect_filled(pill, 10.0, white(8));
        painter.rect_stroke(pill, 10.0, Stroke::new(1.0_f32, white(20)));
        let mut pick = None;
        for (i, ((name, count), r)) in items.iter().zip(&slots).enumerate() {
            let resp = ui.interact(*r, ui.id().with(("ptab", i)), if busy { Sense::hover() } else { Sense::click() });
            let on = i == self.sel;
            if on {
                theme::glow(&painter, *r, 7.0, theme::mul_alpha(p.soft_glow, 0.4), 14.0);
                theme::h_gradient(&painter, *r, 7.0, |t| theme::lerp(p.soft, white(10), t));
                painter.rect_stroke(*r, 7.0, Stroke::new(1.0_f32, white(36)));
            } else if resp.hovered() {
                painter.rect_filled(*r, 7.0, white(10));
            }
            let g = painter.layout_no_wrap(name.clone(), name_font.clone(), if on { Color32::WHITE } else { TEXT_2 });
            let nx = r.left() + 11.0;
            let gw = g.size().x;
            painter.galley(pos2(nx, r.center().y - g.size().y / 2.0), g, TEXT);
            painter.text(pos2(nx + gw + 7.0, r.center().y + 0.5), egui::Align2::LEFT_CENTER, count, count_font.clone(), TEXT_3);
            if resp.clicked() {
                pick = Some(i);
            }
            resp.on_hover_cursor(egui::CursorIcon::PointingHand);
        }
        if let Some(plus) = slots.last() {
            let resp = ui.interact(*plus, ui.id().with("ptab-new"), if busy { Sense::hover() } else { Sense::click() }).on_hover_text("New profile");
            dashed_round(&painter, *plus, white(if resp.hovered() { 70 } else { 41 }));
            theme::icons::path(&painter, ico::PLUS, Rect::from_center_size(plus.center(), Vec2::splat(14.0)), TEXT_2, 1.8);
            if resp.clicked() {
                self.dialog_text.clear();
                self.dialog = Dialog::New;
            }
        }
        if let Some(i) = pick {
            if i != self.sel {
                self.select(i);
            }
        }
        (bottom - top.y).max(TITLE_H)
    }

    /// Errors and short notes, under the title bar.
    fn banners(&mut self, ui: &mut Ui) {
        if let Some(err) = self.error.clone() {
            ui.add_space(6.0);
            let frame = egui::Frame::none()
                .fill(Color32::from_rgba_unmultiplied(255, 61, 82, 26))
                .stroke(Stroke::new(1.0_f32, Color32::from_rgba_unmultiplied(255, 120, 135, 90)))
                .rounding(12.0)
                .inner_margin(egui::Margin::symmetric(14.0, 10.0));
            frame.show(ui, |ui| {
                ui.set_width(ui.available_width());
                ui.horizontal(|ui| {
                    let w = ui.available_width() - 90.0;
                    ui.add_sized([w, 0.0], egui::Label::new(RichText::new(err).color(theme::ERROR)).wrap());
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if ui.small_button("Dismiss").clicked() {
                            self.error = None;
                        }
                    });
                });
            });
        } else if let Some(note) = self.note.clone() {
            ui.add_space(6.0);
            theme::card_frame().inner_margin(egui::Margin::symmetric(14.0, 8.0)).rounding(12.0).show(ui, |ui| {
                ui.set_width(ui.available_width());
                ui.horizontal(|ui| {
                    ui.label(RichText::new(note).color(TEXT_2));
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if ui.small_button("✕").on_hover_text("Dismiss").clicked() {
                            self.note = None;
                        }
                    });
                });
            });
        } else if !self.settings.import_offered && self.found.any() && matches!(self.dialog, Dialog::None) {
            ui.add_space(6.0);
            theme::card_frame().inner_margin(egui::Margin::symmetric(14.0, 8.0)).rounding(12.0).show(ui, |ui| {
                ui.set_width(ui.available_width());
                ui.horizontal(|ui| {
                    let what = if self.found.profiles.is_empty() { "Minecraft" } else { "Lunar Client" };
                    ui.label(RichText::new(format!("Found your {what} settings. Bring over your sensitivity, packs and keybinds?")).color(TEXT_2));
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if ui.small_button("No thanks").clicked() {
                            self.settings.import_offered = true;
                            self.save_settings();
                        }
                        if ui.small_button("Import…").clicked() {
                            self.open_import();
                        }
                    });
                });
            });
        }
    }

    // ------------------------------------------------------------ Home

    fn home(&mut self, ui: &mut Ui, p: &Palette, avail_h: f32) {
        // The banner takes what the cards and the stats line leave, within limits.
        let cards_h = 4.0 * 58.0 + 3.0 * 6.0 + 14.0 * 2.0 + 26.0 + 10.0;
        let banner_h = (avail_h - cards_h - 14.0 - 14.0 - 18.0).clamp(220.0, 330.0);
        self.banner(ui, p, banner_h);
        ui.add_space(14.0);
        let gap = 14.0;
        let w = (ui.available_width() - gap) / 2.0;
        let busy = self.busy();
        ui.horizontal_top(|ui| {
            ui.spacing_mut().item_spacing.x = gap;
            ui.vertical(|ui| {
                ui.set_width(w);
                ui.add_enabled_ui(!busy, |ui| self.profile_picker(ui, p));
            });
            ui.vertical(|ui| {
                ui.set_width(w);
                news_card(ui, p);
            });
        });
        ui.add_space(14.0);
        ui.horizontal_wrapped(|ui| {
            ui.spacing_mut().item_spacing = vec2(22.0, 8.0);
            let optifine = match (&self.optifine_jar, self.settings.use_optifine) {
                (Some(_), true) => "OptiFine HD U E7",
                _ => "OptiFine off",
            };
            stat(ui, Icon::Chip, &format!("{} MB memory", self.settings.memory_mb));
            stat(ui, Icon::Spark, optifine);
            stat(ui, Icon::Cup, "Java 8, bundled");
            stat(ui, Icon::Power, "No background processes");
        });
    }

    /// The Play banner: the sky, a greeting, Play and the version.
    fn banner(&mut self, ui: &mut Ui, p: &Palette, h: f32) {
        let (rect, _) = ui.allocate_exact_size(vec2(ui.available_width(), h), Sense::hover());
        let painter = ui.painter().clone();
        let r = 16.0;
        theme::glow(&painter, rect.translate(vec2(0.0, 24.0)), r, Color32::from_black_alpha(128), 70.0);
        theme::glow(&painter, rect, r, theme::mul_alpha(p.soft_glow, 0.5), 40.0);
        let ctx = ui.ctx().clone();
        let animating = sky::paint(&painter, rect, r, self.sky, ctx.input(|i| i.time), p);
        // About 10 frames a second, only while the window has focus (about 6% of one core).
        if animating && ctx.input(|i| i.focused) && self.dev_shot.is_none() {
            ctx.request_repaint_after(Duration::from_millis(100));
        }
        painter.rect_stroke(rect, r, Stroke::new(1.0_f32, white(26)));

        // Sky mode, top right.
        let modes = [(Sky::Cycle, ico::CYCLE, "Cycle"), (Sky::Day, ico::SUN, "Day"), (Sky::Night, ico::MOON, "Night")];
        let font = theme::regular(11.5);
        let widths: Vec<f32> = modes.iter().map(|(_, _, l)| 8.0 + 12.0 + 5.0 + painter.layout_no_wrap(l.to_string(), font.clone(), TEXT).size().x + 8.0).collect();
        let total = widths.iter().sum::<f32>() + 2.0 * (modes.len() - 1) as f32 + 6.0;
        let group = Rect::from_min_size(pos2(rect.right() - 12.0 - total, rect.top() + 12.0), vec2(total, 30.0));
        painter.rect_filled(group, 9.0, Color32::from_rgba_premultiplied(5, 5, 6, 153));
        painter.rect_stroke(group, 9.0, Stroke::new(1.0_f32, white(31)));
        let mut x = group.left() + 3.0;
        let mut picked = None;
        for ((mode, icon, label), w) in modes.into_iter().zip(widths) {
            let b = Rect::from_min_size(pos2(x, group.top() + 3.0), vec2(w, 24.0));
            let resp = ui.interact(b, ui.id().with(("sky", label)), Sense::click());
            let on = self.sky == mode;
            if on {
                painter.rect_filled(b, 6.0, white(36));
            } else if resp.hovered() {
                painter.rect_filled(b, 6.0, white(14));
            }
            let color = if on { Color32::WHITE } else { TEXT_2 };
            theme::icons::path(&painter, icon, Rect::from_min_size(pos2(b.left() + 8.0, b.center().y - 6.0), Vec2::splat(12.0)), color, 1.9);
            painter.text(pos2(b.left() + 25.0, b.center().y), egui::Align2::LEFT_CENTER, label, font.clone(), color);
            if resp.on_hover_cursor(egui::CursorIcon::PointingHand).clicked() {
                picked = Some(mode);
            }
            x += w + 2.0;
        }
        if let Some(mode) = picked {
            self.sky = mode;
            self.settings.sky = mode.name();
            self.save_settings();
        }

        // Greeting, Play and version, from the bottom left.
        let left = rect.left() + 28.0;
        let row_top = rect.bottom() - 24.0 - 46.0;
        let name = self.profiles.get(self.sel).map(|x| x.name.clone()).unwrap_or_default();
        let on = self.profiles.get(self.sel).map(|x| catalog::on_count(&catalog::to_value(x))).unwrap_or(0);
        let sub = painter.layout_no_wrap("Pick a profile and play. Lean closes once Minecraft starts.".into(), theme::regular(14.0), C4);
        let sub_top = row_top - 14.0 - sub.size().y;
        let mut job = egui::text::LayoutJob::default();
        let fmt = |color| egui::TextFormat { font_id: theme::semibold(36.0), color, extra_letter_spacing: -0.9, ..Default::default() };
        job.append("Welcome back", 0.0, fmt(TEXT));
        job.append(&format!(", {}.", self.ms_name.as_deref().unwrap_or("player")), 0.0, fmt(TEXT_2));
        let h1 = painter.layout_job(job);
        let h1_top = sub_top - 6.0 - h1.size().y;
        painter.galley(pos2(left, h1_top), h1, TEXT);
        painter.galley(pos2(left, sub_top), sub, C4);
        // The profile pill.
        let pill_font = theme::regular(11.5);
        let a = painter.layout_no_wrap(name.clone(), pill_font.clone(), E4);
        let b = painter.layout_no_wrap(format!(" · {on} mods on"), pill_font.clone(), TEXT_2);
        let pill = Rect::from_min_size(pos2(left, h1_top - 14.0 - 24.0), vec2(24.0 + a.size().x + b.size().x + 10.0, 24.0));
        painter.rect_filled(pill, 12.0, Color32::from_rgba_premultiplied(5, 5, 6, 153));
        painter.rect_stroke(pill, 12.0, Stroke::new(1.0_f32, white(31)));
        let dot = pos2(pill.left() + 13.0, pill.center().y);
        theme::glow(&painter, Rect::from_center_size(dot, Vec2::splat(6.0)), 3.0, p.glow, 8.0);
        painter.circle_filled(dot, 3.0, p.c);
        let aw = a.size().x;
        painter.galley(pos2(pill.left() + 24.0, pill.center().y - a.size().y / 2.0), a, E4);
        painter.galley(pos2(pill.left() + 24.0 + aw, pill.center().y - b.size().y / 2.0), b, TEXT_2);

        // Play (or progress, or sign in), then the version.
        let play = Rect::from_min_size(pos2(left, row_top), vec2(270.0_f32.min(rect.width() - 56.0 - 160.0), 46.0));
        let mut child = ui.new_child(egui::UiBuilder::new().max_rect(play).layout(egui::Layout::left_to_right(egui::Align::Center)));
        if self.busy() {
            let (frac, status) = self.progress.snapshot();
            theme::progress_bar(&mut child, p, frac, &status, play.size());
        } else if self.ms_name.is_none() {
            let resp = child.allocate_rect(play, Sense::click());
            painter.rect_filled(play, 11.0, Color32::from_rgba_premultiplied(5, 5, 7, 166));
            painter.rect_stroke(play, 11.0, Stroke::new(1.0_f32, white(if resp.hovered() { 70 } else { 41 })));
            let label = painter.layout_no_wrap("Sign in with Microsoft to play".into(), theme::regular(13.5), TEXT);
            let total = 16.0 + 10.0 + label.size().x;
            let x = play.center().x - total / 2.0;
            theme::icons::path(&painter, ico::USER, Rect::from_min_size(pos2(x, play.center().y - 8.0), Vec2::splat(16.0)), TEXT, 1.7);
            painter.galley(pos2(x + 26.0, play.center().y - label.size().y / 2.0), label, TEXT);
            if resp.on_hover_cursor(egui::CursorIcon::PointingHand).clicked() {
                self.tab = Tab::Settings;
            }
        } else if theme::play_button(&mut child, p, PlayLabel::Play(&name), play.size()).clicked() {
            let ctx = ui.ctx().clone();
            self.start_play(&ctx);
        }
        let ver_label = painter.layout_no_wrap("Version".into(), theme::regular(10.5), TEXT_2);
        let ver = painter.layout_no_wrap("1.7.10".into(), theme::regular(13.5), TEXT);
        let soon = painter.layout_no_wrap("1.8.9 SOON".into(), theme::regular(10.0), TEXT_2);
        let col_w = ver_label.size().x.max(ver.size().x);
        let chip = Rect::from_min_size(pos2(play.right() + 10.0, row_top), vec2(12.0 + col_w + 10.0 + soon.size().x + 14.0 + 12.0, 46.0));
        painter.rect_filled(chip, 11.0, Color32::from_rgba_premultiplied(5, 5, 6, 153));
        painter.rect_stroke(chip, 11.0, Stroke::new(1.0_f32, white(31)));
        painter.galley(pos2(chip.left() + 12.0, chip.center().y - ver_label.size().y - 0.5), ver_label, TEXT_2);
        painter.galley(pos2(chip.left() + 12.0, chip.center().y + 0.5), ver, TEXT);
        let tag = Rect::from_min_size(pos2(chip.left() + 12.0 + col_w + 10.0, chip.center().y - 9.0), vec2(soon.size().x + 14.0, 18.0));
        painter.rect_stroke(tag, 9.0, Stroke::new(1.0_f32, white(36)));
        painter.galley(tag.center() - soon.size() / 2.0, soon, TEXT_2);
    }

    fn profile_picker(&mut self, ui: &mut Ui, p: &Palette) {
        theme::card_frame().inner_margin(egui::Margin::same(14.0)).show(ui, |ui| {
            ui.set_width(ui.available_width());
            ui.spacing_mut().item_spacing.y = 10.0;
            let (head, _) = ui.allocate_exact_size(vec2(ui.available_width(), 26.0), Sense::hover());
            let painter = ui.painter().clone();
            card_label(&painter, pos2(head.left(), head.center().y), "CHOOSE A PROFILE", 11.5);
            // "+ New" (dashed) and "Manage", from the right.
            let new_g = painter.layout_no_wrap("New".into(), theme::regular(12.0), C4);
            let new_w = 9.0 + 12.0 + 5.0 + new_g.size().x + 9.0;
            let new_r = Rect::from_min_size(pos2(head.right() - new_w, head.top()), vec2(new_w, 26.0));
            let new = ui.interact(new_r, ui.id().with("home-new"), Sense::click());
            dashed_round(&painter, new_r, white(if new.hovered() { 70 } else { 41 }));
            theme::icons::path(&painter, ico::PLUS, Rect::from_min_size(pos2(new_r.left() + 9.0, new_r.center().y - 6.0), Vec2::splat(12.0)), C4, 1.9);
            painter.galley(pos2(new_r.left() + 26.0, new_r.center().y - new_g.size().y / 2.0), new_g, C4);
            let man_g = painter.layout_no_wrap("Manage".into(), theme::regular(12.0), TEXT_2);
            let man_r = Rect::from_min_size(pos2(new_r.left() - 6.0 - man_g.size().x - 18.0, head.top()), vec2(man_g.size().x + 18.0, 26.0));
            let manage = ui.interact(man_r, ui.id().with("home-manage"), Sense::click());
            if manage.hovered() {
                painter.rect_filled(man_r, 7.0, white(12));
            }
            painter.galley(man_r.center() - man_g.size() / 2.0, man_g, if manage.hovered() { TEXT } else { TEXT_2 });
            if new.on_hover_cursor(egui::CursorIcon::PointingHand).clicked() {
                self.dialog_text.clear();
                self.dialog = Dialog::New;
            }
            if manage.on_hover_cursor(egui::CursorIcon::PointingHand).clicked() {
                self.tab = Tab::Profiles;
            }

            let mut pick = None;
            egui::ScrollArea::vertical().id_salt("home-profiles").max_height(4.0 * 58.0 + 3.0 * 6.0).auto_shrink([false, true]).show(ui, |ui| {
                ui.spacing_mut().item_spacing.y = 6.0;
                for (i, prof) in self.profiles.iter().enumerate() {
                    let on = i == self.sel;
                    let (rect, resp) = ui.allocate_exact_size(vec2(ui.available_width(), 58.0), Sense::click());
                    let painter = ui.painter();
                    if on {
                        theme::glow(painter, rect, 10.0, theme::mul_alpha(p.soft_glow, 0.4), 20.0);
                        theme::h_gradient(painter, rect, 10.0, |t| theme::lerp(p.soft, white(8), t));
                        painter.rect_stroke(rect, 10.0, Stroke::new(1.0_f32, white(46)));
                    } else {
                        painter.rect_filled(rect, 10.0, white(if resp.hovered() { 12 } else { 6 }));
                        painter.rect_stroke(rect, 10.0, Stroke::new(1.0_f32, white(if resp.hovered() { 31 } else { 15 })));
                    }
                    let icon_box = Rect::from_min_size(pos2(rect.left() + 10.0, rect.center().y - 17.0), Vec2::splat(34.0));
                    painter.rect_filled(icon_box, 9.0, if on { p.soft } else { white(10) });
                    painter.rect_stroke(icon_box, 9.0, Stroke::new(1.0_f32, white(20)));
                    theme::icons::path(painter, profile_icon(&prof.name), Rect::from_center_size(icon_box.center(), Vec2::splat(17.0)), if on { p.icon } else { TEXT_2 }, 1.7);
                    let x = icon_box.right() + 12.0;
                    painter.text(pos2(x, rect.center().y - 8.5), egui::Align2::LEFT_CENTER, &prof.name, theme::regular(13.5), TEXT);
                    let n = catalog::on_count(&catalog::to_value(prof));
                    painter.text(pos2(x, rect.center().y + 9.5), egui::Align2::LEFT_CENTER, format!("{n} mods on"), theme::regular(11.5), TEXT_3);
                    let c = pos2(rect.right() - 22.0, rect.center().y);
                    painter.circle_stroke(c, 7.25, Stroke::new(1.5_f32, if on { p.c } else { white(56) }));
                    if on {
                        painter.circle_filled(c, 3.0, p.c);
                    }
                    if resp.on_hover_cursor(egui::CursorIcon::PointingHand).clicked() {
                        pick = Some(i);
                    }
                }
            });
            if let Some(i) = pick {
                if i != self.sel {
                    self.select(i);
                }
            }
        });
    }

    // ------------------------------------------------------------ Profiles

    fn profiles_page(&mut self, ui: &mut Ui, p: &Palette, avail_h: f32) {
        let Some(id) = self.profiles.get(self.sel).map(|x| x.id.clone()) else { return };
        if self.history_for != id {
            self.history_for = id;
            self.history.clear();
            self.future.clear();
            self.key_edit.clear();
        }
        let before = self.profiles[self.sel].clone();
        let mut changed = false;
        let mut gesture = false;
        ui.horizontal_top(|ui| {
            ui.spacing_mut().item_spacing.x = 14.0;
            ui.vertical(|ui| {
                ui.set_width(290.0);
                changed |= self.mods_panel(ui, p, avail_h.max(440.0));
            });
            ui.vertical(|ui| {
                ui.set_width(ui.available_width());
                ui.spacing_mut().item_spacing.y = 10.0;
                self.layout_toolbar(ui, p);
                let prof = &mut self.profiles[self.sel];
                let out = hud_preview(ui, prof, p, &mut self.hud_view);
                self.on_screen = out.on_screen;
                self.sel_size = out.selected_size;
                changed |= out.changed;
                gesture |= out.drag_started;
                changed |= self.mod_settings(ui, p);
            });
        });
        if changed {
            self.remember(before, gesture);
        }
    }

    /// Records the profile as it was before a change, for undo, and schedules the save.
    /// Changes less than 600 ms apart (a drag, a slider) count as one, unless `new_gesture`.
    fn remember(&mut self, before: Profile, new_gesture: bool) {
        let now = Instant::now();
        if new_gesture || self.last_change.map_or(true, |t| now.duration_since(t) > Duration::from_millis(600)) {
            self.history.push(before);
            if self.history.len() > 50 {
                self.history.remove(0);
            }
            self.future.clear();
        }
        self.last_change = Some(now);
        self.save_due = Some(now);
    }

    fn undo(&mut self) {
        if let Some(prev) = self.history.pop() {
            let cur = std::mem::replace(&mut self.profiles[self.sel], prev);
            self.future.push(cur);
            self.after_history_step();
        }
    }

    fn redo(&mut self) {
        if let Some(next) = self.future.pop() {
            let cur = std::mem::replace(&mut self.profiles[self.sel], next);
            self.history.push(cur);
            self.after_history_step();
        }
    }

    fn after_history_step(&mut self) {
        self.last_change = None;
        self.key_edit.clear();
        self.save_due = Some(Instant::now());
    }

    fn export_selected(&mut self) {
        let Some(prof) = self.profiles.get(self.sel).cloned() else { return };
        let Some(path) = rfd::FileDialog::new().set_file_name(format!("{}.json", prof.id)).add_filter("Lean profile", &["json"]).save_file() else { return };
        let written = serde_json::to_vec_pretty(&prof).map_err(anyhow::Error::from).and_then(|b| std::fs::write(&path, b).map_err(anyhow::Error::from));
        match written {
            Ok(()) => self.note = Some(format!("Exported {} to {}", prof.name, path.display())),
            Err(e) => self.fail(format!("Could not export the profile: {e:#}")),
        }
    }

    /// The left column: every mod, searchable and filtered by category, each with its switch.
    fn mods_panel(&mut self, ui: &mut Ui, p: &Palette, height: f32) -> bool {
        let v = catalog::to_value(&self.profiles[self.sel]);
        let total = catalog::MODS.len();
        let on_total = catalog::on_count(&v);
        let q = self.mod_query.trim().to_lowercase();
        let mut toggle = None;
        let mut pick = None;
        let mut hud_key_changed = false;
        let frame = egui::Frame::none().fill(theme::PANEL_FILL).stroke(Stroke::new(1.0_f32, white(20))).rounding(14.0);
        frame.show(ui, |ui| {
            ui.set_width(ui.available_width());
            ui.spacing_mut().item_spacing = vec2(0.0, 0.0);
            let top = ui.cursor().min.y;
            egui::Frame::none().inner_margin(egui::Margin { left: 12.0, right: 12.0, top: 12.0, bottom: 10.0 }).show(ui, |ui| {
                ui.set_width(ui.available_width());
                ui.spacing_mut().item_spacing = vec2(4.0, 10.0);
                let (head, _) = ui.allocate_exact_size(vec2(ui.available_width(), 18.0), Sense::hover());
                let painter = ui.painter();
                painter.text(pos2(head.left(), head.center().y), egui::Align2::LEFT_CENTER, "Mods", theme::semibold(13.0), TEXT);
                let mut job = egui::text::LayoutJob::default();
                job.append(&on_total.to_string(), 0.0, egui::TextFormat::simple(theme::regular(11.5), TEXT));
                job.append(&format!(" of {total} on"), 0.0, egui::TextFormat::simple(theme::regular(11.5), TEXT_3));
                let g = painter.layout_job(job);
                painter.galley(pos2(head.right() - g.size().x, head.center().y - g.size().y / 2.0), g, TEXT);

                // Search, with Ctrl+F.
                let (sbox, _) = ui.allocate_exact_size(vec2(ui.available_width(), 30.0), Sense::hover());
                let painter = ui.painter().clone();
                painter.rect_filled(sbox, 8.0, white(8));
                painter.rect_stroke(sbox, 8.0, Stroke::new(1.0_f32, white(23)));
                theme::icons::path(&painter, ico::SEARCH, Rect::from_min_size(pos2(sbox.left() + 10.0, sbox.center().y - 7.0), Vec2::splat(14.0)), TEXT_3, 1.8);
                let kbd_g = painter.layout_no_wrap("Ctrl F".into(), theme::regular(10.5), TEXT_3);
                let kbd_w = kbd_g.size().x + 12.0;
                theme::kbd(&painter, pos2(sbox.right() - 8.0 - kbd_w, sbox.center().y), "Ctrl F", 10.5, TEXT_3);
                let te_rect = Rect::from_min_max(pos2(sbox.left() + 30.0, sbox.top() + 1.0), pos2(sbox.right() - 16.0 - kbd_w, sbox.bottom() - 1.0));
                let te = egui::TextEdit::singleline(&mut self.mod_query)
                    .frame(false)
                    .hint_text(RichText::new(format!("Search {total} mods")).color(TEXT_3))
                    .font(theme::regular(12.5))
                    .text_color(TEXT)
                    .vertical_align(egui::Align::Center)
                    .margin(vec2(0.0, 0.0));
                let resp = ui.put(te_rect, te);
                if ui.input(|i| i.modifiers.command && i.key_pressed(egui::Key::F)) {
                    resp.request_focus();
                }

                // Categories.
                ui.horizontal_wrapped(|ui| {
                    ui.spacing_mut().item_spacing = vec2(4.0, 4.0);
                    let cats = std::iter::once(None).chain(catalog::CATEGORIES.iter().map(|c| Some(*c)));
                    for cat in cats {
                        let count = catalog::MODS.iter().filter(|m| cat.map_or(true, |c| m.cat == c)).count();
                        if cat_chip(ui, cat.unwrap_or("All"), count, self.mod_cat == cat).clicked() {
                            self.mod_cat = cat;
                        }
                    }
                });
            });
            let header_h = ui.cursor().min.y - top;
            let footer_h = 40.0;
            let list_h = (height - header_h - footer_h - 2.0).clamp(160.0, 546.0);
            let line = ui.cursor().min.y;
            ui.painter().hline(ui.max_rect().x_range(), line, Stroke::new(1.0_f32, white(15)));

            egui::ScrollArea::vertical().id_salt("mods").max_height(list_h).min_scrolled_height(list_h).auto_shrink([false, false]).show(ui, |ui| {
                egui::Frame::none().inner_margin(egui::Margin { left: 6.0, right: 6.0, top: 2.0, bottom: 8.0 }).show(ui, |ui| {
                    ui.set_width(ui.available_width());
                    ui.spacing_mut().item_spacing.y = 1.0;
                    let mut any = false;
                    for cat in catalog::CATEGORIES {
                        if self.mod_cat.is_some_and(|c| c != cat) {
                            continue;
                        }
                        let in_cat: Vec<&catalog::Mod> = catalog::MODS.iter().filter(|m| m.cat == cat).collect();
                        let shown: Vec<&catalog::Mod> = in_cat.iter().copied().filter(|m| q.is_empty() || m.name.to_lowercase().contains(&q) || m.desc.to_lowercase().contains(&q)).collect();
                        if shown.is_empty() {
                            continue;
                        }
                        any = true;
                        let (gh, _) = ui.allocate_exact_size(vec2(ui.available_width(), 28.0), Sense::hover());
                        let painter = ui.painter();
                        let y = gh.bottom() - 9.0;
                        card_label(painter, pos2(gh.left() + 8.0, y), &cat.to_uppercase(), 10.5);
                        let on = in_cat.iter().filter(|m| m.enabled(&v)).count();
                        painter.text(pos2(gh.right() - 8.0, y), egui::Align2::RIGHT_CENTER, format!("{on}/{}", in_cat.len()), theme::regular(10.5), TEXT_3);
                        for m in shown {
                            let on = m.enabled(&v);
                            let meta = m.keys.first().map(|k| m.key_of(&v, k)).filter(|k| k != "NONE").map(|k| key_label(&k)).unwrap_or_default();
                            let (row, sw) = mod_row(ui, m, on, &meta, self.hud_view.selected == m.id, p);
                            if sw.clicked() {
                                toggle = Some(m);
                                pick = Some(m.id);
                            } else if row.clicked() {
                                pick = Some(m.id);
                            }
                        }
                    }
                    if !any {
                        ui.add_space(28.0);
                        ui.vertical_centered(|ui| ui.label(RichText::new("No mods match that search.").size(12.5).color(TEXT_3)));
                    }
                });
            });

            // Footer: the in-game editor key (editable).
            let line = ui.cursor().min.y;
            ui.painter().hline(ui.max_rect().x_range(), line, Stroke::new(1.0_f32, white(15)));
            egui::Frame::none().inner_margin(egui::Margin::symmetric(12.0, 9.0)).show(ui, |ui| {
                ui.set_width(ui.available_width());
                ui.horizontal(|ui| {
                    ui.spacing_mut().item_spacing.x = 8.0;
                    let prof = &mut self.profiles[self.sel];
                    let buf = self.key_edit.entry("hudEditor".into()).or_insert_with(|| prof.keys.hud_editor.clone());
                    if let Some(k) = key_box(ui, buf, 78.0) {
                        if prof.keys.hud_editor != k {
                            prof.keys.hud_editor = k;
                            hud_key_changed = true;
                        }
                    }
                    ui.label(RichText::new("opens this editor in game").size(11.5).color(TEXT_3));
                });
            });
        });
        if let Some(id) = pick {
            self.hud_view.selected = id;
        }
        let mut changed = hud_key_changed;
        if let Some(m) = toggle {
            changed |= catalog::edit(&mut self.profiles[self.sel], |v| {
                let on = m.enabled(v);
                catalog::set(v, m.id, "enabled", (!on).into());
            });
        }
        changed
    }

    fn layout_toolbar(&mut self, ui: &mut Ui, p: &Palette) {
        let mut undo = false;
        let mut redo = false;
        let mut reset = false;
        ui.horizontal(|ui| {
            ui.set_min_height(28.0);
            ui.spacing_mut().item_spacing.x = 6.0;
            ui.label(RichText::new("HUD layout").size(12.0).color(TEXT_3));
            ui.label(RichText::new(format!("· {} on screen", self.on_screen)).size(12.0).color(E4));
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                ui.spacing_mut().item_spacing.x = 6.0;
                reset = text_button(ui, "Reset layout").on_hover_text("Every HUD element back to its default place").clicked();
                redo = small_icon_button(ui, ico::REDO, "Redo (Ctrl+Y)", !self.future.is_empty()).clicked();
                undo = small_icon_button(ui, ico::UNDO, "Undo (Ctrl+Z)", !self.history.is_empty()).clicked();
                let (d, _) = ui.allocate_exact_size(vec2(5.0, 18.0), Sense::hover());
                ui.painter().vline(d.center().x, d.y_range(), Stroke::new(1.0_f32, white(20)));
                if toggle_chip(ui, ico::SQUARE, "Safe area", self.hud_view.safe, true, p).clicked() {
                    self.hud_view.safe = !self.hud_view.safe;
                }
                if toggle_chip(ui, ico::GRID, "Grid", self.hud_view.grid, false, p).clicked() {
                    self.hud_view.grid = !self.hud_view.grid;
                }
                if toggle_chip(ui, ico::MAGNET, "Snap", self.hud_view.snap, false, p).clicked() {
                    self.hud_view.snap = !self.hud_view.snap;
                }
            });
        });
        if undo {
            self.undo();
        }
        if redo {
            self.redo();
        }
        if reset {
            let before = self.profiles[self.sel].clone();
            let changed = catalog::edit(&mut self.profiles[self.sel], |v| {
                for m in catalog::MODS {
                    if let Some((x, y)) = m.hud {
                        catalog::set(v, m.id, "x", x.into());
                        catalog::set(v, m.id, "y", y.into());
                    }
                }
            });
            if changed {
                self.remember(before, true);
            }
        }
    }

    /// The picked mod: on/off, place and look (HUD mods), its options and keys.
    fn mod_settings(&mut self, ui: &mut Ui, p: &Palette) -> bool {
        let m = catalog::find(self.hud_view.selected).unwrap_or(&catalog::MODS[0]);
        let prof_name = self.profiles[self.sel].name.clone();
        let hud_color = self.profiles[self.sel].hud.color.clone();
        let hud_shadow = self.profiles[self.sel].hud.shadow;
        let hud_key = key_label(&self.profiles[self.sel].keys.hud_editor);
        let mut v = catalog::to_value(&self.profiles[self.sel]);
        let before = v.clone();
        let on = m.enabled(&v);
        let mut reset = false;
        let sel_size = self.sel_size.filter(|_| on);
        let key_edit = &mut self.key_edit;
        let frame = egui::Frame::none().fill(theme::PANEL_FILL).stroke(Stroke::new(1.0_f32, white(20))).rounding(12.0);
        frame.show(ui, |ui| {
            ui.set_width(ui.available_width());
            ui.spacing_mut().item_spacing = vec2(0.0, 0.0);
            // Header.
            egui::Frame::none().inner_margin(egui::Margin::symmetric(12.0, 10.0)).show(ui, |ui| {
                ui.set_width(ui.available_width());
                ui.horizontal(|ui| {
                    ui.spacing_mut().item_spacing.x = 10.0;
                    let (ib, _) = ui.allocate_exact_size(Vec2::splat(30.0), Sense::hover());
                    ui.painter().rect_filled(ib, 8.0, p.soft);
                    ui.painter().rect_stroke(ib, 8.0, Stroke::new(1.0_f32, white(20)));
                    theme::icons::path(ui.painter(), m.icon, Rect::from_center_size(ib.center(), Vec2::splat(15.0)), p.icon, 1.7);
                    let text_w = (ui.available_width() - 230.0).max(120.0);
                    ui.vertical(|ui| {
                        ui.set_width(text_w);
                        ui.spacing_mut().item_spacing.y = 1.0;
                        ui.horizontal(|ui| {
                            ui.spacing_mut().item_spacing.x = 8.0;
                            ui.label(RichText::new(m.name).font(theme::semibold(13.5)).color(TEXT));
                            tag_label(ui, &m.cat.to_uppercase());
                        });
                        ui.add(egui::Label::new(RichText::new(m.desc).size(11.5).color(TEXT_3)).truncate());
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        ui.spacing_mut().item_spacing.x = 8.0;
                        reset = icon_text_button(ui, ico::RESET, "Reset").on_hover_text("Options and look back to their defaults").clicked();
                        if on_switch_button(ui, &format!("{} in {prof_name}", if on { "On" } else { "Off" }), on, p).clicked() {
                            catalog::set(&mut v, m.id, "enabled", (!on).into());
                        }
                    });
                });
            });
            hline_here(ui);
            if m.hud.is_some() && !on {
                egui::Frame::none().fill(Color32::from_rgba_premultiplied(17, 12, 3, 18)).inner_margin(egui::Margin::symmetric(12.0, 7.0)).show(ui, |ui| {
                    ui.set_width(ui.available_width());
                    ui.label(RichText::new(format!("Off in {prof_name}, so it is not on the preview. Turn it on to place it.")).size(11.5).color(Color32::from_rgb(233, 178, 106)));
                });
                hline_here(ui);
            }

            let n = if m.hud.is_some() { 3 } else { 2 };
            columns_n(ui, n, 0.0, |cols| {
                let last = if let Some(def) = m.hud {
                    position_column(&mut cols[0], m, &mut v, def, sel_size, p);
                    look_column(&mut cols[1], m, &mut v, &hud_color, hud_shadow, p);
                    2
                } else {
                    col_frame(&mut cols[0], false, |ui| {
                        col_title(ui, "ON SCREEN");
                        ui.label(RichText::new(format!("{} has no HUD element. It changes how the game looks or plays, so there is nothing to place on the preview.", m.name)).size(12.0).color(TEXT_2));
                    });
                    1
                };
                options_column(&mut cols[last], m, &mut v, key_edit, &hud_key, p);
            });
        });
        if reset {
            let defaults = catalog::to_value(&Profile::default());
            let mut section = defaults[m.id].clone();
            if !section.is_object() {
                section = Value::Object(Default::default());
            }
            section["enabled"] = on.into();
            v[m.id] = section;
            for k in m.keys {
                catalog::set(&mut v, "keys", k.key, k.def.into());
                self.key_edit.remove(k.key);
            }
        }
        if v != before {
            if let Ok(next) = serde_json::from_value::<Profile>(v) {
                self.profiles[self.sel] = next;
                return true;
            }
        }
        false
    }

    // ------------------------------------------------------------ Settings

    fn settings_page(&mut self, ui: &mut Ui, p: &Palette) {
        columns2(ui, |cols| {
            let (left, right) = cols.split_at_mut(1);
            let (left, right) = (&mut left[0], &mut right[0]);
            left.spacing_mut().item_spacing.y = 14.0;
            right.spacing_mut().item_spacing.y = 14.0;
            settings_card(left, "ACCOUNT", |ui| self.account_section(ui, p));
            settings_card(left, "GAME", |ui| self.game_section(ui));
            settings_card(left, "IMPORT", |ui| self.import_section(ui, p));
            settings_card(right, "APPEARANCE", |ui| self.appearance_section(ui, p));
            settings_card(right, "OPTIFINE", |ui| self.optifine_section(ui, p));
        });
    }

    fn appearance_section(&mut self, ui: &mut Ui, p: &Palette) {
        ui.label(RichText::new("Accent").size(13.0).color(TEXT));
        let gap = 8.0;
        let w = (ui.available_width() - 3.0 * gap) / 4.0;
        let mut pick = None;
        ui.horizontal(|ui| {
            ui.spacing_mut().item_spacing.x = gap;
            for (label, a) in Accent::PRESETS {
                let sp = a.palette();
                let (rect, resp) = ui.allocate_exact_size(vec2(w, 34.0), Sense::click());
                let painter = ui.painter();
                let on = a == self.accent;
                if on {
                    theme::glow(painter, rect, 9.0, sp.soft_glow, 20.0);
                }
                painter.rect_filled(rect, 9.0, white(if resp.hovered() { 14 } else { 8 }));
                painter.rect_stroke(rect, 9.0, Stroke::new(1.0_f32, white(if on { 71 } else if resp.hovered() { 36 } else { 18 })));
                let c = pos2(rect.left() + 17.0, rect.center().y);
                theme::glow(painter, Rect::from_center_size(c, Vec2::splat(14.0)), 7.0, sp.glow, 10.0);
                painter.circle_filled(c, 7.0, sp.dark);
                theme::radial(painter, c + vec2(-1.5, -2.0), Vec2::splat(7.0), sp.c);
                painter.text(pos2(rect.left() + 31.0, rect.center().y), egui::Align2::LEFT_CENTER, label, theme::regular(12.0), E4);
                if resp.on_hover_cursor(egui::CursorIcon::PointingHand).clicked() {
                    pick = Some(a);
                }
            }
        });
        if let Some(a) = pick {
            self.set_accent(a, true);
        }
        ui.label(RichText::new("Tints the background glow, active items and the Play button.").size(12.0).color(TEXT_3));

        ui.add_space(10.0);
        ui.horizontal(|ui| {
            ui.label("Hue");
            if let Accent::Hue(h) = self.accent {
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    ui.label(RichText::new(format!("{h}\u{b0}")).color(TEXT_2));
                });
            }
        });
        let hue = match self.accent {
            Accent::Hue(h) => Some(h),
            Accent::Mono => None,
        };
        let (picked, done) = hue_slider(ui, hue);
        if let Some(h) = picked {
            self.set_accent(Accent::Hue(h), done);
        } else if done {
            self.save_settings();
        }

        ui.add_space(12.0);
        ui.horizontal(|ui| {
            ui.vertical(|ui| {
                ui.label("Glass");
                let note = if self.settings.glass && !self.glass && self.dev_shot.is_none() {
                    "Needs Windows 11."
                } else {
                    "See the desktop through the window, blurred."
                };
                ui.label(RichText::new(note).size(12.0).color(TEXT_3));
            });
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                if theme::switch(ui, &mut self.settings.glass, p).changed() {
                    self.save_settings();
                }
            });
        });
    }

    fn game_section(&mut self, ui: &mut Ui) {
        ui.horizontal(|ui| {
            ui.label(RichText::new("Memory").size(13.0));
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                ui.spacing_mut().item_spacing.x = 4.0;
                ui.label(RichText::new("MB").size(12.0).color(TEXT_2));
                ui.label(RichText::new(self.settings.memory_mb.to_string()).font(theme::regular(17.0)).color(TEXT));
            });
        });
        let mut mem = self.settings.memory_mb;
        ui.spacing_mut().slider_width = ui.available_width();
        let r = ui.add(egui::Slider::new(&mut mem, MEM_MIN..=MEM_MAX).step_by(MEM_STEP as f64).show_value(false));
        if r.changed() {
            self.settings.memory_mb = mem;
            self.save_settings();
        }
        ui.horizontal(|ui| {
            ui.label(RichText::new(MEM_MIN.to_string()).size(11.5).color(TEXT_3));
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                ui.label(RichText::new(MEM_MAX.to_string()).size(11.5).color(TEXT_3));
            });
        });
        ui.label(RichText::new("2048 MB suits 1.7.10 with OptiFine. More rarely helps and can add GC stutter.").size(12.0).color(TEXT_3));
    }

    fn optifine_section(&mut self, ui: &mut Ui, p: &Palette) {
        match self.optifine_jar.clone() {
            Some(n) => {
                egui::Frame::none().fill(egui::Color32::from_black_alpha(51)).stroke(Stroke::new(1.0_f32, white(20))).rounding(9.0).inner_margin(egui::Margin::symmetric(12.0, 7.0)).show(ui, |ui| {
                    ui.set_width(ui.available_width());
                    ui.horizontal(|ui| {
                        let (r, _) = ui.allocate_exact_size(Vec2::splat(16.0), Sense::hover());
                        theme::icons::paint(ui.painter(), Icon::File, r, TEXT_2);
                        ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                            let mut job = egui::text::LayoutJob::default();
                            job.append("IMPORTED", 0.0, egui::TextFormat { font_id: theme::regular(10.5), color: theme::GREEN, extra_letter_spacing: 0.6, ..Default::default() });
                            ui.label(job);
                            ui.with_layout(egui::Layout::left_to_right(egui::Align::Center), |ui| {
                                ui.add(egui::Label::new(RichText::new(n).size(12.5)).truncate());
                            });
                        });
                    });
                });
            }
            None => {
                ui.label(RichText::new("No OptiFine jar imported yet.").color(TEXT_2));
            }
        }
        let has_jar = self.optifine_jar.is_some();
        ui.horizontal(|ui| {
            ui.label("Use OptiFine");
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                let mut on = self.settings.use_optifine && has_jar;
                if ui.add_enabled_ui(has_jar, |ui| theme::switch(ui, &mut on, p)).inner.changed() {
                    self.settings.use_optifine = on;
                    self.save_settings();
                }
            });
        });
        ui.horizontal(|ui| {
            let label = if has_jar { "Import another jar…" } else { "Import OptiFine…" };
            if ui.button(label).clicked() {
                let pick = rfd::FileDialog::new().add_filter("Java archive", &["jar"]).pick_file();
                if let Some(path) = pick {
                    match prepare::import_optifine(&self.paths, &path) {
                        Ok(dest) => {
                            self.optifine_jar = dest.file_name().map(|n| n.to_string_lossy().into_owned());
                            self.note = Some(format!("Imported {}", self.optifine_jar.clone().unwrap_or_default()));
                            self.error = None;
                        }
                        Err(e) => self.fail(format!("OptiFine import failed: {e:#}")),
                    }
                }
            }
            ui.label(RichText::new("1.7.10 HD U E7, from optifine.net").size(12.0).color(TEXT_3));
        });
    }

    fn account_section(&mut self, ui: &mut Ui, p: &Palette) {
        if let Some(name) = self.ms_name.clone() {
            ui.horizontal(|ui| {
                let (r, _) = ui.allocate_exact_size(Vec2::splat(40.0), Sense::hover());
                theme::glow(ui.painter(), r, 10.0, p.soft_glow, 20.0);
                avatar_tile(ui.painter(), r, 10.0, p, &initials(Some(&name)), 14.0);
                ui.vertical(|ui| {
                    ui.spacing_mut().item_spacing.y = 2.0;
                    ui.add_space(2.0);
                    ui.label(RichText::new(&name).font(theme::regular(15.0)).color(TEXT));
                    ui.label(RichText::new("Microsoft · owns Minecraft: Java Edition").size(12.0).color(TEXT_2));
                });
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if ui.button("Sign out").clicked() {
                        self.sign_out();
                    }
                });
            });
            ui.label(
                RichText::new("Play needs the Microsoft account that owns Minecraft. Your sign-in is stored encrypted for your Windows user and never written to logs.")
                    .size(12.5)
                    .color(TEXT_3),
            );
            return;
        }
        if self.login.is_some() {
            self.login_panel(ui, p);
            return;
        }
        ui.label(RichText::new("Play needs the Microsoft account that owns Minecraft: Java Edition.").color(TEXT_2));
        let resolved = msauth::resolve_client_id(&self.settings);
        let Some(client) = resolved.filter(|_| !self.client_id_edit) else {
            let can_cancel = self.client_id_edit;
            self.client_id_entry(ui, can_cancel);
            return;
        };
        let changeable = client.source != ClientIdSource::Env;
        if !msauth::valid_client_id(&client.id) {
            ui.colored_label(theme::ERROR, format!("The Microsoft app ID ({}) is not a GUID.", client.source.describe()));
            if changeable && ui.button("Change app ID").clicked() {
                self.client_id_buf.clear();
                self.client_id_edit = true;
            }
            return;
        }
        if accent_button(ui, "Sign in with Microsoft", p).clicked() {
            let ctx = ui.ctx().clone();
            self.start_login(&ctx, client.id.clone());
        }
        ui.horizontal(|ui| {
            ui.label(RichText::new(format!("App ID {} ({})", client.id, client.source.describe())).size(12.0).color(TEXT_3));
            if changeable && ui.small_button("Change").clicked() {
                self.client_id_buf = client.id.clone();
                self.client_id_edit = true;
            }
        });
    }

    fn client_id_entry(&mut self, ui: &mut Ui, can_cancel: bool) {
        ui.label(
            RichText::new(
                "Microsoft sign-in needs an app ID: the Application (client) ID of an Azure app registration \
                 that Mojang has approved for Minecraft. Paste it here.",
            )
            .size(13.0)
            .color(TEXT_3),
        );
        let mut save = false;
        ui.horizontal(|ui| {
            let w = ui.available_width() - if can_cancel { 150.0 } else { 70.0 };
            let r = ui.add(
                egui::TextEdit::singleline(&mut self.client_id_buf)
                    .hint_text("00000000-0000-0000-0000-000000000000")
                    .desired_width(w)
                    .char_limit(64),
            );
            let ok = msauth::valid_client_id(self.client_id_buf.trim());
            save = ui.add_enabled(ok, egui::Button::new("Save")).clicked()
                || (ok && r.lost_focus() && ui.input(|i| i.key_pressed(egui::Key::Enter)));
            if can_cancel && ui.button("Cancel").clicked() {
                self.client_id_edit = false;
            }
        });
        let typed = self.client_id_buf.trim().to_ascii_lowercase();
        if !typed.is_empty() && !msauth::valid_client_id(&typed) {
            ui.colored_label(theme::ERROR, "Not an app ID: expected a GUID like 00000000-0000-0000-0000-000000000000");
        }
        if save {
            self.settings.ms_client_id = Some(typed);
            self.save_settings();
            self.client_id_edit = false;
            self.client_id_buf.clear();
        }
    }

    fn login_panel(&mut self, ui: &mut Ui, p: &Palette) {
        let Some(login) = &self.login else { return };
        let mut cancel = false;
        let mut copied = None;
        let mut open_error = None;
        match &login.code {
            None => {
                ui.horizontal(|ui| {
                    ui.spinner();
                    ui.label(&login.status);
                    cancel = ui.button("Cancel").clicked();
                });
            }
            Some(code) => {
                ui.label(RichText::new("Open the sign-in page, enter this code, and sign in with the Microsoft account that owns Minecraft:").color(TEXT_2));
                egui::Frame::none()
                    .fill(egui::Color32::from_black_alpha(70))
                    .stroke(Stroke::new(1.0_f32, theme::mul_alpha(p.c, 0.5)))
                    .rounding(12.0)
                    .inner_margin(egui::Margin::symmetric(16.0, 10.0))
                    .show(ui, |ui| {
                        ui.label(RichText::new(&code.user_code).monospace().size(30.0).strong().color(TEXT));
                    });
                ui.horizontal(|ui| {
                    if ui.add_enabled(code.uri_trusted, egui::Button::new("Open sign-in page")).clicked() {
                        open_error = msauth::open_in_browser(&code.uri).err();
                    }
                    if ui.button("Copy code").clicked() {
                        ui.ctx().copy_text(code.user_code.clone());
                        copied = Some(());
                    }
                    cancel = ui.button("Cancel").clicked();
                });
                ui.label(RichText::new(format!("Sign-in page: {}", code.uri)).size(12.0).color(TEXT_3));
                if !code.uri_trusted {
                    ui.colored_label(theme::ERROR, "That address is not a Microsoft sign-in page, so the launcher won't open it.");
                }
                let left = code.expires.saturating_duration_since(Instant::now()).as_secs();
                ui.horizontal(|ui| {
                    ui.spinner();
                    ui.label(RichText::new(format!("{} (code expires in {}:{:02})", login.status, left / 60, left % 60)).color(TEXT_2));
                });
            }
        }
        if copied.is_some() {
            self.note = Some("Code copied".into());
        }
        if let Some(e) = open_error {
            self.fail(e);
        }
        if cancel {
            self.cancel_login();
        }
    }

    fn dialogs(&mut self, ctx: &egui::Context) {
        if matches!(self.dialog, Dialog::None) {
            return;
        }
        if matches!(self.dialog, Dialog::Import) {
            self.import_dialog(ctx);
            return;
        }
        let title = match self.dialog {
            Dialog::New => "New profile",
            Dialog::Rename => "Rename profile",
            _ => "Delete profile",
        };
        let mut close = false;
        let mut confirm = false;
        egui::Window::new(title).collapsible(false).resizable(false).anchor(egui::Align2::CENTER_CENTER, [0.0, 0.0]).show(ctx, |ui| {
            ui.set_min_width(300.0);
            if matches!(self.dialog, Dialog::Delete) {
                let name = self.profiles.get(self.sel).map(|p| p.name.clone()).unwrap_or_default();
                ui.label(format!("Delete \"{name}\"? This cannot be undone."));
            } else {
                let r = ui.add(egui::TextEdit::singleline(&mut self.dialog_text).char_limit(32).hint_text("Profile name").desired_width(300.0));
                r.request_focus();
                if r.lost_focus() && ui.input(|i| i.key_pressed(egui::Key::Enter)) {
                    confirm = true;
                }
            }
            ui.horizontal(|ui| {
                let ok_enabled = matches!(self.dialog, Dialog::Delete) || !self.dialog_text.trim().is_empty();
                if ui.add_enabled(ok_enabled, egui::Button::new("OK")).clicked() {
                    confirm = true;
                }
                if ui.button("Cancel").clicked() {
                    close = true;
                }
            });
        });
        if confirm {
            let name = self.dialog_text.trim().to_string();
            match self.dialog {
                Dialog::New if !name.is_empty() => {
                    let id = profile::unique_id(&profile::slugify(&name), &self.ids());
                    self.add_profile(Profile::new(&id, &name));
                }
                Dialog::Rename if !name.is_empty() => {
                    if let Some(p) = self.profiles.get_mut(self.sel) {
                        p.name = name;
                    }
                    self.history.clear(); // undo would bring the old name back
                    self.future.clear();
                    self.save_profile_now();
                }
                Dialog::Delete => self.delete_selected(),
                _ => {}
            }
            close = true;
        }
        if close {
            self.dialog = Dialog::None;
        }
    }
}

impl eframe::App for App {
    fn clear_color(&self, _visuals: &egui::Visuals) -> [f32; 4] {
        if self.glass {
            [0.0; 4] // the acrylic backdrop shows through
        } else {
            theme::BG.to_normalized_gamma_f32()
        }
    }

    fn update(&mut self, ctx: &egui::Context, frame: &mut eframe::Frame) {
        if self.styled_for != Some(self.accent) {
            theme::apply_style(ctx, self.accent);
            self.styled_for = Some(self.accent);
        }
        if !self.logo_tried {
            self.logo_tried = true;
            self.logo = Logo::load(ctx);
            ctx.options_mut(|o| o.zoom_with_keyboard = false); // the zoom follows the window size
        }
        let want_glass = self.settings.glass && self.dev_shot.is_none();
        if self.backdrop_asked != Some(want_glass) {
            self.backdrop_asked = Some(want_glass);
            self.glass = backdrop::set(frame, want_glass) && want_glass;
        }
        let maximized = is_maximized(ctx);
        let size = fit_zoom(ctx);
        if !maximized {
            self.window_size = Some(size);
        }
        self.poll_job(ctx);
        self.poll_login(ctx);
        if let Some(t) = self.save_due {
            if t.elapsed() >= SAVE_DELAY {
                self.save_profile_now();
            } else {
                ctx.request_repaint_after(SAVE_DELAY);
            }
        }
        let p = self.accent.palette();
        let screen = ctx.screen_rect();
        theme::background(&ctx.layer_painter(egui::LayerId::background()), screen, &p, self.glass);

        if self.tab == Tab::Profiles && !ctx.wants_keyboard_input() && !self.busy() {
            let (undo, redo) = ctx.input(|i| {
                let c = i.modifiers.command;
                (c && !i.modifiers.shift && i.key_pressed(egui::Key::Z), c && (i.key_pressed(egui::Key::Y) || (i.modifiers.shift && i.key_pressed(egui::Key::Z))))
            });
            if undo {
                self.undo();
            } else if redo {
                self.redo();
            }
        }
        egui::SidePanel::left("nav")
            .exact_width(200.0)
            .resizable(false)
            .frame(egui::Frame::none().fill(white(4)).inner_margin(egui::Margin { left: 14.0, right: 14.0, top: 22.0, bottom: 18.0 }))
            .show(ctx, |ui| self.sidebar(ui, &p));
        egui::CentralPanel::default()
            .frame(egui::Frame::none().inner_margin(egui::Margin { left: 28.0, right: 22.0, top: 14.0, bottom: 24.0 }))
            .show(ctx, |ui| {
                self.title_bar(ui, &p);
                self.banners(ui);
                ui.add_space(14.0);
                let avail_h = ui.available_height();
                let busy = self.busy();
                let pad = egui::Margin { right: 6.0, ..Default::default() };
                egui::ScrollArea::vertical().id_salt(("page", self.tab as u8)).auto_shrink([false, false]).show(ui, |ui| {
                    egui::Frame::none().inner_margin(pad).show(ui, |ui| match self.tab {
                        Tab::Home => self.home(ui, &p, avail_h),
                        Tab::Profiles => {
                            ui.add_enabled_ui(!busy, |ui| self.profiles_page(ui, &p, avail_h));
                        }
                        Tab::Settings => {
                            ui.add_enabled_ui(!busy, |ui| self.settings_page(ui, &p));
                        }
                    });
                });
            });
        if !maximized {
            // A hairline around the frameless window, and its edges resize it.
            ctx.layer_painter(egui::LayerId::new(egui::Order::Foreground, egui::Id::new("window-border")))
                .rect_stroke(screen.shrink(0.5), 0.0, Stroke::new(1.0_f32, white(30)));
            resize_edges(ctx);
        }
        self.dialogs(ctx);
        if self.dev_shot.is_some() {
            self.dev_screenshot(ctx);
        }
    }

    fn on_exit(&mut self, _gl: Option<&eframe::glow::Context>) {
        self.cancel_login();
        if self.save_due.is_some() {
            self.save_profile_now();
        }
        if let Some(size) = self.window_size.map(|s| s.map(f32::round)) {
            if self.settings.window_size != Some(size) && self.dev_shot.is_none() {
                self.settings.window_size = Some(size);
                let _ = self.settings.save(&self.paths);
            }
        }
    }
}

fn is_maximized(ctx: &egui::Context) -> bool {
    ctx.input(|i| i.viewport().maximized.unwrap_or(false))
}

/// Scales the UI so the design size fits the window, in 5% steps (each step re-rasterizes the
/// fonts, so a smooth drag does not redo it every frame). Returns the window size in points at
/// 100%.
fn fit_zoom(ctx: &egui::Context) -> [f32; 2] {
    let zoom = ctx.zoom_factor();
    let size = ctx.screen_rect().size() * zoom;
    let fit = (size.x / WINDOW_SIZE[0]).min(size.y / WINDOW_SIZE[1]);
    let target = ((fit * 20.0 + 0.001).floor() / 20.0).clamp(0.5, 4.0);
    if (target - zoom).abs() > 0.001 {
        ctx.set_zoom_factor(target);
    }
    [size.x, size.y]
}

/// The window has no system frame, so its edges and corners are resize handles drawn by hand.
fn resize_edges(ctx: &egui::Context) {
    use egui::ResizeDirection as D;
    let Some(pos) = ctx.input(|i| i.pointer.hover_pos()) else { return };
    let r = ctx.screen_rect();
    let m = RESIZE_MARGIN / ctx.zoom_factor();
    let (left, right) = (pos.x - r.left() < m, r.right() - pos.x < m);
    let (top, bottom) = (pos.y - r.top() < m, r.bottom() - pos.y < m);
    let dir = match (left, right, top, bottom) {
        (true, _, true, _) => D::NorthWest,
        (_, true, true, _) => D::NorthEast,
        (true, _, _, true) => D::SouthWest,
        (_, true, _, true) => D::SouthEast,
        (true, ..) => D::West,
        (_, true, ..) => D::East,
        (_, _, true, _) => D::North,
        (.., true) => D::South,
        _ => return,
    };
    ctx.set_cursor_icon(match dir {
        D::North | D::South => egui::CursorIcon::ResizeVertical,
        D::East | D::West => egui::CursorIcon::ResizeHorizontal,
        D::NorthWest | D::SouthEast => egui::CursorIcon::ResizeNwSe,
        D::NorthEast | D::SouthWest => egui::CursorIcon::ResizeNeSw,
    });
    if ctx.input(|i| i.pointer.primary_pressed()) {
        ctx.send_viewport_cmd(egui::ViewportCommand::BeginResize(dir));
    }
}

fn save_png(path: &std::path::Path, image: &egui::ColorImage) -> anyhow::Result<()> {
    let file = std::io::BufWriter::new(std::fs::File::create(path)?);
    let mut encoder = png::Encoder::new(file, image.size[0] as u32, image.size[1] as u32);
    encoder.set_color(png::ColorType::Rgba);
    encoder.set_depth(png::BitDepth::Eight);
    encoder.write_header()?.write_image_data(image.as_raw())?;
    Ok(())
}

// ---------------------------------------------------------------- widgets

/// Secondary text and icons on dark glass.
const C4: Color32 = Color32::from_rgb(196, 196, 204);
const E4: Color32 = Color32::from_rgb(228, 228, 232);
/// Height of the title row.
const TITLE_H: f32 = 34.0;

/// Columns whose contents lay out top-down and left-aligned (`Ui::columns` justifies, which
/// stretches wrapped text), with a hairline between them when `gap` is 0.
fn columns_n(ui: &mut Ui, n: usize, gap: f32, add: impl FnOnce(&mut [Ui])) {
    let avail = ui.available_rect_before_wrap();
    let w = (avail.width() - gap * (n - 1) as f32) / n as f32;
    let mut cols: Vec<Ui> = (0..n)
        .map(|i| {
            let rect = Rect::from_min_size(pos2(avail.left() + i as f32 * (w + gap), avail.top()), vec2(w, avail.height()));
            ui.new_child(egui::UiBuilder::new().id_salt(("col", i)).max_rect(rect).layout(egui::Layout::top_down(egui::Align::Min)))
        })
        .collect();
    add(&mut cols);
    let bottom = cols.iter().map(|c| c.min_rect().bottom()).fold(avail.top(), f32::max);
    if gap == 0.0 {
        for i in 1..n {
            let x = avail.left() + i as f32 * w;
            ui.painter().vline(x, avail.top()..=bottom, Stroke::new(1.0_f32, white(15)));
        }
    }
    ui.allocate_rect(Rect::from_min_max(avail.min, pos2(avail.right(), bottom)), Sense::hover());
}

fn columns2(ui: &mut Ui, add: impl FnOnce(&mut [Ui])) {
    columns_n(ui, 2, 14.0, add)
}

fn initials(name: Option<&str>) -> String {
    match name {
        Some(n) => n.chars().filter(|c| c.is_ascii_alphanumeric()).take(2).collect::<String>().to_uppercase(),
        None => "?".into(),
    }
}

fn avatar_tile(painter: &egui::Painter, rect: Rect, radius: f32, p: &Palette, text: &str, size: f32) {
    theme::h_gradient(painter, rect, radius, |t| theme::lerp(p.c, p.dark, t));
    painter.text(rect.center(), egui::Align2::CENTER_CENTER, text, theme::semibold(size), p.ink);
}

fn nav_item(ui: &mut Ui, icon: Icon, label: &str, selected: bool, p: &Palette) -> egui::Response {
    let (rect, resp) = ui.allocate_exact_size(vec2(ui.available_width(), 36.0), Sense::click());
    let painter = ui.painter();
    let hover = ui.ctx().animate_bool_with_time(resp.id.with("hover"), resp.hovered(), 0.12);
    if selected {
        theme::glow(painter, rect, 9.0, theme::mul_alpha(p.soft_glow, 0.4), 18.0);
        theme::h_gradient(painter, rect, 9.0, |t| theme::lerp(p.soft, white(8), t));
        painter.rect_stroke(rect, 9.0, Stroke::new(1.0_f32, white(26)));
        let bar = Rect::from_min_max(pos2(rect.left() - 1.0, rect.top() + 9.0), pos2(rect.left() + 1.0, rect.bottom() - 9.0));
        theme::glow(painter, bar, 1.0, p.glow, 10.0);
        painter.rect_filled(bar, 1.0, p.c);
    } else if hover > 0.0 {
        painter.rect_filled(rect, 9.0, white((8.0 * hover) as u8));
    }
    let color = if selected || resp.hovered() { TEXT } else { TEXT_2 };
    theme::icons::paint(painter, icon, Rect::from_center_size(pos2(rect.left() + 20.5, rect.center().y), Vec2::splat(17.0)), color);
    painter.text(pos2(rect.left() + 40.0, rect.center().y), egui::Align2::LEFT_CENTER, label, theme::regular(13.0), color);
    resp.on_hover_cursor(egui::CursorIcon::PointingHand)
}

/// A rounded dashed outline (the "new" buttons).
fn dashed_round(painter: &egui::Painter, r: Rect, color: Color32) {
    let rad = 7.0_f32.min(r.height() / 2.0);
    let mut pts = Vec::new();
    let corner = |c: egui::Pos2, from: f32, pts: &mut Vec<egui::Pos2>| {
        for k in 0..=4 {
            let a = (from + 90.0 * k as f32 / 4.0).to_radians();
            pts.push(c + vec2(a.cos(), a.sin()) * rad);
        }
    };
    corner(pos2(r.left() + rad, r.top() + rad), 180.0, &mut pts);
    corner(pos2(r.right() - rad, r.top() + rad), 270.0, &mut pts);
    corner(pos2(r.right() - rad, r.bottom() - rad), 0.0, &mut pts);
    corner(pos2(r.left() + rad, r.bottom() - rad), 90.0, &mut pts);
    pts.push(pts[0]);
    painter.extend(egui::Shape::dashed_line(&pts, Stroke::new(1.0_f32, color), 3.0, 2.5));
}

/// Small letter-spaced label ("CHOOSE A PROFILE"), left-centered at `at`.
fn card_label(painter: &egui::Painter, at: egui::Pos2, text: &str, size: f32) {
    let mut job = egui::text::LayoutJob::default();
    job.append(text, 0.0, egui::TextFormat { font_id: theme::regular(size), color: TEXT_3, extra_letter_spacing: size * 0.13, ..Default::default() });
    let g = painter.layout_job(job);
    painter.galley(pos2(at.x, at.y - g.size().y / 2.0), g, TEXT_3);
}

fn col_title(ui: &mut Ui, text: &str) {
    let (r, _) = ui.allocate_exact_size(vec2(ui.available_width(), 13.0), Sense::hover());
    card_label(ui.painter(), pos2(r.left(), r.center().y), text, 10.5);
}

fn col_frame(ui: &mut Ui, _first: bool, add: impl FnOnce(&mut Ui)) {
    egui::Frame::none().inner_margin(egui::Margin::symmetric(14.0, 12.0)).show(ui, |ui| {
        ui.set_width(ui.available_width());
        ui.spacing_mut().item_spacing = vec2(8.0, 9.0);
        add(ui);
    });
}

fn hline_here(ui: &mut Ui) {
    let y = ui.cursor().min.y;
    ui.painter().hline(ui.max_rect().x_range(), y, Stroke::new(1.0_f32, white(15)));
}

/// What's new in Lean, on Home.
fn news_card(ui: &mut Ui, p: &Palette) {
    let mods = format!("{} mods, sorted", catalog::MODS.len());
    let items: [(&str, &str, &str, &str, bool); 4] = [
        ("HUD editor", "NEW", "Place every HUD element per profile, with snapping, a grid and a safe area.", ico::LAYOUT, true),
        (&mods, "NEW", "Search mods and filter them by HUD, PvP, Visual and more.", ico::SEARCH, true),
        ("Lean Badge", "NEW", "The Lean icon by other Lean players' names, in game and in the tab list.", ico::BADGE, true),
        ("Accent themes", "TIP", "Switch between red, blue, purple, mono or any hue in Settings.", ico::PALETTE, false),
    ];
    theme::card_frame().inner_margin(egui::Margin::same(14.0)).show(ui, |ui| {
        ui.set_width(ui.available_width());
        ui.spacing_mut().item_spacing.y = 10.0;
        let (head, _) = ui.allocate_exact_size(vec2(ui.available_width(), 26.0), Sense::hover());
        card_label(ui.painter(), pos2(head.left(), head.center().y), "WHAT'S NEW", 11.5);
        ui.spacing_mut().item_spacing.y = 6.0;
        for (title, tag, body, icon, hot) in items {
            let (rect, _) = ui.allocate_exact_size(vec2(ui.available_width(), 58.0), Sense::hover());
            let painter = ui.painter();
            painter.rect_filled(rect, 10.0, white(6));
            painter.rect_stroke(rect, 10.0, Stroke::new(1.0_f32, white(15)));
            let ib = Rect::from_min_size(pos2(rect.left() + 10.0, rect.center().y - 17.0), Vec2::splat(34.0));
            painter.rect_filled(ib, 9.0, white(10));
            painter.rect_stroke(ib, 9.0, Stroke::new(1.0_f32, white(20)));
            theme::icons::path(painter, icon, Rect::from_center_size(ib.center(), Vec2::splat(17.0)), if hot { p.icon } else { TEXT_2 }, 1.7);
            let x = ib.right() + 12.0;
            let t = painter.layout_no_wrap(title.to_string(), theme::regular(13.0), TEXT);
            let tw = t.size().x;
            painter.galley(pos2(x, rect.center().y - 9.0 - t.size().y / 2.0), t, TEXT);
            let mut job = egui::text::LayoutJob::default();
            let tag_color = if hot { p.icon } else { C4 };
            job.append(tag, 0.0, egui::TextFormat { font_id: theme::semibold(9.5), color: tag_color, extra_letter_spacing: 0.8, ..Default::default() });
            let tg = painter.layout_job(job);
            let chip = Rect::from_min_size(pos2(x + tw + 8.0, rect.center().y - 9.0 - 8.0), vec2(tg.size().x + 12.0, 16.0));
            painter.rect_filled(chip, 4.0, if hot { p.soft } else { white(18) });
            painter.galley(chip.center() - tg.size() / 2.0, tg, tag_color);
            let clip = painter.with_clip_rect(Rect::from_min_max(pos2(x, rect.top()), pos2(rect.right() - 10.0, rect.bottom())));
            clip.text(pos2(x, rect.center().y + 9.0), egui::Align2::LEFT_CENTER, body, theme::regular(12.0), TEXT_3);
        }
    });
}

fn stat(ui: &mut Ui, icon: Icon, text: &str) {
    ui.horizontal(|ui| {
        ui.spacing_mut().item_spacing.x = 7.0;
        let (r, _) = ui.allocate_exact_size(Vec2::splat(15.0), Sense::hover());
        theme::icons::paint(ui.painter(), icon, r, TEXT_2);
        ui.label(RichText::new(text).size(12.5).color(TEXT_2));
    });
}

/// An icon for a profile, guessed from its name.
fn profile_icon(name: &str) -> &'static str {
    let n = name.to_lowercase();
    let has = |words: &[&str]| words.iter().any(|w| n.contains(w));
    if has(&["nodebuff", "debuff", "pot"]) {
        ico::FLASK
    } else if has(&["uhc", "build", "bridge"]) {
        ico::CUBE
    } else if has(&["gapple", "apple", "soup"]) {
        ico::APPLE
    } else if has(&["clip", "record", "video"]) {
        ico::CAMERA
    } else if has(&["hcf", "faction", "kit", "sumo", "combo"]) {
        ico::SWORD
    } else if has(&["default"]) {
        ico::STAR
    } else {
        ico::LAYERS
    }
}

/// A 30 x 30 outlined icon button at `rect` (the Profiles actions).
fn icon_button(ui: &mut Ui, rect: Rect, d: &str, label: &str, danger: bool, enabled: bool) -> egui::Response {
    let resp = ui.interact(rect, ui.id().with(("action", label)), if enabled { Sense::click() } else { Sense::hover() }).on_hover_text(label);
    let painter = ui.painter();
    let (stroke, color) = if danger { (Color32::from_rgba_unmultiplied(255, 120, 135, 56), Color32::from_rgb(255, 138, 150)) } else { (white(20), C4) };
    let color = if enabled { color } else { white(60) };
    if !danger {
        painter.rect_filled(rect, 8.0, white(if resp.hovered() && enabled { 16 } else { 8 }));
    } else if resp.hovered() && enabled {
        painter.rect_filled(rect, 8.0, Color32::from_rgba_unmultiplied(255, 61, 82, 26));
    }
    painter.rect_stroke(rect, 8.0, Stroke::new(1.0_f32, stroke));
    theme::icons::path(painter, d, Rect::from_center_size(rect.center(), Vec2::splat(15.0)), color, 1.7);
    if enabled {
        resp.on_hover_cursor(egui::CursorIcon::PointingHand)
    } else {
        resp
    }
}

fn small_icon_button(ui: &mut Ui, d: &str, tip: &str, enabled: bool) -> egui::Response {
    let (rect, resp) = ui.allocate_exact_size(Vec2::splat(28.0), if enabled { Sense::click() } else { Sense::hover() });
    let painter = ui.painter();
    if resp.hovered() && enabled {
        painter.rect_filled(rect, 7.0, white(14));
    }
    painter.rect_stroke(rect, 7.0, Stroke::new(1.0_f32, white(20)));
    theme::icons::path(painter, d, Rect::from_center_size(rect.center(), Vec2::splat(14.0)), if enabled { C4 } else { white(60) }, 1.8);
    resp.on_hover_text(tip)
}

fn text_button(ui: &mut Ui, text: &str) -> egui::Response {
    let g = ui.painter().layout_no_wrap(text.to_string(), theme::regular(12.0), C4);
    let (rect, resp) = ui.allocate_exact_size(vec2(g.size().x + 20.0, 28.0), Sense::click());
    let painter = ui.painter();
    if resp.hovered() {
        painter.rect_filled(rect, 7.0, white(14));
    }
    painter.rect_stroke(rect, 7.0, Stroke::new(1.0_f32, white(20)));
    painter.galley(rect.center() - g.size() / 2.0, g, C4);
    resp.on_hover_cursor(egui::CursorIcon::PointingHand)
}

fn icon_text_button(ui: &mut Ui, d: &str, text: &str) -> egui::Response {
    let g = ui.painter().layout_no_wrap(text.to_string(), theme::regular(12.0), C4);
    let (rect, resp) = ui.allocate_exact_size(vec2(10.0 + 13.0 + 6.0 + g.size().x + 10.0, 28.0), Sense::click());
    let painter = ui.painter();
    if resp.hovered() {
        painter.rect_filled(rect, 7.0, white(14));
    }
    painter.rect_stroke(rect, 7.0, Stroke::new(1.0_f32, white(20)));
    theme::icons::path(painter, d, Rect::from_min_size(pos2(rect.left() + 10.0, rect.center().y - 6.5), Vec2::splat(13.0)), C4, 1.8);
    painter.galley(pos2(rect.left() + 29.0, rect.center().y - g.size().y / 2.0), g, C4);
    resp.on_hover_cursor(egui::CursorIcon::PointingHand)
}

/// A toolbar toggle (Snap, Grid, Safe area).
fn toggle_chip(ui: &mut Ui, d: &str, label: &str, on: bool, dashed_icon: bool, p: &Palette) -> egui::Response {
    let g = ui.painter().layout_no_wrap(label.to_string(), theme::regular(12.0), TEXT);
    let (rect, resp) = ui.allocate_exact_size(vec2(10.0 + 13.0 + 6.0 + g.size().x + 10.0, 28.0), Sense::click());
    let painter = ui.painter();
    if on {
        painter.rect_filled(rect, 7.0, p.soft);
    } else if resp.hovered() {
        painter.rect_filled(rect, 7.0, white(10));
    }
    painter.rect_stroke(rect, 7.0, Stroke::new(1.0_f32, white(if on { 41 } else { 20 })));
    let icon = Rect::from_min_size(pos2(rect.left() + 10.0, rect.center().y - 6.5), Vec2::splat(13.0));
    let ic = if on { p.icon } else { TEXT_3 };
    if dashed_icon {
        let r = icon.shrink(1.5);
        let pts = [r.left_top(), r.right_top(), r.right_bottom(), r.left_bottom(), r.left_top()];
        painter.extend(egui::Shape::dashed_line(&pts, Stroke::new(1.3_f32, ic), 2.0, 2.0));
    } else {
        theme::icons::path(painter, d, icon, ic, 1.8);
    }
    painter.galley(pos2(rect.left() + 29.0, rect.center().y - g.size().y / 2.0), g, if on { TEXT } else { TEXT_2 });
    resp.widget_info(|| egui::WidgetInfo::selected(egui::WidgetType::Checkbox, true, on, label));
    resp.on_hover_cursor(egui::CursorIcon::PointingHand)
}

/// A category filter ("HUD 23").
fn cat_chip(ui: &mut Ui, label: &str, count: usize, on: bool) -> egui::Response {
    let g = ui.painter().layout_no_wrap(label.to_string(), theme::regular(11.5), TEXT);
    let c = ui.painter().layout_no_wrap(count.to_string(), theme::regular(11.5), TEXT_3);
    let (rect, resp) = ui.allocate_exact_size(vec2(8.0 + g.size().x + 5.0 + c.size().x + 8.0, 24.0), Sense::click());
    let painter = ui.painter();
    if on {
        painter.rect_filled(rect, 6.0, white(20));
    } else if resp.hovered() {
        painter.rect_filled(rect, 6.0, white(10));
    }
    painter.rect_stroke(rect, 6.0, Stroke::new(1.0_f32, white(if on { 36 } else { 18 })));
    let gw = g.size().x;
    painter.galley(pos2(rect.left() + 8.0, rect.center().y - g.size().y / 2.0), g, if on { TEXT } else { TEXT_2 });
    painter.galley(pos2(rect.left() + 13.0 + gw, rect.center().y - c.size().y / 2.0), c, TEXT_3);
    resp.on_hover_cursor(egui::CursorIcon::PointingHand)
}

/// One mod in the list: picks it when clicked; its switch turns it on or off. Returns the row's
/// and the switch's responses.
fn mod_row(ui: &mut Ui, m: &catalog::Mod, on: bool, meta: &str, selected: bool, p: &Palette) -> (egui::Response, egui::Response) {
    let (rect, row) = ui.allocate_exact_size(vec2(ui.available_width(), 30.0), Sense::click());
    let sw_rect = Rect::from_min_size(pos2(rect.right() - 8.0 - theme::SWITCH.x, rect.center().y - theme::SWITCH.y / 2.0), theme::SWITCH);
    let sw = ui.interact(sw_rect.expand(5.0), row.id.with("switch"), Sense::click());
    let painter = ui.painter();
    if selected {
        painter.rect_filled(rect, 8.0, white(17));
        painter.rect_stroke(rect, 8.0, Stroke::new(1.0_f32, white(31)));
    } else if row.hovered() {
        painter.rect_filled(rect, 8.0, white(8));
    }
    let icon = Rect::from_min_size(pos2(rect.left() + 8.0, rect.center().y - 7.5), Vec2::splat(15.0));
    theme::icons::path(painter, m.icon, icon, if on { p.icon } else { Color32::from_rgb(111, 111, 120) }, 1.7);
    let meta_g = painter.layout_no_wrap(meta.to_string(), theme::regular(10.5), TEXT_3);
    let meta_x = sw_rect.left() - 8.0 - meta_g.size().x;
    painter.galley(pos2(meta_x, rect.center().y - meta_g.size().y / 2.0), meta_g, TEXT_3);
    let clip = painter.with_clip_rect(Rect::from_min_max(pos2(icon.right(), rect.top()), pos2(meta_x - 6.0, rect.bottom())).intersect(painter.clip_rect()));
    clip.text(pos2(icon.right() + 9.0, rect.center().y), egui::Align2::LEFT_CENTER, m.name, theme::regular(12.5), if on { E4 } else { TEXT_3 });
    theme::paint_switch(ui, sw_rect, on, sw.hovered(), sw.id, p);
    let name = m.name;
    let sw = sw.on_hover_text(if on { format!("Turn off {name}") } else { format!("Turn on {name}") });
    sw.widget_info(|| egui::WidgetInfo::selected(egui::WidgetType::Checkbox, true, on, name));
    (row.on_hover_cursor(egui::CursorIcon::PointingHand), sw)
}

fn tag_label(ui: &mut Ui, text: &str) {
    let mut job = egui::text::LayoutJob::default();
    job.append(text, 0.0, egui::TextFormat { font_id: theme::regular(10.0), color: TEXT_2, extra_letter_spacing: 0.8, ..Default::default() });
    let g = ui.painter().layout_job(job);
    let (r, _) = ui.allocate_exact_size(g.size() + vec2(12.0, 4.0), Sense::hover());
    ui.painter().rect_stroke(r, 4.0, Stroke::new(1.0_f32, white(31)));
    ui.painter().galley(r.center() - g.size() / 2.0, g, TEXT_2);
}

/// "On in NoDebuff" with a switch.
fn on_switch_button(ui: &mut Ui, text: &str, on: bool, p: &Palette) -> egui::Response {
    let g = ui.painter().layout_no_wrap(text.to_string(), theme::regular(12.0), E4);
    let (rect, resp) = ui.allocate_exact_size(vec2(10.0 + g.size().x + 8.0 + theme::SWITCH.x + 8.0, 28.0), Sense::click());
    let painter = ui.painter();
    painter.rect_filled(rect, 7.0, white(if resp.hovered() { 14 } else { 8 }));
    painter.rect_stroke(rect, 7.0, Stroke::new(1.0_f32, white(26)));
    painter.galley(pos2(rect.left() + 10.0, rect.center().y - g.size().y / 2.0), g, E4);
    let sw = Rect::from_min_size(pos2(rect.right() - 8.0 - theme::SWITCH.x, rect.center().y - theme::SWITCH.y / 2.0), theme::SWITCH);
    theme::paint_switch(ui, sw, on, resp.hovered(), resp.id, p);
    resp.widget_info(|| egui::WidgetInfo::selected(egui::WidgetType::Checkbox, true, on, text));
    resp.on_hover_cursor(egui::CursorIcon::PointingHand)
}

/// A label with a switch on the right; the whole row toggles. Returns true when clicked.
fn switch_row(ui: &mut Ui, label: &str, on: bool, enabled: bool, p: &Palette) -> bool {
    let (rect, resp) = ui.allocate_exact_size(vec2(ui.available_width(), 22.0), if enabled { Sense::click() } else { Sense::hover() });
    let painter = ui.painter();
    let clip = painter.with_clip_rect(rect.with_max_x(rect.right() - theme::SWITCH.x - 6.0).intersect(painter.clip_rect()));
    clip.text(pos2(rect.left(), rect.center().y), egui::Align2::LEFT_CENTER, label, theme::regular(11.5), if enabled { TEXT_2 } else { white(70) });
    let sw = Rect::from_min_size(pos2(rect.right() - theme::SWITCH.x, rect.center().y - theme::SWITCH.y / 2.0), theme::SWITCH);
    ui.add_enabled_ui(enabled, |ui| theme::paint_switch(ui, sw, on, resp.hovered(), resp.id, p));
    resp.widget_info(|| egui::WidgetInfo::selected(egui::WidgetType::Checkbox, enabled, on, label));
    enabled && resp.on_hover_cursor(egui::CursorIcon::PointingHand).clicked()
}

/// A small key field ("B", "RSHIFT"). Returns the key's name when a valid one was typed.
fn key_box(ui: &mut Ui, buf: &mut String, w: f32) -> Option<String> {
    let valid = keys::normalize(buf).is_some();
    let te = egui::TextEdit::singleline(buf)
        .desired_width(w)
        .char_limit(16)
        .font(theme::regular(11.0))
        .horizontal_align(egui::Align::Center)
        .margin(vec2(6.0, 2.0))
        .text_color(if valid { TEXT } else { theme::ERROR });
    let resp = ui.add(te).on_hover_text("A key name, like B, F6, LSHIFT, RSHIFT or NONE");
    if resp.changed() {
        return keys::normalize(buf);
    }
    None
}

/// Where the picked HUD element sits: a 3 x 3 grid that places it at an edge, corner or the
/// middle, and its X and Y in percent of the screen (what the profile stores).
fn position_column(ui: &mut Ui, m: &catalog::Mod, v: &mut Value, def: (f64, f64), size: Option<Vec2>, p: &Palette) {
    col_frame(ui, true, |ui| {
        col_title(ui, "POSITION");
        let mut x = v[m.id]["x"].as_f64().unwrap_or(def.0);
        let mut y = v[m.id]["y"].as_f64().unwrap_or(def.1);
        let (w, h) = size.map(|s| (s.x as f64, s.y as f64)).unwrap_or((0.0, 0.0));
        let third = |c: f64| if c < 100.0 / 3.0 { 0 } else if c < 200.0 / 3.0 { 1 } else { 2 };
        let current = (third(x.min(100.0 - w) + w / 2.0), third(y.min(100.0 - h) + h / 2.0));
        let mut moved = false;
        ui.horizontal_top(|ui| {
            ui.spacing_mut().item_spacing.x = 12.0;
            ui.vertical(|ui| {
                ui.spacing_mut().item_spacing.y = 5.0;
                ui.label(RichText::new("Place").size(11.5).color(TEXT_2));
                let (grid, _) = ui.allocate_exact_size(vec2(66.0, 62.0), Sense::hover());
                ui.painter().rect_filled(grid, 8.0, white(5));
                ui.painter().rect_stroke(grid, 8.0, Stroke::new(1.0_f32, white(23)));
                let cw = (grid.width() - 8.0 - 6.0) / 3.0;
                for row in 0..3 {
                    for col in 0..3 {
                        let cell = Rect::from_min_size(pos2(grid.left() + 4.0 + col as f32 * (cw + 3.0), grid.top() + 4.0 + row as f32 * 19.0), vec2(cw, 16.0));
                        let names = [["top left", "top", "top right"], ["left", "middle", "right"], ["bottom left", "bottom", "bottom right"]];
                        let resp = ui.interact(cell, ui.id().with(("place", row, col)), Sense::click()).on_hover_text(format!("Place at the {}", names[row][col]));
                        let on = current == (col, row) && size.is_some();
                        let painter = ui.painter();
                        if on {
                            painter.rect_filled(cell, 4.0, p.soft);
                        } else if resp.hovered() {
                            painter.rect_filled(cell, 4.0, white(14));
                        }
                        painter.rect_stroke(cell, 4.0, Stroke::new(1.0_f32, if on { p.c } else { white(20) }));
                        painter.rect_filled(Rect::from_center_size(cell.center(), Vec2::splat(5.0)), 1.0, if on { p.c } else { white(89) });
                        if resp.clicked() {
                            x = [0.5, 50.0 - w / 2.0, 99.5 - w][col];
                            y = [0.5, 50.0 - h / 2.0, 99.5 - h][row];
                            moved = true;
                        }
                    }
                }
            });
            ui.vertical(|ui| {
                ui.spacing_mut().item_spacing.y = 5.0;
                ui.label(RichText::new("Offset").size(11.5).color(TEXT_2));
                for (label, val) in [("X", &mut x), ("Y", &mut y)] {
                    egui::Frame::none().fill(white(8)).stroke(Stroke::new(1.0_f32, white(23))).rounding(7.0).inner_margin(egui::Margin::symmetric(8.0, 1.0)).show(ui, |ui| {
                        ui.set_width(ui.available_width());
                        ui.horizontal(|ui| {
                            ui.label(RichText::new(label).size(11.5).color(TEXT_3));
                            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                ui.style_mut().visuals.widgets.inactive.weak_bg_fill = Color32::TRANSPARENT;
                                ui.style_mut().visuals.widgets.inactive.bg_stroke = Stroke::NONE;
                                let dv = egui::DragValue::new(val).speed(0.1).range(0.0..=100.0).max_decimals(1).suffix(" %");
                                moved |= ui.add_sized([ui.available_width(), 22.0], dv).changed();
                            });
                        });
                    });
                }
            });
        });
        ui.label(RichText::new("From the top left, in % of the screen.").size(11.0).color(TEXT_3));
        if moved {
            let r = |f: f64| (f.clamp(0.0, 100.0) * 10.0).round() / 10.0;
            catalog::set(v, m.id, "x", r(x).into());
            catalog::set(v, m.id, "y", r(y).into());
        }
    });
}

/// The picked HUD element's look: scale, text color, background and shadow.
fn look_column(ui: &mut Ui, m: &catalog::Mod, v: &mut Value, hud_color: &str, hud_shadow: bool, p: &Palette) {
    col_frame(ui, false, |ui| {
        col_title(ui, "LOOK");
        let mut scale = v[m.id]["scale"].as_f64().unwrap_or(1.0).clamp(0.5, 2.5);
        ui.horizontal(|ui| {
            ui.label(RichText::new("Scale").size(11.5).color(TEXT_2));
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                ui.label(RichText::new(format!("{:.0}%", scale * 100.0)).size(11.5).color(TEXT));
            });
        });
        ui.spacing_mut().slider_width = ui.available_width();
        ui.add_space(-6.0);
        if ui.add(egui::Slider::new(&mut scale, 0.5..=2.5).step_by(0.05).show_value(false)).changed() {
            catalog::set(v, m.id, "scale", ((scale * 100.0).round() / 100.0).into());
        }
        // Text color swatches (Minecraft's own colors).
        let current = v[m.id]["textColor"].as_str().map(|s| s.trim_start_matches('#').to_uppercase()).map(|s| if s.len() == 8 { s[2..].to_string() } else { s }).unwrap_or_else(|| hud_color.to_uppercase());
        ui.horizontal(|ui| {
            ui.label(RichText::new("Text color").size(11.5).color(TEXT_2));
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                ui.spacing_mut().item_spacing.x = 5.0;
                for (hex, name) in [("55FF55", "Green"), ("FF5555", "Red"), ("55FFFF", "Aqua"), ("FFAA00", "Gold"), ("FFFFFF", "White")] {
                    let (r, resp) = ui.allocate_exact_size(Vec2::splat(16.0), Sense::click());
                    let c = u32::from_str_radix(hex, 16).unwrap_or(0xFFFFFF);
                    let painter = ui.painter();
                    let on = current == hex;
                    if on {
                        painter.rect_stroke(r.expand(2.0), 5.0, Stroke::new(2.0_f32, Color32::from_rgb(13, 13, 16)));
                        painter.rect_stroke(r.expand(3.0), 6.0, Stroke::new(1.0_f32, p.c));
                    }
                    painter.rect_filled(r, 4.0, Color32::from_rgb((c >> 16) as u8, (c >> 8) as u8, c as u8));
                    painter.rect_stroke(r, 4.0, Stroke::new(1.0_f32, Color32::from_black_alpha(115)));
                    if resp.on_hover_text(format!("{name} text")).clicked() {
                        catalog::set(v, m.id, "textColor", format!("FF{hex}").into());
                    }
                }
            });
        });
        let bg = m.flag(v, "background", false);
        if switch_row(ui, "Background box", bg, true, p) {
            catalog::set(v, m.id, "background", (!bg).into());
        }
        let shadow = m.flag(v, "shadow", hud_shadow);
        if switch_row(ui, "Text shadow", shadow, true, p) {
            catalog::set(v, m.id, "shadow", (!shadow).into());
        }
    });
}

/// The picked mod's on/off options and its keys.
fn options_column(ui: &mut Ui, m: &catalog::Mod, v: &mut Value, key_edit: &mut std::collections::HashMap<String, String>, hud_key: &str, p: &Palette) {
    col_frame(ui, false, |ui| {
        col_title(ui, "OPTIONS");
        ui.spacing_mut().item_spacing.y = 7.0;
        for t in m.toggles {
            let on = m.flag(v, t.key, t.def);
            let enabled = t.needs.map_or(true, |n| m.toggles.iter().find(|o| o.key == n).map_or(true, |o| m.flag(v, o.key, o.def)));
            if switch_row(ui, t.label, on, enabled, p) {
                catalog::set(v, m.id, t.key, (!on).into());
            }
        }
        if m.toggles.is_empty() && m.keys.is_empty() && !m.more {
            ui.label(RichText::new("Nothing to set: it is on or off.").size(11.5).color(TEXT_3));
        }
        if m.more {
            ui.label(RichText::new(format!("More options in game: {hud_key}, then {}.", m.name)).size(11.0).color(TEXT_3));
        }
        if !m.keys.is_empty() {
            hline_here(ui);
            ui.add_space(1.0);
            for k in m.keys {
                ui.horizontal(|ui| {
                    ui.label(RichText::new(if k.label == "Key" { "Keybind" } else { k.label }).size(11.5).color(TEXT_2));
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        let buf = key_edit.entry(k.key.to_string()).or_insert_with(|| m.key_of(v, k));
                        if let Some(name) = key_box(ui, buf, 64.0) {
                            catalog::set(v, "keys", k.key, name.into());
                        }
                    });
                });
            }
        }
    });
}

fn accent_button(ui: &mut Ui, text: &str, p: &Palette) -> egui::Response {
    let galley = ui.painter().layout_no_wrap(text.to_string(), theme::semibold(13.0), Color32::WHITE);
    let (rect, resp) = ui.allocate_exact_size(vec2(galley.size().x + 36.0, 36.0), Sense::click());
    let painter = ui.painter();
    let hover = ui.ctx().animate_bool_with_time(resp.id.with("hover"), resp.hovered(), 0.15);
    theme::glow(painter, rect, 10.0, theme::mul_alpha(p.glow, 0.6 + 0.4 * hover), 22.0);
    let (deep, end) = (p.deep, p.btn_end);
    theme::h_gradient(painter, rect, 10.0, |t| theme::lerp(deep, end, (t * 0.8 + 0.2 * hover).clamp(0.0, 1.0)));
    painter.rect_stroke(rect, 10.0, Stroke::new(1.0_f32, white(46)));
    painter.galley(rect.center() - galley.size() / 2.0, galley, Color32::WHITE);
    resp.on_hover_cursor(egui::CursorIcon::PointingHand)
}

/// How a key name reads on screen ("RSHIFT" → "Right Shift").
fn key_label(name: &str) -> String {
    match name {
        "RSHIFT" => "Right Shift".into(),
        "LSHIFT" => "Left Shift".into(),
        "RCONTROL" => "Right Ctrl".into(),
        "LCONTROL" => "Left Ctrl".into(),
        "LMENU" => "Left Alt".into(),
        "RMENU" => "Right Alt".into(),
        "NONE" => "unbound".into(),
        other => other.to_string(),
    }
}

/// A rainbow track with a knob at `hue` (none for Mono). Returns the hue picked this frame and
/// whether the pick is finished (released or clicked), which is when to save.
fn hue_slider(ui: &mut Ui, hue: Option<u16>) -> (Option<u16>, bool) {
    let (rect, resp) = ui.allocate_exact_size(vec2(ui.available_width(), 24.0), Sense::click_and_drag());
    let knob_r = 9.0;
    let track = Rect::from_min_max(pos2(rect.left() + knob_r, rect.center().y - 4.0), pos2(rect.right() - knob_r, rect.center().y + 4.0));
    let painter = ui.painter();
    let bar = track.expand2(vec2(knob_r, 0.0));
    theme::h_gradient(painter, bar, 4.0, |t| theme::hsv((t * 359.0) as u16, 0.76, 1.0));
    painter.rect_stroke(bar, 4.0, Stroke::new(1.0_f32, white(30)));
    let picked = resp
        .interact_pointer_pos()
        .filter(|_| resp.dragged() || resp.clicked())
        .map(|pos| (((pos.x - track.left()) / track.width()).clamp(0.0, 1.0) * 359.0).round() as u16)
        .filter(|h| Some(*h) != hue);
    if let Some(h) = picked.or(hue) {
        let c = pos2(track.left() + track.width() * h as f32 / 359.0, track.center().y);
        theme::glow(painter, Rect::from_center_size(c, Vec2::splat(knob_r * 2.0)), knob_r, Color32::from_black_alpha(120), 8.0);
        painter.circle_filled(c, knob_r, theme::hsv(h, 0.76, 1.0));
        painter.circle_stroke(c, knob_r, Stroke::new(2.0_f32, Color32::WHITE));
    }
    (picked, resp.drag_stopped() || resp.clicked())
}

/// A Settings card: dark glass, a small letter-spaced title, then the content.
fn settings_card(ui: &mut Ui, title: &str, add: impl FnOnce(&mut Ui)) {
    theme::card_frame().show(ui, |ui| {
        ui.set_width(ui.available_width());
        ui.spacing_mut().item_spacing.y = 12.0;
        let (r, _) = ui.allocate_exact_size(vec2(ui.available_width(), 14.0), Sense::hover());
        card_label(ui.painter(), pos2(r.left(), r.center().y), title, 11.5);
        add(ui);
    });
}
