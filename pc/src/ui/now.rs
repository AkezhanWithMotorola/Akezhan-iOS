//! What plays: the bar at the bottom, the page behind it, the words and the queue.
use super::{glass, look::{self, heavy, medium, mix, regular, t, Look}, parts::{self, button, hand, line, round, warm}, Act, App, Side};
use crate::{song::time, store::Repeat};
use eframe::egui::{self, epaint, pos2, vec2, Align2, Color32, Galley, Id, Pos2, Rect, Sense, Ui};
use egui_phosphor::{fill, regular as thin};
use std::sync::Arc;

/// Where every line of the words is and how fast it moves.
#[derive(Default)] pub struct Sung { at: Vec<f32>, speed: Vec<f32>, tall: Vec<f32>, width: f32, light: Vec<f32>, pulled: f32, touched: f64 }

impl App {
    fn look_of(&self) -> glass::Look { glass::Look { radius: 26.0, tint: self.look.glass, strength: self.settings.glass, dark: self.look.dark, alpha: 1.0 } }

    pub fn bar(&mut self, ui: &mut Ui, all: Rect) -> Rect {
        let l = self.look; let r = Rect::from_min_max(pos2(all.left() + 12.0, all.bottom() - 92.0), all.max - vec2(12.0, 12.0)); let v = self.view.clone(); let Some(s) = v.song.clone() else { return r };
        parts::shadow(ui.painter(), r, 26.0, 34, if l.dark { 110 } else { 34 }); self.glass.pane(ui.painter(), 2, r, self.look_of());
        ui.scope_builder(egui::UiBuilder::new().max_rect(r).id_salt("bar"), |ui| {
            let ground = ui.interact(r, Id::unique("bar-ground"), Sense::click()); let mid = r.center().x; let side = ((r.width() - 520.0) / 2.0).max(220.0);
            // The song.
            let c = Rect::from_min_size(r.min + vec2(12.0, 12.0), vec2(56.0, 56.0)); let id = self.covers.get(&s, 128.0).map(|c| c.texture.id()); let x = hand(ui.interact(c, Id::unique("bar-cover"), Sense::click())); let w = warm(ui, &x); parts::shadow(ui.painter(), c, 13.0, 12, 70); parts::image(ui.painter(), id, c, 13.0, &l, fill::MUSIC_NOTE); if w > 0.0 { ui.painter().rect_filled(c, round(13.0), Color32::from_black_alpha((90.0 * w) as u8)); ui.painter().text(c.center(), Align2::CENTER_CENTER, fill::CARET_UP, look::solid(22.0), Color32::WHITE.gamma_multiply(w)); } if v.loading { parts::spinner(ui.painter(), c.center(), 11.0, Color32::WHITE, ui.input(|i| i.time)); }
            let tw = side - 126.0; line(ui.painter(), pos2(c.right() + 13.0, r.top() + 21.0), tw, &s.title, medium(14.5), l.ink);
            let about = self.sung_now().unwrap_or_else(|| s.artist.clone()); line(ui.painter(), pos2(c.right() + 13.0, r.top() + 42.0), tw, &about, regular(13.0), l.dim); let love = self.loved(&s); if button(ui, Rect::from_center_size(pos2(r.left() + side - 14.0, r.center().y), vec2(34.0, 34.0)), if love { fill::HEART } else { thin::HEART }, 19.0, &l, love, t("Любимое", "Favourite")).clicked() { self.acts.push(Act::Love(s.clone())); }
            if x.clicked() || ground.double_clicked() { self.big = true; }
            // The buttons and the time.
            self.keys_of(ui, pos2(mid, r.top() + 29.0), 1.0, &l); let half = 200.0; self.times(ui, Rect::from_center_size(pos2(mid, r.bottom() - 15.0), vec2(half * 2.0, 16.0)), &l, l.accent, "bar");
            // The right side.
            let mut at = r.right() - 30.0; let y = r.center().y; let mut b = |ui: &mut Ui, sign: &str, on: bool, tip: &str| { let k = button(ui, Rect::from_center_size(pos2(at, y), vec2(36.0, 36.0)), sign, 19.0, &l, on, tip).clicked(); at -= 38.0; k };
            if b(ui, if self.queue { fill::QUEUE } else { thin::QUEUE }, self.queue, t("Очередь (Q)", "Queue (Q)")) { self.queue = !self.queue; } if b(ui, thin::MICROPHONE_STAGE, false, t("Текст (T)", "Lyrics (T)")) { self.big = true; self.side = Side::Words; }
            let moon = Rect::from_center_size(pos2(at, y), vec2(36.0, 36.0)); at -= 38.0; self.moon(ui, moon, &l); let loud = Rect::from_center_size(pos2(at, y), vec2(36.0, 36.0)); self.loudness(ui, loud, (r.right() - side - 40.0).max(mid + half + 50.0), &l);
        }); r
    }
    fn loudness(&mut self, ui: &mut Ui, sign: Rect, least: f32, l: &Look) {
        let v = self.settings.volume; if button(ui, sign, if v <= 0.0 { thin::SPEAKER_X } else if v < 0.5 { thin::SPEAKER_LOW } else { thin::SPEAKER_HIGH }, 19.0, l, false, t("Звук (M)", "Sound (M)")).clicked() { self.mute(); }
        let b = Rect::from_min_max(pos2((sign.left() - 104.0).max(least), sign.center().y - 8.0), pos2(sign.left() - 6.0, sign.center().y + 8.0)); if b.width() < 40.0 { return; } let s = parts::slider(ui, b, Id::unique(("volume", least as i32)), v, l, l.ink.gamma_multiply(0.75), None, t("Громкость", "Volume")); let wheel = if ui.rect_contains_pointer(b.union(sign)) { ui.input(|i| i.smooth_scroll_delta().y) / 600.0 } else { 0.0 };
        if s.now.is_some() || wheel != 0.0 { self.settings.volume = (s.now.unwrap_or(v) + wheel).clamp(0.0, 1.0); self.player.set(self.settings.clone()); self.dirty |= s.done; }
    }
    /// The sleep timer.
    fn moon(&mut self, ui: &mut Ui, r: Rect, l: &Look) {
        let left = self.view.sleep; let x = button(ui, r, if left.is_some() { fill::MOON } else { thin::MOON }, 19.0, l, left.is_some(), t("Таймер сна", "Sleep timer")); if let Some((a, b)) = left { let p = ui.painter(); let n = 40; let pts: Vec<Pos2> = (0..=(n as f64 * a / b) as usize).map(|i| { let k = i as f32 / n as f32 * std::f32::consts::TAU - std::f32::consts::FRAC_PI_2; r.center() + 17.0 * vec2(k.cos(), k.sin()) }).collect(); p.add(egui::Shape::line(pts, egui::Stroke::new(2.0, l.accent))); }
        let mut want: Option<Option<f64>> = None; egui::Popup::menu(&x).show(|ui| { ui.set_min_width(200.0); ui.label(egui::RichText::new(match left { Some((a, _)) => format!("  {} {}", t("Тишина через", "Silence in"), time(a * 1000.0)), None => t("  Через сколько тишина", "  When to be silent").into() }).font(regular(12.5)).color(l.dim)); for m in [5.0, 15.0, 30.0, 45.0, 60.0, 90.0] { if ui.selectable_label(false, format!("{m:.0} {}", t("минут", "minutes"))).clicked() { want = Some(Some(m)); ui.close(); } } if let Some((a, _)) = left { ui.separator(); if ui.selectable_label(false, t("+5 минут", "+5 minutes")).clicked() { want = Some(Some(a / 60.0 + 5.0)); ui.close(); } if ui.selectable_label(false, t("Выключить", "Turn off")).clicked() { want = Some(None); ui.close(); } } }); if let Some(m) = want { self.player.sleep(m); }
    }
    fn keys_of(&mut self, ui: &mut Ui, c: Pos2, k: f32, l: &Look) {
        let q = |x: f32, s: f32| Rect::from_center_size(c + vec2(x * k, 0.0), vec2(s * k, s * k)); let s = self.settings.shuffle; if button(ui, q(-108.0, 32.0), if s { fill::SHUFFLE } else { thin::SHUFFLE }, 17.0 * k, l, s, t("Вперемешку", "Shuffle")).clicked() { self.settings.shuffle = !s; self.player.set(self.settings.clone()); self.dirty = true; }
        let solid = Look { accent: l.ink, ..*l }; if button(ui, q(-58.0, 38.0), fill::SKIP_BACK, 21.0 * k, &solid, true, t("Назад", "Back")).clicked() { self.player.back(); } if button(ui, q(58.0, 38.0), fill::SKIP_FORWARD, 21.0 * k, &solid, true, t("Вперёд", "Forward")).clicked() { self.player.forward(); }
        let r = q(0.0, 44.0); let x = hand(ui.interact(r, ui.scope_id().with("play"), Sense::click())); let w = warm(ui, &x); let press = ui.ctx().animate_bool_with_time(x.id.with("p"), x.is_pointer_button_down_on(), 0.08); let e = 22.0 * k * (1.0 + 0.05 * w - 0.07 * press); ui.painter().circle_filled(c, e, l.ink); ui.painter().text(c + vec2(if self.view.playing { 0.0 } else { 1.5 * k }, 0.0), Align2::CENTER_CENTER, if self.view.playing { fill::PAUSE } else { fill::PLAY }, look::solid(20.0 * k), if l.dark { Color32::from_rgb(20, 20, 24) } else { Color32::WHITE }); x.widget_info(|| egui::WidgetInfo::labeled(egui::Role::Button, true, if self.view.playing { t("Пауза", "Pause") } else { t("Играть", "Play") })); if x.clicked() { self.player.toggle(); }
        let m = self.settings.repeat; if button(ui, q(108.0, 32.0), if m == Repeat::One { fill::REPEAT_ONCE } else if m == Repeat::All { fill::REPEAT } else { thin::REPEAT }, 17.0 * k, l, m != Repeat::Off, t("Повтор", "Repeat")).clicked() { self.cycle(); }
    }
    /// The place in the song, and where the mix will be.
    fn times(&mut self, ui: &mut Ui, r: Rect, l: &Look, color: Color32, id: &str) {
        let v = &self.view; let ms = v.ms.max(1.0); let b = Rect::from_min_max(pos2(r.left() + 44.0, r.top()), pos2(r.right() - 44.0, r.bottom())); let mark = v.mark.filter(|_| self.settings.automix).map(|(a, z)| ((a / ms) as f32, (z / ms) as f32)); let (at, left) = (v.at, ms - v.at); let s = parts::slider(ui, b, Id::unique(("time", id)), (at / ms) as f32, l, color, mark, t("Место в песне", "Place in the song"));
        let p = ui.painter(); let shown = s.now.map_or(at, |x| x as f64 * ms); let font = regular(11.5); p.text(pos2(b.left() - 9.0, r.center().y), Align2::RIGHT_CENTER, time(shown), font.clone(), l.dim); p.text(pos2(b.right() + 9.0, r.center().y), Align2::LEFT_CENTER, format!("-{}", time(s.now.map_or(left, |x| ms * (1.0 - x as f64)))), font, l.dim);
        if let Some(h) = s.hover.filter(|_| s.now.is_none()) { let c = pos2(b.left() + h * b.width(), b.top() - 9.0); let mixed = mark.is_some_and(|m| h >= m.0 && h <= m.1); let text = if mixed { format!("AutoMix · {}", time(h as f64 * ms)) } else { time(h as f64 * ms) }; let g = p.layout_no_wrap(text, medium(11.5), l.ink); let k = Rect::from_center_size(c, g.size() + vec2(14.0, 6.0)); p.rect_filled(k, round(9.0), l.card); p.galley(k.center() - g.size() / 2.0, g, l.ink); }
        if s.done { if let Some(x) = s.now { self.player.seek(x as f64 * ms); } }
    }
    fn sung_now(&mut self) -> Option<String> { let s = self.view.song.as_ref()?; let w = self.words.get(&s.id)?.as_ref()?; let k = &w.lines[w.line_at(self.view.at)?]; (self.view.playing && !k.text.is_empty() && self.view.at < k.end + 2500.0).then(|| k.text.clone()) }

    // ---- the page of the song
    pub fn big_page(&mut self, ui: &mut Ui, all: Rect, open: f32, fade: f32) {
        let r = all.translate(vec2(0.0, all.height() * (1.0 - open))); let ctx = ui.ctx().clone(); let Some(s) = self.view.song.clone() else { return }; let c = self.tones.each_ref().map(|t| t.as_ref().map(|t| (t.id, t.small.clone())));
        egui::Area::new(Id::unique("big")).order(egui::Order::Middle).fixed_pos(r.min).constrain(false).show(&ctx, |ui| {
            ui.set_clip_rect(all); let (r2, _) = ui.allocate_exact_size(r.size(), Sense::click()); let r = r2; let l = Look { dark: true, ink: Color32::WHITE, dim: Color32::from_white_alpha(170), faint: Color32::from_white_alpha(110), line: Color32::from_white_alpha(30), fill: Color32::from_white_alpha(34), accent: Color32::WHITE, ..self.look };
            let deep = self.tones[1].as_ref().map_or(Color32::from_rgb(30, 30, 36), |t| mix(Color32::from_rgb(t.accent[0], t.accent[1], t.accent[2]), Color32::BLACK, 0.62)); ui.painter().rect_filled(r, 0.0, deep); if c[1].is_some() { self.glass.light(ui.painter(), r, c.clone(), fade, self.start.elapsed().as_secs_f32(), self.beat, 1.0, 0.62, 0.0); }
            let head = r.top() + 30.0; if button(ui, Rect::from_center_size(pos2(r.left() + 34.0, head), vec2(38.0, 38.0)), thin::CARET_DOWN, 22.0, &l, false, t("Свернуть", "Close")).clicked() { self.big = false; }
            let two = self.side != Side::None && r.width() > 820.0; let left = if two { Rect::from_min_max(r.min, pos2(r.left() + r.width() * 0.44, r.bottom())) } else { r }; let k = ui.ctx().animate_value_with_time(Id::unique("big-x"), left.center().x, 0.35); let side = (r.height() - 330.0).min(left.width() - 90.0).clamp(150.0, 520.0); let top = r.top() + ((r.height() - side - 226.0) / 2.0).max(52.0);
            let plays = ui.ctx().animate_bool_with_time(Id::unique("big-plays"), self.view.playing, 0.35); let z = 0.90 + 0.10 * plays; let c = Rect::from_center_size(pos2(k, top + side / 2.0), vec2(side * z, side * z)); parts::shadow(ui.painter(), c, 22.0, 60, 110); let id = self.covers.get(&s, 1000.0).map(|c| c.texture.id()); parts::image(ui.painter(), id, c, 22.0, &l, fill::MUSIC_NOTE); if self.view.loading { parts::spinner(ui.painter(), c.center(), 20.0, Color32::WHITE, ui.input(|i| i.time)); }
            let w = side.max(330.0).min(left.width() - 104.0); let x = k - w / 2.0; let y = top + side + 24.0; line(ui.painter(), pos2(x, y), w - 90.0, &s.title, heavy(24.0), l.ink); line(ui.painter(), pos2(x, y + 32.0), w - 90.0, &s.artist, medium(16.0), l.dim); let love = self.loved(&s); if button(ui, Rect::from_center_size(pos2(x + w - 58.0, y + 25.0), vec2(38.0, 38.0)), if love { fill::HEART } else { thin::HEART }, 21.0, &l, love, t("Любимое", "Favourite")).clicked() { self.acts.push(Act::Love(s.clone())); }
            let more = button(ui, Rect::from_center_size(pos2(x + w - 17.0, y + 25.0), vec2(38.0, 38.0)), thin::DOTS_THREE_CIRCLE, 22.0, &l, false, t("Ещё", "More")); { let me = std::cell::RefCell::new(&mut *self); egui::Popup::menu(&more).show(|ui| me.borrow_mut().items(ui, &s, None)); }
            self.times(ui, Rect::from_center_size(pos2(k, y + 74.0), vec2(w + 88.0, 18.0)), &l, Color32::WHITE, "big"); self.keys_of(ui, pos2(k, y + 124.0), 1.25, &l);
            // What is known of the sound.
            let mut about = Vec::new(); if !self.view.form.is_empty() { about.push(self.view.form.clone()); } if let Some(q) = self.view.tone { if q.bpm > 0.0 { about.push(format!("{:.0} BPM", q.bpm)); } if let Some(k) = q.key() { about.push(k); } } if self.view.mixing { about.push("AutoMix".into()); } parts::middle(ui.painter(), pos2(k, y + 164.0), w, &about.join("  ·  "), regular(12.5), l.faint);
            let mut at = r.right() - 36.0; for (q, a, b, n) in [(Side::Queue, thin::QUEUE, fill::QUEUE, t("Очередь", "Queue")), (Side::Words, thin::MICROPHONE_STAGE, fill::MICROPHONE_STAGE, t("Текст", "Lyrics"))] { let on = self.side == q; if button(ui, Rect::from_center_size(pos2(at, head), vec2(38.0, 38.0)), if on { b } else { a }, 21.0, &l, on, n).clicked() { self.side = if on { Side::None } else { q }; } at -= 42.0; } let m = Rect::from_center_size(pos2(at, head), vec2(38.0, 38.0)); self.moon(ui, m, &l); at -= 42.0; let v = Rect::from_center_size(pos2(at, head), vec2(38.0, 38.0)); self.loudness(ui, v, r.right() - 330.0, &l);
            if two { let q = Rect::from_min_max(pos2(left.right() + 10.0, r.top() + 60.0), r.max - vec2(40.0, 20.0)); match self.side { Side::Words => self.lines(ui, q, &l), Side::Queue => { ui.scope_builder(egui::UiBuilder::new().max_rect(q).id_salt("big-queue"), |ui| self.queue_list(ui, q, &l)); } Side::None => {} } }
        });
    }

    fn lines(&mut self, ui: &mut Ui, r: Rect, l: &Look) {
        let ctx = ui.ctx().clone(); let now = ui.input(|i| i.time); let dt = ui.input(|i| i.stable_dt).min(0.05);
        let Some(got) = self.words_of(&ctx) else { parts::spinner(ui.painter(), r.center(), 14.0, l.dim, now); return }; let Some(words) = got.filter(|w| !w.lines.is_empty()) else { let p = ui.painter(); p.text(r.center() - vec2(0.0, 30.0), Align2::CENTER_CENTER, fill::MICROPHONE_STAGE, look::solid(48.0), l.faint); parts::middle(p, r.center() + vec2(0.0, 14.0), r.width(), t("Текста пока нет", "No lyrics yet"), heavy(20.0), l.ink); return };
        let size = (r.width() / 17.5).clamp(22.0, 34.0); let p = ui.painter_at(r.expand2(vec2(14.0, 0.0))); let timed = words.timed(); let at = self.view.at; let here = words.line_at(at);
        if !timed { egui::ScrollArea::vertical().id_salt("plain").auto_shrink([false, false]).show(&mut ui.new_child(egui::UiBuilder::new().max_rect(r)), |ui| { ui.add_space(20.0); for k in &words.lines { ui.label(egui::RichText::new(&k.text).font(heavy(size * 0.78)).color(l.ink.gamma_multiply(0.9))); ui.add_space(6.0); } ui.add_space(60.0); }); return; }
        let gap = size * 0.72; let all: Vec<Arc<Galley>> = words.lines.iter().map(|k| layout(&p, if k.text.is_empty() { "• • •" } else { &k.text }, size, r.width() - 20.0)).collect(); let n = all.len(); let s = &mut self.sung;
        // Every line has a spring of its own, and the lower ones follow a little later.
        let anew = s.at.len() != n || s.width != r.width(); let mut tops = Vec::with_capacity(n); let mut y = 0.0; for g in &all { tops.push(y); y += g.size().y + gap; } let on = here.unwrap_or(0); let goal = r.top() + r.height() * 0.30;
        let wheel = if ui.rect_contains_pointer(r) { ui.input(|i| i.smooth_scroll_delta().y) } else { 0.0 }; if wheel != 0.0 { s.pulled += wheel; s.touched = now; } else if now - s.touched > 2.5 { s.pulled *= (-6.0 * dt).exp(); if s.pulled.abs() < 0.5 { s.pulled = 0.0; } }
        if anew { s.at = tops.iter().map(|t| goal + t - tops[on]).collect(); s.speed = vec![0.0; n]; s.light = vec![0.0; n]; s.width = r.width(); s.tall = all.iter().map(|g| g.size().y).collect(); }
        for i in 0..n { let want = goal + tops[i] - tops[on]; let far = (i as f32 - on as f32).clamp(-2.0, 9.0); let k = 120.0 / (1.0 + 0.10 * far.max(0.0)); let c = 2.0 * k.sqrt() * 0.92; for _ in 0..2 { let h = dt / 2.0; let a = (want - s.at[i]) * k - s.speed[i] * c; s.speed[i] += a * h; s.at[i] += s.speed[i] * h; } let lit = if Some(i) == here { 1.0 } else { 0.0 }; s.light[i] += (lit - s.light[i]) * (1.0 - (-9.0 * dt).exp()); }
        let mut chosen = None;
        for (i, g) in all.iter().enumerate() {
            let y = s.at[i] + s.pulled; let h = g.size().y; if y > r.bottom() || y + h < r.top() { continue; } let q = &words.lines[i]; let b = Rect::from_min_size(pos2(r.left() + 6.0, y), vec2(r.width() - 12.0, h)); let x = ui.interact(b.expand2(vec2(10.0, gap * 0.4)).intersect(r), Id::unique(("line", i)), Sense::click()); let w = warm(ui, &x); if x.hovered() { ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand); } if w > 0.0 { p.rect_filled(b.expand2(vec2(10.0, gap * 0.36)), round(14.0), Color32::from_white_alpha((16.0 * w) as u8)); } if x.clicked() { chosen = Some(q.at); }
            // The edges fade out.
            let edge = (((y + h / 2.0) - r.top()) / 60.0).clamp(0.0, 1.0) * ((r.bottom() - (y + h / 2.0)) / 110.0).clamp(0.0, 1.0); let lit = s.light[i]; let far = (i as f32 - on as f32).abs(); let dim = (0.46 - far * 0.045).max(0.17) + if s.pulled != 0.0 { 0.14 } else { 0.0 };
            if q.text.is_empty() { if Some(i) == here { let t = ((at - q.at) / (q.end - q.at).max(1.0)) as f32; for d in 0..3 { let a = ((t * 3.0 - d as f32).clamp(0.0, 1.0) * 0.8 + 0.2) * edge; let beat = 1.0 + 0.12 * (now as f32 * 3.0).sin(); p.circle_filled(b.left_center() + vec2(9.0 + d as f32 * size * 0.62, 0.0), size * 0.17 * beat, l.ink.gamma_multiply(a)); } } continue; }
            let paint = |g: Arc<Galley>, a: f32| { p.add(epaint::TextShape::new(b.min, g, l.ink).with_opacity_factor(a)); }; if lit < 0.02 { paint(g.clone(), dim * edge); continue; }
            // The line which is sung fills with light from the left, as far as it has got.
            let filled = fill_with(g, q, at, dim + (0.40 - dim).max(0.0) * lit, lit); paint(Arc::new(filled), edge);
        }
        if let Some(t) = chosen { self.player.seek(t); self.sung.pulled = 0.0; } let from = t("Текст:", "Lyrics:"); if self.view.at < 5000.0 && !words.from.is_empty() { p.text(r.right_bottom() - vec2(0.0, 4.0), Align2::RIGHT_BOTTOM, format!("{from} {}", words.from), regular(11.0), l.faint); }
    }

    // ---- the queue
    pub fn queue_panel(&mut self, ui: &mut Ui, all: Rect, open: f32) {
        let l = self.look; let low = if self.view.song.is_some() { 104.0 } else { 12.0 }; let r = Rect::from_min_max(pos2(all.right() - 372.0, all.top() + 12.0), pos2(all.right() - 12.0, all.bottom() - low)).translate(vec2((1.0 - open) * 400.0, 0.0));
        egui::Area::new(Id::unique("queue-area")).order(egui::Order::Middle).fixed_pos(r.min).constrain(false).show(ui.ctx(), |ui| { let (r, _) = ui.allocate_exact_size(r.size(), Sense::click()); parts::shadow(ui.painter(), r, 24.0, 40, if l.dark { 120 } else { 40 }); self.glass.pane(ui.painter(), 3, r, glass::Look { radius: 24.0, tint: l.glass.gamma_multiply(1.0), strength: self.settings.glass, dark: l.dark, alpha: 1.0 }); let q = r.shrink2(vec2(14.0, 14.0)); ui.scope_builder(egui::UiBuilder::new().max_rect(q), |ui| self.queue_list(ui, q, &l)); });
    }
    fn queue_list(&mut self, ui: &mut Ui, r: Rect, l: &Look) {
        ui.set_clip_rect(r.expand(6.0)); let (all, at) = self.player.queue(); let from = at.map_or(0, |a| a + 1).min(all.len()); let next = &all[from..]; let (h, _) = ui.allocate_exact_size(vec2(r.width(), 34.0), Sense::hover()); ui.painter().text(h.left_center() + vec2(6.0, 0.0), Align2::LEFT_CENTER, t("Далее", "Up next"), heavy(20.0), l.ink); if !next.is_empty() && button(ui, Rect::from_center_size(h.right_center() - vec2(20.0, 0.0), vec2(32.0, 32.0)), thin::TRASH, 17.0, l, false, t("Очистить", "Clear")).clicked() { self.player.clear_rest(); }
        if next.is_empty() { ui.add_space(30.0); let (q, _) = ui.allocate_exact_size(vec2(r.width(), 60.0), Sense::hover()); parts::middle(ui.painter(), q.min + vec2(q.width() / 2.0, 0.0), q.width(), if self.settings.goes_on { t("Дальше пойдёт похожее", "Something similar comes next") } else { t("Это последняя песня", "This is the last song") }, regular(14.0), l.dim); return; }
        let k = Id::unique("drag"); let mut held: Option<u64> = ui.data(|d| d.get_temp(k)); let row = 54.0; let mut drop = None;
        egui::ScrollArea::vertical().id_salt("queue-list").auto_shrink([false, false]).max_height(r.height() - 44.0).show(ui, |ui| {
            let (a, _) = ui.allocate_exact_size(vec2(r.width(), next.len() as f32 * row + 10.0), Sense::hover()); let mouse = ui.input(|i| i.pointer.latest_pos()).unwrap_or_default(); let seen = ui.clip_rect(); let over = (((mouse.y - a.top()) / row).floor().max(0.0) as usize).min(next.len().saturating_sub(1));
            for (i, e) in next.iter().enumerate() { ui.push_id(e.key, |ui| {
                let q = Rect::from_min_size(pos2(a.left(), a.top() + i as f32 * row), vec2(r.width() - 4.0, row - 2.0)); if (q.bottom() < seen.top() || q.top() > seen.bottom()) && held != Some(e.key) { return; } let x = ui.interact(q, Id::unique(("entry", e.key)), Sense::click_and_drag()); let mine = held == Some(e.key); if x.drag_started() { held = Some(e.key); } let q = if mine { q.translate(vec2(0.0, mouse.y - q.center().y)) } else { q }; let w = warm(ui, &x); let p = ui.painter().clone(); if mine { parts::shadow(&p, q, 12.0, 20, 70); p.rect_filled(q, round(12.0), l.card); } else if held.is_some() && over == i { p.rect_filled(Rect::from_min_size(q.min, vec2(q.width(), 2.0)), 1.0, l.accent); } else if w > 0.0 { p.rect_filled(q, round(12.0), l.fill.gamma_multiply(w)); }
                let c = Rect::from_min_size(pos2(q.left() + 6.0, q.center().y - 20.0), vec2(40.0, 40.0)); let id = self.covers.get(&e.song, 96.0).map(|c| c.texture.id()); parts::image(&p, id, c, 8.0, l, fill::MUSIC_NOTE); line(&p, pos2(c.right() + 11.0, q.top() + 9.0), q.width() - 100.0, &e.song.title, medium(13.5), l.ink); line(&p, pos2(c.right() + 11.0, q.top() + 28.0), q.width() - 100.0, &e.song.artist, regular(12.0), l.dim);
                if w > 0.4 && !mine { if button(ui, Rect::from_center_size(q.right_center() - vec2(20.0, 0.0), vec2(28.0, 28.0)), thin::X, 14.0, l, false, t("Убрать", "Remove")).clicked() { self.player.remove(e.key); } } if x.drag_stopped() && mine { drop = Some((e.key, over)); held = None; } if x.clicked() { self.player.jump(e.key); }
            }); } ui.add_space(20.0);
        });
        if ui.input(|i| !i.pointer.any_down()) { held = None; } ui.data_mut(|d| match held { Some(h) => { d.insert_temp(k, h); } None => { d.remove::<u64>(k); } }); if let Some((e, to)) = drop { self.player.shift(e, to); }
    }
}
fn layout(p: &egui::Painter, s: &str, size: f32, w: f32) -> Arc<Galley> { let mut j = egui::text::LayoutJob::simple(s.to_owned(), heavy(size), Color32::WHITE, w); j.break_on_newline = false; p.layout_job(j) }

/// Colours the letters one after the other: what was sung is bright, what comes is dim, and between them the light runs out softly.
fn fill_with(g: &Arc<Galley>, l: &crate::lyrics::Line, at: f64, dim: f32, lit: f32) -> Galley {
    let n: usize = g.rows.iter().map(|r| r.row.glyphs.len()).sum(); let mut out = (**g).clone(); if n == 0 { return out; }
    // How many letters are sung, by the words when their times are known.
    let sung = if l.words.len() > 1 { let mut k = 0.0; let total: usize = l.words.iter().map(|w| w.text.chars().count()).sum(); for w in &l.words { let c = w.text.chars().count() as f64; k += c * ((at - w.at) / (w.end - w.at).max(1.0)).clamp(0.0, 1.0); } k / total.max(1) as f64 * n as f64 } else { ((at - l.at) / ((l.end - l.at).clamp(400.0, 9000.0) * 0.86)).clamp(0.0, 1.0) * n as f64 };
    let mut before = 0usize;
    for r in &mut out.rows {
        let count = r.row.glyphs.len(); if count == 0 { continue; } let (a, b) = (r.row.glyphs[0].pos.x, r.row.glyphs[count - 1].pos.x + r.row.glyphs[count - 1].advance_width); let in_row = (sung - before as f64).clamp(-1.0, count as f64 + 1.0);
        // From letters to a place on the line.
        let x = if in_row <= 0.0 { a + in_row as f32 * 20.0 } else if in_row as usize >= count { b + 40.0 } else { let k = in_row as usize; let q = &r.row.glyphs[k]; q.pos.x + q.advance_width * (in_row - k as f64) as f32 }; let soft = 34.0f32; let row = Arc::make_mut(&mut r.row); for v in &mut row.visuals.mesh.vertices { let t = ((x + soft * 0.5 - v.pos.x) / soft).clamp(0.0, 1.0); let t = t * t * (3.0 - 2.0 * t); v.color = v.color.gamma_multiply(dim + (1.0 - dim) * t * lit); } before += count;
    }
    out
}
