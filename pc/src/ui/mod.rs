//! The window.
mod covers;
mod glass;
mod look;
mod now;
mod pages;
mod parts;
mod snow;
use crate::{library, lyrics::{self, Lyrics}, player::{Player, View}, radio::Radio, song::{self, Place, Song}, soundcloud, store::{self, Kept, Playlist, Repeat, Settings, Theme}, youtube};
use covers::{Covers, Tones};
use eframe::egui::{self, pos2, vec2, Color32, Id, Key, Rect};
use egui_phosphor::{fill, regular as thin};
use glass::Glass;
use look::{t, Look};
use std::{collections::{HashMap, HashSet}, path::PathBuf, sync::{mpsc, Arc}, time::Instant};

#[derive(Clone, PartialEq, Debug)] pub enum Page { Home, Search, Songs, Albums, Artists, Loved, Album(String), Artist(String), List(u64), Settings }
pub type List = Arc<Vec<Song>>;
/// What a click asks for. It is done when the whole frame was drawn.
pub enum Act { Play(List, usize), Shuffle(List), Next(Song), Last(Song), Love(Song), Add(Song, u64), New(Option<Song>), Take(u64, usize), Drop(u64), Go(Page), Back, Radio, Show(PathBuf), Similar(Song) }
pub enum News { Library(Vec<Song>), Scan(usize, usize), Found(u64, bool, Result<Vec<Song>, String>), Home(Result<Vec<(String, Vec<Song>)>, String>), Lyrics(String, Option<Lyrics>), Folder(Option<PathBuf>), Devices(Vec<String>), Said(String), Play(Result<Vec<Song>, String>) }
pub struct Group { pub key: String, pub name: String, pub artist: String, pub songs: List }
#[derive(Default)] pub struct Shelf { pub all: List, pub albums: Vec<Group>, pub artists: Vec<Group> }
#[derive(Clone, Copy, PartialEq)] pub enum Side { None, Words, Queue }
#[derive(Clone, Copy, PartialEq)] pub enum Order { Added, Title, Artist, Album, Length }

pub struct App {
    player: Arc<Player>, radio: Radio, settings: Settings, kept: Kept, shelf: Shelf, covers: Covers, glass: Glass, look: Look, snow: snow::Snow, say: mpsc::Sender<News>, news: mpsc::Receiver<News>,
    page: Page, way: Vec<Page>, acts: Vec<Act>, query: String, asked: String, number: u64, typed: Instant, found: [Vec<Song>; 2], searching: [bool; 2], trouble: [Option<String>; 2], source: usize, home: Vec<(String, List)>, home_asked: bool, filter: String, order: Order,
    view: View, bars: [f32; 48], big: bool, side: Side, queue: bool, words: HashMap<String, Option<Arc<Lyrics>>>, asking: HashSet<String>, sung: now::Sung, tones: [Option<Tones>; 2], shift: Instant, scan: Option<(usize, usize)>, toast: Option<(String, Instant)>, naming: Option<(Option<Song>, u64, String)>, devices: Vec<String>, saved: Instant, dirty: bool, start: Instant, beat: f32, volume_before: f32, dropping: Option<u64>, controls: Option<souvlaki::MediaControls>, orders: mpsc::Receiver<souvlaki::MediaControlEvent>, shown: (u64, bool),
}

pub fn run() -> eframe::Result {
    let icon = image::load_from_memory(include_bytes!("../../assets/icon.png")).map(|i| i.to_rgba8()).ok();
    let mut v = egui::ViewportBuilder::default().with_title("AkeHook").with_app_id("akehook").with_inner_size([1240.0, 800.0]).with_min_inner_size([860.0, 560.0]).with_drag_and_drop(true);
    if let Some(i) = icon { let (w, h) = i.dimensions(); v = v.with_icon(egui::IconData { rgba: i.into_raw(), width: w, height: h }); }
    let o = eframe::NativeOptions { viewport: v, multisampling: 0, centered: true, renderer: eframe::Renderer::Glow, ..Default::default() };
    eframe::run_native("AkeHook", o, Box::new(|c| Ok(Box::new(App::new(c)))))
}

impl App {
    fn new(c: &eframe::CreationContext) -> App {
        let mut settings: Settings = store::load("settings.json"); let kept: Kept = store::load("kept.json"); let songs: Vec<Song> = store::load("library.json");
        if settings.language.is_empty() { settings.language = look::usual().into(); } look::language(&settings.language); look::letters(&c.egui_ctx); if settings.scale != 1.0 { c.egui_ctx.set_zoom_factor(settings.scale); }
        let player = Player::new(settings.clone(), true); player.restore(kept.queue.clone(), kept.at, kept.ms); let (say, news) = mpsc::channel(); let (order, orders) = mpsc::channel(); let l = Look::new(true, Color32::WHITE, 0.5);
        let mut a = App { player, radio: Radio::new(), kept, shelf: Shelf::default(), covers: Covers::new(&c.egui_ctx), glass: Glass::new(c.gl.as_ref()), look: l, snow: Default::default(), say, news, page: Page::Home, way: vec![], acts: vec![], query: String::new(), asked: String::new(), number: 0, typed: Instant::now(), found: Default::default(), searching: [false; 2], trouble: [None, None], source: 0, home: vec![], home_asked: false, filter: String::new(), order: Order::Added, view: View::default(), bars: [0.0; 48], big: false, side: Side::Words, queue: false, words: HashMap::new(), asking: HashSet::new(), sung: Default::default(), tones: [None, None], shift: Instant::now(), scan: None, toast: None, naming: None, devices: vec![], saved: Instant::now(), dirty: false, start: Instant::now(), beat: 0.0, volume_before: settings.volume, dropping: None, controls: controls(c, order, &c.egui_ctx), orders, shown: (0, false), settings };
        a.sort(songs); a.scan(&c.egui_ctx); a
    }
    fn work(&self, ctx: &egui::Context, f: impl FnOnce(&mpsc::Sender<News>) + Send + 'static) { let (s, c) = (self.say.clone(), ctx.clone()); std::thread::spawn(move || { f(&s); c.request_repaint(); }); }
    fn scan(&mut self, ctx: &egui::Context) { if self.scan.is_some() || self.settings.folders.is_empty() { return; } self.scan = Some((0, 0)); let (f, k, c) = (self.settings.folders.clone(), self.shelf.all.clone(), ctx.clone()); self.work(ctx, move |s| { let all = library::scan(&f, &k, |i, n| { let _ = s.send(News::Scan(i, n)); c.request_repaint(); }); let _ = s.send(News::Library(all)); }); }
    /// Puts the songs of the library on their shelves.
    fn sort(&mut self, mut songs: Vec<Song>) {
        songs.sort_by(|a, b| b.added.cmp(&a.added).then_with(|| a.title.cmp(&b.title))); let mut albums: HashMap<String, Vec<Song>> = HashMap::new(); let mut artists: HashMap<String, Vec<Song>> = HashMap::new();
        for s in &songs { if !s.album.is_empty() { albums.entry(s.album_key()).or_default().push(s.clone()); } for a in names(&s.artist) { artists.entry(a.to_lowercase()).or_default().push(s.clone()); } }
        self.shelf.albums = albums.into_iter().map(|(key, mut v)| { v.sort_by_key(|s| (s.number, s.title.clone())); let one = v.iter().all(|s| s.artist == v[0].artist); Group { key, name: v[0].album.clone(), artist: if one { v[0].artist.clone() } else { most(v.iter().flat_map(|s| names(&s.artist).into_iter().take(1))) }, songs: Arc::new(v) } }).collect(); self.shelf.albums.sort_by_key(|g| std::cmp::Reverse(g.songs.iter().map(|s| s.added).max()));
        self.shelf.artists = artists.into_iter().map(|(key, v)| Group { name: names(&v[0].artist).into_iter().find(|n| n.to_lowercase() == key).unwrap_or(&key).to_owned(), artist: String::new(), key, songs: Arc::new(v) }).collect(); self.shelf.artists.sort_by(|a, b| a.key.cmp(&b.key));
        self.shelf.all = Arc::new(songs); *self.player.library.lock().unwrap() = self.shelf.all.clone();
    }
    fn hears(&mut self, ctx: &egui::Context) {
        while let Ok(n) = self.news.try_recv() { match n {
            News::Scan(i, n) => self.scan = Some((i, n)),
            News::Library(v) => { self.scan = None; store::save("library.json", &v); self.sort(v); }
            News::Found(n, sc, r) => if n == self.number { let k = sc as usize; self.searching[k] = false; match r { Ok(v) => { self.found[k] = v; self.trouble[k] = None; } Err(e) => { self.found[k].clear(); self.trouble[k] = Some(e); } } },
            News::Home(r) => if let Ok(v) = r { self.home = v.into_iter().map(|(n, s)| (n, Arc::new(s))).collect(); },
            News::Lyrics(id, l) => { self.asking.remove(&id); if let Some(l) = &l { store::keep_lyrics(&id, l); } self.words.insert(id, l.map(Arc::new)); }
            News::Folder(Some(f)) => { if !self.settings.folders.contains(&f) { self.settings.folders.push(f); self.dirty = true; self.scan = None; self.scan(ctx); } } News::Folder(None) => {}
            News::Devices(d) => self.devices = d, News::Said(s) => self.tell(s),
            News::Play(Ok(v)) if !v.is_empty() => self.player.play(&v, 0), News::Play(_) => self.tell(t("Не получилось найти похожее", "Nothing similar was found").into()),
        } }
        for n in self.player.notices() { self.tell(n); }
        for s in self.player.played() { *self.kept.plays.entry(s.id.clone()).or_insert(0) += 1; self.kept.recent.retain(|x| x.id != s.id); self.kept.recent.insert(0, s); self.kept.recent.truncate(60); self.dirty = true; }
        use souvlaki::MediaControlEvent as E;
        while let Ok(e) = self.orders.try_recv() { match e { E::Play => self.player.run(true), E::Pause | E::Stop => self.player.run(false), E::Toggle => self.player.toggle(), E::Next => self.player.forward(), E::Previous => self.player.back(), E::SetPosition(p) => self.player.seek(p.0.as_secs_f64() * 1000.0), E::Raise => ctx.send_viewport_cmd(egui::ViewportCommand::Focus), E::Quit => ctx.send_viewport_cmd(egui::ViewportCommand::Close), _ => {} } }
    }
    fn tell(&mut self, s: String) { self.toast = Some((s, Instant::now())); }
    fn loved(&self, s: &Song) -> bool { self.kept.loved.iter().any(|x| x.id == s.id) }
    fn go(&mut self, p: Page) { if self.page != p { let old = std::mem::replace(&mut self.page, p); self.way.push(old); self.filter.clear(); } self.big = false; }

    fn obey(&mut self, ctx: &egui::Context) {
        for a in std::mem::take(&mut self.acts) { match a {
            Act::Play(l, i) => { self.radio.stop(&self.player); self.player.play(&l, i); } Act::Shuffle(l) => { self.radio.stop(&self.player); self.player.shuffle(&l); }
            Act::Next(s) => { self.tell(format!("{} «{}»", t("Следующей:", "Next:"), s.title)); self.player.play_next(s); } Act::Last(s) => { self.tell(format!("{} «{}»", t("В очереди:", "In the queue:"), s.title)); self.player.play_last(s); }
            Act::Love(s) => { if self.loved(&s) { self.kept.loved.retain(|x| x.id != s.id); } else { self.kept.loved.insert(0, s); } self.dirty = true; }
            Act::Add(s, id) => { let mut told = None; if let Some(p) = self.kept.playlists.iter_mut().find(|p| p.id == id) { if p.songs.iter().any(|x| x.id == s.id) { told = Some(format!("{} «{}»", t("Уже есть в", "Already in"), p.name)); } else { told = Some(format!("{} «{}»", t("Добавлено в", "Added to"), p.name)); p.songs.push(s); self.dirty = true; } } if let Some(x) = told { self.tell(x); } }
            Act::New(s) => self.naming = Some((s, 0, String::new())), Act::Take(id, i) => { if let Some(p) = self.kept.playlists.iter_mut().find(|p| p.id == id) { if i < p.songs.len() { p.songs.remove(i); self.dirty = true; } } }
            Act::Drop(id) => self.dropping = Some(id), Act::Go(p) => self.go(p), Act::Back => if let Some(p) = self.way.pop() { self.page = p; self.filter.clear(); },
            Act::Radio => { let all: Vec<Song> = if self.shelf.all.len() >= 5 { self.shelf.all.to_vec() } else { self.kept.loved.iter().chain(&self.kept.recent).chain(self.home.iter().flat_map(|h| h.1.iter())).cloned().collect() }; if all.is_empty() { self.tell(t("Добавь музыку, и радио заиграет", "Add some music and the radio will play").into()); } else { let (s, c) = (self.say.clone(), ctx.clone()); self.radio.start(&self.player, &all, hour(), move |x| { let _ = s.send(News::Said(x)); c.request_repaint(); }); } }
            Act::Show(p) => show(&p),
            Act::Similar(s) => { self.tell(t("Ищу похожее…", "Looking for similar songs…").into()); let l = self.settings.language.clone(); self.work(ctx, move |x| { let id = match &s.place { Place::YouTube(id) => Ok(id.clone()), Place::SoundCloud(id) => { let r = soundcloud::like(id).map(|mut v| { v.insert(0, s.clone()); v }); let _ = x.send(News::Play(r)); return; } Place::File(_) => youtube::search(&format!("{} {}", s.artist, s.title), &l).and_then(|v| v.into_iter().find_map(|s| if let Place::YouTube(id) = s.place { Some(id) } else { None }).ok_or_else(String::new)) }; let _ = x.send(News::Play(id.and_then(|id| youtube::like(&id, &l)).map(|mut v| { v.insert(0, s.clone()); v }))); }); }
        } }
    }
    fn save(&mut self) { let (q, at) = self.player.queue(); let from = at.unwrap_or(0).saturating_sub(50); self.kept.queue = q.into_iter().skip(from).take(300).map(|e| e.song).collect(); self.kept.at = at.unwrap_or(0) - from; self.kept.ms = self.view.at; store::save("kept.json", &self.kept); store::save("settings.json", &self.settings); self.saved = Instant::now(); self.dirty = false; }
    fn words_of(&mut self, ctx: &egui::Context) -> Option<Option<Arc<Lyrics>>> {
        let s = self.view.song.clone()?; if let Some(l) = self.words.get(&s.id) { return Some(l.clone()); }
        if self.asking.insert(s.id.clone()) { let online = self.settings.online; self.work(ctx, move |x| { let l = store::lyrics(&s.id).or_else(|| { let own = if let Place::File(p) = &s.place { library::words(p) } else { None }; lyrics::find(&s, own, online) }); let _ = x.send(News::Lyrics(s.id, l)); }); } None
    }
    fn keys(&mut self, ctx: &egui::Context) {
        if ctx.egui_wants_keyboard_input() { if ctx.input(|i| i.key_pressed(Key::Escape)) { ctx.memory_mut(|m| m.stop_text_input()); } return; }
        let (space, left, right, up, down, esc, find, love, m, q, words, big) = ctx.input_mut(|i| { let c = egui::Modifiers::COMMAND; (i.consume_key(egui::Modifiers::NONE, Key::Space), i.consume_key(c, Key::ArrowLeft), i.consume_key(c, Key::ArrowRight), i.consume_key(c, Key::ArrowUp), i.consume_key(c, Key::ArrowDown), i.key_pressed(Key::Escape), i.consume_key(c, Key::F), i.consume_key(c, Key::L), i.key_pressed(Key::M), i.key_pressed(Key::Q), i.key_pressed(Key::T), i.key_pressed(Key::F11)) });
        let (l5, r5) = ctx.input(|i| (i.modifiers.is_none() && i.key_pressed(Key::ArrowLeft), i.modifiers.is_none() && i.key_pressed(Key::ArrowRight)));
        if space { self.player.toggle(); } if left { self.player.back(); } if right { self.player.forward(); } if l5 { self.player.seek(self.view.at - 5000.0); } if r5 { self.player.seek(self.view.at + 5000.0); }
        if up || down { self.settings.volume = (self.settings.volume + if up { 0.05 } else { -0.05 }).clamp(0.0, 1.0); self.player.set(self.settings.clone()); } if m { self.mute(); } if q { self.queue = !self.queue; }
        if esc && !egui::Popup::is_any_open(ctx) { if self.queue { self.queue = false } else if self.big { self.big = false } else { self.acts.push(Act::Back) } } if find { self.go(Page::Search); ctx.memory_mut(|m| m.request_focus(Id::unique("search"))); } if words && self.view.song.is_some() { self.big = !self.big || self.side != Side::Words; self.side = Side::Words; }
        if love { if let Some(s) = self.view.song.clone() { self.acts.push(Act::Love(s)); } } if big { let f = ctx.input(|i| i.viewport().fullscreen.unwrap_or(false)); ctx.send_viewport_cmd(egui::ViewportCommand::Fullscreen(!f)); }
    }
    fn mute(&mut self) { if self.settings.volume > 0.0 { self.volume_before = self.settings.volume; self.settings.volume = 0.0; } else { self.settings.volume = self.volume_before.max(0.1); } self.player.set(self.settings.clone()); }
    /// Tells the system what plays, so that its own buttons work.
    fn report(&mut self) {
        let v = &self.view; let Some(c) = &mut self.controls else { return }; let Some(s) = &v.song else { return }; use souvlaki::*;
        if self.shown.0 != v.key { let _ = c.set_metadata(MediaMetadata { title: Some(&s.title), artist: Some(&s.artist), album: Some(&s.album), cover_url: s.cover.as_deref().filter(|u| u.starts_with("https://")), duration: Some(std::time::Duration::from_millis(v.ms as u64)) }); }
        if self.shown != (v.key, v.playing) { let p = Some(MediaPosition(std::time::Duration::from_millis(v.at as u64))); let _ = c.set_playback(if v.playing { MediaPlayback::Playing { progress: p } } else { MediaPlayback::Paused { progress: p } }); self.shown = (v.key, v.playing); }
    }
}

fn controls(c: &eframe::CreationContext, to: mpsc::Sender<souvlaki::MediaControlEvent>, ctx: &egui::Context) -> Option<souvlaki::MediaControls> {
    #[cfg(windows)] let hwnd = { use raw_window_handle::{HasWindowHandle, RawWindowHandle}; match c.window_handle().ok().map(|h| h.as_raw()) { Some(RawWindowHandle::Win32(h)) => Some(h.hwnd.get() as *mut std::ffi::c_void), _ => None } };
    #[cfg(not(windows))] let hwnd = { let _ = c; None };
    // Without a bus in the session there is nobody to talk to.
    #[cfg(all(unix, not(target_os = "macos")))] if std::env::var_os("DBUS_SESSION_BUS_ADDRESS").is_none() && !std::env::var_os("XDG_RUNTIME_DIR").is_some_and(|d| std::path::Path::new(&d).join("bus").exists()) { return None; }
    let mut m = souvlaki::MediaControls::new(souvlaki::PlatformConfig { display_name: "AkeHook", dbus_name: "akehook", hwnd }).map_err(|e| eprintln!("no media keys: {e:?}")).ok()?; let ctx = ctx.clone(); m.attach(move |e| { let _ = to.send(e); ctx.request_repaint(); }).ok()?; Some(m)
}
/// "A, B & C": each of them.
pub fn names(a: &str) -> Vec<&str> { let v: Vec<&str> = a.split([',', ';', '/']).flat_map(|x| x.split(" & ")).flat_map(|x| x.split(" feat. ")).flat_map(|x| x.split(" x ")).map(str::trim).filter(|x| !x.is_empty()).collect(); if v.is_empty() { vec![] } else { v } }
fn most<'a>(all: impl Iterator<Item = &'a str>) -> String { let mut m: HashMap<&str, usize> = HashMap::new(); for a in all { *m.entry(a).or_insert(0) += 1; } m.into_iter().max_by_key(|x| (x.1, std::cmp::Reverse(x.0))).map(|x| x.0.to_owned()).unwrap_or_default() }
/// The hour here, as far as the system tells it without asking for more than the environment.
fn hour() -> u64 {
    #[cfg(unix)] { extern "C" { fn time(t: *mut i64) -> i64; fn localtime(t: *const i64) -> *const i32; } unsafe { let mut n = 0i64; time(&mut n); let p = localtime(&n); if !p.is_null() { return *p.add(2) as u64; } } }
    #[cfg(windows)] { #[link(name = "kernel32")] extern "system" { fn GetLocalTime(t: *mut u16); } let mut t = [0u16; 8]; unsafe { GetLocalTime(t.as_mut_ptr()) }; return t[4] as u64; }
    #[allow(unreachable_code)] { song::now() / 3600 % 24 }
}
/// Opens the folder of a file.
fn show(p: &std::path::Path) {
    #[cfg(windows)] let _ = std::process::Command::new("explorer").arg(format!("/select,{}", p.display())).spawn();
    #[cfg(target_os = "macos")] let _ = std::process::Command::new("open").arg("-R").arg(p).spawn();
    #[cfg(all(unix, not(target_os = "macos")))] if let Some(d) = p.parent() { let _ = std::process::Command::new("xdg-open").arg(d).spawn(); }
}

impl eframe::App for App {
    fn clear_color(&self, _: &egui::Visuals) -> [f32; 4] { self.look.ground.to_normalized_gamma_f32() }
    fn on_exit(&mut self, _: Option<&eframe::glow::Context>) { self.save(); self.player.leave(); }
    fn ui(&mut self, ui: &mut egui::Ui, _: &mut eframe::Frame) {
        let ctx = ui.ctx().clone(); self.covers.turn(&ctx); self.hears(&ctx); let before = self.view.key; self.view = self.player.view();
        // The colours of the cover go over into those of the next one.
        if let Some(s) = self.view.song.clone() { self.covers.get(&s, 128.0); if let Some(x) = self.covers.tones(&s) { if self.tones[1].as_ref().is_none_or(|o| o.id != x.id) { self.tones[0] = self.tones[1].take().or(Some(x.clone())); self.tones[1] = Some(x); self.shift = Instant::now(); } } }
        let fade = (self.shift.elapsed().as_secs_f32() / 0.9).min(1.0); let dark = match self.settings.theme { Theme::Dark => true, Theme::Light => false, Theme::Auto => ctx.system_theme().is_none_or(|t| t == egui::Theme::Dark) };
        let own = { let a = self.settings.accent; [(a >> 16) as u8, (a >> 8) as u8, a as u8] }; let accent = match (&self.tones, self.settings.cover_colors) { ([Some(a), Some(b)], true) => look::mix(look::readable(a.accent, dark), look::readable(b.accent, dark), fade), _ => look::readable(own, dark) };
        let l = Look::new(dark, accent, self.settings.glass); if l != self.look { look::dress(&ctx, &l); self.look = l; }
        if self.view.playing { self.player.engine.bars(&mut self.bars); } else { self.bars.iter_mut().for_each(|b| *b *= 0.85); } self.beat += ((self.view.bass * 5.0).min(1.0) - self.beat) * 0.25;
        self.keys(&ctx); let all = ui.max_rect(); if before != self.view.key { self.sung = Default::default(); }
        for f in ctx.input(|i| i.raw.dropped_files.iter().map(|f| f.path().to_path_buf()).filter(|p| p.is_absolute()).collect::<Vec<_>>()) { if f.is_dir() { let _ = self.say.send(News::Folder(Some(f))); } else if library::ours(&f) { self.player.play_next(library::read(&f, song::now())); } }

        let open = ctx.animate_bool_with_time_and_easing(Id::unique("big"), self.big && self.view.song.is_some(), 0.42, egui::emath::easing::cubic_out);
        if open < 1.0 { self.ground(ui, all, fade); self.content(ui, all); self.sidebar(ui, all); }
        let queue = ctx.animate_bool_with_time_and_easing(Id::unique("queue"), self.queue, 0.28, egui::emath::easing::cubic_out);
        let bar = if self.view.song.is_some() && open < 1.0 { Some(self.bar(ui, all)) } else { None };
        if self.settings.snow && winter() && open < 1.0 { let dt = ctx.input(|i| i.stable_dt); let finger = ctx.input(|i| i.pointer.hover_pos()); let p = ctx.layer_painter(egui::LayerId::new(egui::Order::Middle, Id::unique("snow"))); self.snow.draw(&p, all, bar, dt, finger, self.look.dark); }
        if queue > 0.0 && open < 0.5 { self.queue_panel(ui, all, queue); }
        if open > 0.0 { self.big_page(ui, all, open, fade); }
        self.dialogs(&ctx); self.toasts(&ctx, all); self.obey(&ctx); self.report();
        if self.dirty && self.saved.elapsed().as_secs() > 2 || self.view.playing && self.saved.elapsed().as_secs() > 60 { self.save(); }
        // Only as many frames as there is something to see.
        let moves = self.view.playing || fade < 1.0 || self.toast.is_some() || self.searching[0] || self.searching[1] || self.settings.snow && winter() && ctx.input(|i| i.focused); if moves && !ctx.input(|i| i.viewport().minimized.unwrap_or(false)) { ctx.request_repaint(); } else { ctx.request_repaint_after(std::time::Duration::from_millis(400)); }
    }
}
/// Snow belongs to winter.
fn winter() -> bool { let d = song::now() / 86400; let y = d as f64 / 365.2425; let day = (y.fract() * 365.2425) as u32; !(60..334).contains(&day) || std::env::var_os("AKEHOOK_SNOW").is_some() }

impl App {
    fn ground(&mut self, ui: &mut egui::Ui, all: Rect, fade: f32) {
        ui.painter().rect_filled(all, 0.0, self.look.ground); let c = self.tones.each_ref().map(|t| t.as_ref().map(|t| (t.id, t.small.clone())));
        if c[1].is_some() { self.glass.light(ui.painter(), all, c, fade, self.start.elapsed().as_secs_f32() * 0.6, self.beat * 0.3, if self.look.dark { 0.34 } else { 0.30 }, if self.look.dark { 0.55 } else { 1.0 }, if self.look.dark { 0.0 } else { 0.35 }); }
    }
    fn sidebar(&mut self, ui: &mut egui::Ui, all: Rect) {
        let r = Rect::from_min_max(all.min + vec2(12.0, 12.0), pos2(all.left() + 232.0, all.bottom() - if self.view.song.is_some() { 104.0 } else { 12.0 })); let l = self.look;
        parts::shadow(ui.painter(), r, 22.0, 26, if l.dark { 70 } else { 22 }); self.glass.pane(ui.painter(), 1, r, glass::Look { radius: 22.0, tint: l.glass, strength: self.settings.glass, dark: l.dark, alpha: 1.0 });
        ui.scope_builder(egui::UiBuilder::new().max_rect(r.shrink2(vec2(12.0, 14.0))).id_salt("side"), |ui| {
            ui.set_clip_rect(r); let (h, _) = ui.allocate_exact_size(vec2(ui.available_width(), 42.0), egui::Sense::hover()); let logo = Rect::from_min_size(h.min + vec2(6.0, 3.0), vec2(32.0, 32.0)); let id = self.logo(ui.ctx()); parts::image(ui.painter(), Some(id), logo, 9.0, &l, ""); ui.painter().text(pos2(logo.right() + 10.0, logo.center().y), egui::Align2::LEFT_CENTER, "AkeHook", look::heavy(18.0), l.ink); ui.add_space(8.0);
            for (p, a, b, n) in [(Page::Home, thin::HOUSE, fill::HOUSE, t("Главная", "Home")), (Page::Search, thin::MAGNIFYING_GLASS, fill::MAGNIFYING_GLASS, t("Поиск", "Search")), (Page::Songs, thin::MUSIC_NOTE, fill::MUSIC_NOTE, t("Песни", "Songs")), (Page::Albums, thin::VINYL_RECORD, fill::VINYL_RECORD, t("Альбомы", "Albums")), (Page::Artists, thin::MICROPHONE_STAGE, fill::MICROPHONE_STAGE, t("Артисты", "Artists")), (Page::Loved, thin::HEART, fill::HEART, t("Любимое", "Favourites"))] { if self.tab(ui, &p, a, b, n) { self.go(p); } }
            ui.add_space(10.0); let (h, _) = ui.allocate_exact_size(vec2(ui.available_width(), 26.0), egui::Sense::hover()); ui.painter().text(h.left_center() + vec2(12.0, 0.0), egui::Align2::LEFT_CENTER, t("Плейлисты", "Playlists"), look::medium(12.5), l.dim); if parts::button(ui, Rect::from_center_size(h.right_center() - vec2(16.0, 0.0), vec2(26.0, 26.0)), thin::PLUS, 14.0, &l, false, t("Новый плейлист", "New playlist")).clicked() { self.acts.push(Act::New(None)); }
            let last = Rect::from_min_max(pos2(r.left() + 12.0, r.bottom() - 50.0), pos2(r.right() - 12.0, r.bottom() - 6.0)); let room = last.top() - 6.0 - ui.cursor().top(); let lists: Vec<(u64, String)> = self.kept.playlists.iter().map(|p| (p.id, p.name.clone())).collect();
            if room > 24.0 { egui::ScrollArea::vertical().max_height(room).auto_shrink([false, false]).id_salt("lists").show(ui, |ui| for (id, n) in lists { if self.tab(ui, &Page::List(id), thin::PLAYLIST, fill::PLAYLIST, &n) { self.go(Page::List(id)); } }); }
            ui.scope_builder(egui::UiBuilder::new().max_rect(last).id_salt("last"), |ui| if self.tab(ui, &Page::Settings, thin::GEAR_SIX, fill::GEAR_SIX, t("Настройки", "Settings")) { self.go(Page::Settings); self.ask_devices(ui.ctx()); });
        });
    }
    fn ask_devices(&self, ctx: &egui::Context) { let p = self.player.clone(); self.work(ctx, move |s| { let _ = s.send(News::Devices(p.engine.devices())); }); }
    fn logo(&self, ctx: &egui::Context) -> egui::TextureId { let k = Id::unique("logo"); if let Some(h) = ctx.data(|d| d.get_temp::<egui::TextureHandle>(k)) { return h.id(); } let i = image::load_from_memory(include_bytes!("../../assets/icon.png")).expect("the icon").resize_exact(96, 96, image::imageops::FilterType::CatmullRom).to_rgba8(); let h = ctx.load_texture("logo", egui::ColorImage::from_rgba_unmultiplied([96, 96], &i), egui::TextureOptions::LINEAR); let id = h.id(); ctx.data_mut(|d| d.insert_temp(k, h)); id }
    fn tab(&mut self, ui: &mut egui::Ui, p: &Page, a: &str, b: &str, name: &str) -> bool {
        let l = self.look; let on = self.page == *p || self.page != *p && matches!((&self.page, p), (Page::Album(_), Page::Albums) | (Page::Artist(_), Page::Artists)); let tall = if ui.ctx().content_rect().height() < 640.0 { 33.0 } else { 38.0 }; let (r, x) = ui.allocate_exact_size(vec2(ui.available_width(), tall), egui::Sense::click()); let x = parts::hand(x); let w = parts::warm(ui, &x); let q = ui.ctx().animate_bool_with_time(x.id.with("on"), on, 0.18); let p = ui.painter();
        p.rect_filled(r, 12.0, look::mix(l.fill.gamma_multiply(w * 0.8), l.accent.gamma_multiply(0.16), q)); let c = look::mix(l.ink, l.accent, q); p.text(pos2(r.left() + 23.0, r.center().y), egui::Align2::CENTER_CENTER, if on { b } else { a }, if on { look::solid(19.0) } else { look::icon(19.0) }, look::mix(l.dim, l.accent, q)); let g = parts::clip(p, name, look::medium(14.0), c, r.width() - 54.0); p.galley(pos2(r.left() + 42.0, r.center().y - g.size().y / 2.0), g, c); x.widget_info(|| egui::WidgetInfo::selected(egui::Role::Button, true, on, name)); ui.add_space(-4.0); x.clicked()
    }
    fn content(&mut self, ui: &mut egui::Ui, all: Rect) {
        let r = Rect::from_min_max(pos2(all.left() + 244.0, all.top()), all.max); let k = Id::unique("page"); let name = format!("{:?}", self.page); let t0: (String, f64) = ui.data(|d| d.get_temp(k)).unwrap_or_default(); let now = ui.input(|i| i.time); let since = if t0.0 != name { ui.data_mut(|d| d.insert_temp(k, (name.clone(), now))); 0.0 } else { now - t0.1 }; let e = 1.0 - (1.0 - (since / 0.26).min(1.0) as f32).powi(3); if e < 1.0 { ui.ctx().request_repaint(); }
        ui.scope_builder(egui::UiBuilder::new().max_rect(r.translate(vec2(0.0, 14.0 * (1.0 - e)))).id_salt(&name), |ui| { ui.set_clip_rect(r); ui.multiply_opacity(e); self.page(ui, r); });
    }
    fn dialogs(&mut self, ctx: &egui::Context) {
        let l = self.look;
        if let Some((s, id, mut name)) = self.naming.take() {
            let mut keep = true; let mut done = false;
            let m = egui::Modal::new(Id::unique("naming")).show(ctx, |ui| { ui.set_width(330.0); ui.add_space(4.0); ui.label(egui::RichText::new(if id == 0 { t("Новый плейлист", "New playlist") } else { t("Имя плейлиста", "Name of the playlist") }).font(look::heavy(18.0))); ui.add_space(6.0); let f = Id::unique("name"); let r = parts::field(ui, &mut name, t("Название", "Name"), thin::PLAYLIST, 330.0, &l, f); if ui.memory(|m| m.focused().is_none()) { r.request_focus(); } done = ui.input(|i| i.key_pressed(Key::Enter)); ui.add_space(6.0); ui.horizontal(|ui| { if parts::capsule(ui, "", t("Готово", "Done"), true, &l).clicked() { done = true; } if parts::capsule(ui, "", t("Отмена", "Cancel"), false, &l).clicked() { keep = false; } }); });
            if m.should_close() { keep = false; } if done && !name.trim().is_empty() { let name = name.trim().to_owned(); if id != 0 { if let Some(p) = self.kept.playlists.iter_mut().find(|p| p.id == id) { p.name = name; } } else { let id = song::hash(&format!("{name}{}{}", song::now(), self.kept.playlists.len())) | 1; self.kept.playlists.push(Playlist { id, name, songs: s.into_iter().collect() }); self.go(Page::List(id)); } self.dirty = true; } else if keep { self.naming = Some((s, id, name)); }
        }
        if let Some(id) = self.dropping { let n = self.kept.playlists.iter().find(|p| p.id == id).map(|p| p.name.clone()).unwrap_or_default(); let mut end = None;
            let m = egui::Modal::new(Id::unique("dropping")).show(ctx, |ui| { ui.set_width(330.0); ui.label(egui::RichText::new(format!("{} «{n}»?", t("Удалить плейлист", "Delete the playlist"))).font(look::heavy(18.0))); ui.label(egui::RichText::new(t("Сами песни останутся.", "The songs themselves stay.")).color(l.dim)); ui.add_space(8.0); ui.horizontal(|ui| { let red = Look { accent: Color32::from_rgb(255, 59, 48), ..l }; if parts::capsule(ui, fill::TRASH, t("Удалить", "Delete"), true, &red).clicked() { end = Some(true); } if parts::capsule(ui, "", t("Отмена", "Cancel"), false, &l).clicked() { end = Some(false); } }); });
            if m.should_close() && end.is_none() { end = Some(false); } if let Some(yes) = end { self.dropping = None; if yes { self.kept.playlists.retain(|p| p.id != id); self.dirty = true; if self.page == Page::List(id) { self.page = Page::Home; } self.way.retain(|p| *p != Page::List(id)); } } }
    }
    fn toasts(&mut self, ctx: &egui::Context, all: Rect) {
        let Some((s, at)) = &self.toast else { return }; let e = at.elapsed().as_secs_f32(); if e > 3.4 { self.toast = None; return; } let k = (e / 0.28).min(1.0).min((3.4 - e) / 0.3); let k = 1.0 - (1.0 - k).powi(3); let l = self.look;
        let p = ctx.layer_painter(egui::LayerId::new(egui::Order::Tooltip, Id::unique("toast"))); let g = parts::clip(&p, s, look::medium(14.0), l.ink, (all.width() - 160.0).min(560.0)); let w = g.size().x + 44.0; let r = Rect::from_center_size(pos2(all.center().x, all.top() + 14.0 + 22.0 * k), vec2(w, 42.0)); let mut p = p; p.set_opacity(k); parts::shadow(&p, r, 21.0, 24, 60); self.glass.pane(&p, 9, r, glass::Look { radius: 21.0, tint: l.glass, strength: 0.7, dark: l.dark, alpha: k }); p.galley(r.center() - g.size() / 2.0, g, l.ink);
    }
    fn cycle(&mut self) { self.settings.repeat = match self.settings.repeat { Repeat::Off => Repeat::All, Repeat::All => Repeat::One, Repeat::One => Repeat::Off }; self.player.set(self.settings.clone()); self.dirty = true; }
}
#[cfg(test)] mod tests { #[test] fn several_names() { assert_eq!(super::names("A, B & C feat. D"), ["A", "B", "C", "D"]); assert_eq!(super::most(["a", "b", "b"].into_iter()), "b"); } }
