//! Buttons, sliders, rows and cards, painted by hand so that they look like nothing but AkeHook.
use super::look::{self, heavy, icon, medium, mix, regular, solid, Look};
use eframe::egui::{self, epaint, pos2, vec2, Align2, Color32, CornerRadius, FontId, Id, Painter, Pos2, Rect, Response, Sense, Shape, Stroke, StrokeKind, TextureId, Ui};
use std::sync::Arc;

pub fn round(r: f32) -> CornerRadius { CornerRadius::same(r.clamp(0.0, 255.0) as u8) }
pub fn hand(r: Response) -> Response { r.on_hover_cursor(egui::CursorIcon::PointingHand) }
/// 0 to 1, how much something is under the pointer.
pub fn warm(ui: &Ui, r: &Response) -> f32 { ui.ctx().animate_bool_with_time(r.id.with("warm"), r.hovered() || r.has_focus(), 0.12) }
/// One line which ends in dots where there is no more room. Returns its width.
pub fn line(p: &Painter, at: Pos2, width: f32, text: &str, font: FontId, color: Color32) -> f32 { let g = clip(p, text, font, color, width); let w = g.size().x; p.galley(at, g, color); w }
pub fn clip(p: &Painter, text: &str, font: FontId, color: Color32, width: f32) -> Arc<egui::Galley> { let mut j = egui::text::LayoutJob::simple_singleline(text.replace('\n', " "), font, color); j.wrap = egui::text::TextWrapping { max_width: width.max(1.0), max_rows: 1, break_anywhere: true, overflow_character: Some('…') }; p.layout_job(j) }
pub fn middle(p: &Painter, at: Pos2, width: f32, text: &str, font: FontId, color: Color32) { let g = clip(p, text, font, color, width); p.galley(at - vec2(g.size().x / 2.0, 0.0), g, color); }

pub fn image(p: &Painter, t: Option<TextureId>, r: Rect, radius: f32, l: &Look, sign: &str) {
    match t { Some(t) => { p.add(epaint::RectShape::filled(r, round(radius), Color32::WHITE).with_texture(t, Rect::from_min_max(pos2(0.0, 0.0), pos2(1.0, 1.0)))); }
        None => { p.rect_filled(r, round(radius), if l.dark { Color32::from_rgb(44, 44, 50) } else { Color32::from_rgb(232, 232, 238) }); p.text(r.center(), Align2::CENTER_CENTER, sign, solid(r.width() * 0.34), l.faint); } }
    p.rect_stroke(r, round(radius), Stroke::new(1.0, if l.dark { Color32::from_white_alpha(12) } else { Color32::from_black_alpha(12) }), StrokeKind::Inside);
}
pub fn shadow(p: &Painter, r: Rect, radius: f32, blur: u8, alpha: u8) { p.add(egui::Shadow { offset: [0, (blur / 3) as i8], blur, spread: 0, color: Color32::from_black_alpha(alpha) }.as_shape(r, round(radius))); }

/// A round button with a sign on it.
pub fn button(ui: &mut Ui, at: Rect, sign: &str, size: f32, l: &Look, on: bool, tip: &str) -> Response {
    let r = hand(ui.interact(at, ui.scope_id().with(("button", tip, at.left() as i32)), Sense::click())); let w = warm(ui, &r); let press = ui.ctx().animate_bool_with_time(r.id.with("press"), r.is_pointer_button_down_on(), 0.08); let p = ui.painter();
    if w > 0.0 { p.circle_filled(at.center(), at.width() / 2.0, l.fill.gamma_multiply(w)); }
    p.text(at.center(), Align2::CENTER_CENTER, sign, if on { solid(size * (1.0 - 0.1 * press)) } else { icon(size * (1.0 - 0.1 * press)) }, if on { l.accent } else { mix(l.dim, l.ink, w) });
    r.widget_info(|| egui::WidgetInfo::selected(egui::Role::Button, true, on, tip)); if tip.is_empty() { r } else { r.on_hover_text(tip) }
}
/// A capsule with a word on it. @param full in the colour of the accent.
pub fn capsule(ui: &mut Ui, sign: &str, name: &str, full: bool, l: &Look) -> Response {
    let g = ui.painter().layout_no_wrap(name.to_owned(), medium(14.0), Color32::WHITE); let s = if sign.is_empty() { 0.0 } else { 24.0 }; let (rect, r) = ui.allocate_exact_size(vec2(g.size().x + s + 34.0, 38.0), Sense::click()); let r = hand(r); let w = warm(ui, &r); let p = ui.painter();
    let ink = if full { look::on(l.accent) } else { l.accent }; p.rect_filled(rect, round(19.0), if full { mix(l.accent, Color32::WHITE, 0.10 * w) } else { mix(l.accent.gamma_multiply(0.13), l.accent.gamma_multiply(0.24), w) });
    if !sign.is_empty() { p.text(pos2(rect.left() + 25.0, rect.center().y), Align2::CENTER_CENTER, sign, if full { solid(16.0) } else { icon(17.0) }, ink); } p.galley_with_override_text_color(pos2(rect.left() + 17.0 + s, rect.center().y - g.size().y / 2.0), g, ink);
    r.widget_info(|| egui::WidgetInfo::labeled(egui::Role::Button, true, name)); r
}
pub fn switch(ui: &mut Ui, on: &mut bool, l: &Look, name: &str) -> bool {
    let (rect, mut r) = ui.allocate_exact_size(vec2(50.0, 30.0), Sense::click()); if r.clicked() { *on = !*on; r.mark_changed(); } let r = hand(r); let t = ui.ctx().animate_bool_with_time(r.id, *on, 0.18); let t = t * t * (3.0 - 2.0 * t); let p = ui.painter();
    p.rect_filled(rect, round(15.0), mix(if l.dark { Color32::from_rgb(58, 58, 64) } else { Color32::from_rgb(220, 220, 226) }, Color32::from_rgb(52, 199, 89), t)); let k = Rect::from_center_size(pos2(egui::lerp(rect.left() + 15.0..=rect.right() - 15.0, t), rect.center().y), vec2(26.0, 26.0)); shadow(p, k, 13.0, 6, 60); p.rect_filled(k, round(13.0), Color32::WHITE);
    r.widget_info(|| egui::WidgetInfo::selected(egui::Role::CheckBox, true, *on, name)); r.changed()
}
/// A bar which grows under the pointer. Gives the new value while it is held, and whether it was let go.
pub struct Slide { pub now: Option<f32>, pub done: bool, pub hover: Option<f32> }
pub fn slider(ui: &mut Ui, rect: Rect, id: Id, value: f32, l: &Look, color: Color32, mark: Option<(f32, f32)>, name: &str) -> Slide {
    let r = hand(ui.interact(rect.expand2(vec2(0.0, 8.0)), id, Sense::click_and_drag())); let held = r.dragged() || r.is_pointer_button_down_on(); let at = r.interact_pointer_pos().or(if r.drag_stopped() { ui.input(|i| i.pointer.latest_pos()) } else { None }).map(|q| ((q.x - rect.left()) / rect.width()).clamp(0.0, 1.0));
    let keep: Option<f32> = ui.data(|d| d.get_temp(id)); let now = if held { at } else { None }; if let Some(v) = now { ui.data_mut(|d| d.insert_temp(id, v)); } let done = r.drag_stopped() || r.clicked(); if !held { ui.data_mut(|d| d.remove::<f32>(id)); }
    let v = now.unwrap_or(value).clamp(0.0, 1.0); let w = ui.ctx().animate_bool_with_time(id.with("w"), r.hovered() || held, 0.15); let h = 4.0 + 3.0 * w; let b = Rect::from_center_size(rect.center(), vec2(rect.width(), h)); let p = ui.painter();
    p.rect_filled(b, round(h / 2.0), l.fill.gamma_multiply(1.6)); if let Some((x, y)) = mark { let m = Rect::from_x_y_ranges(b.left() + b.width() * x..=b.left() + b.width() * y.min(1.0), b.y_range()); p.rect_filled(m, round(h / 2.0), color.gamma_multiply(0.45)); }
    if v > 0.0 { p.rect_filled(Rect::from_min_max(b.min, pos2(b.left() + (b.width() * v).max(h), b.bottom())), round(h / 2.0), color); } if w > 0.01 { let c = pos2(b.left() + b.width() * v, b.center().y); p.circle(c, 7.0 * w, Color32::WHITE, Stroke::new(0.5, Color32::from_black_alpha(40))); }
    r.widget_info(|| egui::WidgetInfo::slider(true, v as f64, name)); Slide { now: now.or(if done { at.or(keep) } else { None }), done, hover: r.hover_pos().map(|q| ((q.x - rect.left()) / rect.width()).clamp(0.0, 1.0)) }
}
/// A field to type into, as a capsule.
pub fn field(ui: &mut Ui, text: &mut String, hint: &str, sign: &str, width: f32, l: &Look, id: Id) -> Response {
    let (rect, _) = ui.allocate_exact_size(vec2(width, 44.0), Sense::hover()); let on = ui.memory(|m| m.has_focus(id)); ui.painter().rect(rect, round(22.0), l.fill, Stroke::new(1.5, if on { l.accent.gamma_multiply(0.8) } else { Color32::TRANSPARENT }), StrokeKind::Inside); ui.painter().text(pos2(rect.left() + 24.0, rect.center().y), Align2::CENTER_CENTER, sign, icon(18.0), if on { l.accent } else { l.dim });
    let ui = &mut ui.new_child(egui::UiBuilder::new().max_rect(rect).id_salt(id)); let r = ui.put(Rect::from_min_max(rect.min + vec2(44.0, 4.0), rect.max - vec2(40.0, 4.0)), egui::TextEdit::singleline(text).id(id).hint_text(egui::RichText::new(hint).color(l.faint)).font(regular(15.0)).frame(egui::Frame::NONE).align(egui::Align2::LEFT_CENTER).desired_width(f32::INFINITY));
    if !text.is_empty() && button(ui, Rect::from_center_size(pos2(rect.right() - 24.0, rect.center().y), vec2(28.0, 28.0)), egui_phosphor::regular::X, 14.0, l, false, look::t("Очистить", "Clear")).clicked() { text.clear(); ui.memory_mut(|m| m.request_focus(id)); } r
}
pub fn title(ui: &mut Ui, text: &str, l: &Look) { ui.add_space(4.0); let g = clip(ui.painter(), text, heavy(32.0), l.ink, ui.available_width()); let (r, _) = ui.allocate_exact_size(vec2(ui.available_width(), 46.0), Sense::hover()); ui.painter().galley(r.min, g, l.ink); }
pub fn heading(ui: &mut Ui, text: &str, l: &Look) { ui.add_space(16.0); let (r, _) = ui.allocate_exact_size(vec2(ui.available_width(), 32.0), Sense::hover()); line(ui.painter(), r.min, r.width(), text, heavy(20.0), l.ink); }
pub fn empty(ui: &mut Ui, sign: &str, name: &str, text: &str, l: &Look) { ui.add_space(70.0); let (r, _) = ui.allocate_exact_size(vec2(ui.available_width(), 150.0), Sense::hover()); let p = ui.painter(); p.text(pos2(r.center().x, r.top() + 34.0), Align2::CENTER_CENTER, sign, solid(54.0), l.faint.gamma_multiply(0.6)); middle(p, pos2(r.center().x, r.top() + 78.0), r.width(), name, heavy(19.0), l.ink); middle(p, pos2(r.center().x, r.top() + 108.0), r.width(), text, regular(14.0), l.dim); }
pub fn spinner(p: &Painter, c: Pos2, r: f32, color: Color32, time: f64) { let turn = (time * 10.0) as usize % 8; for i in 0..8 { let a = i as f32 / 8.0 * std::f32::consts::TAU - std::f32::consts::FRAC_PI_2; let d = vec2(a.cos(), a.sin()); let k = ((i + 8 - turn) % 8) as f32 / 7.0; p.line_segment([c + d * r * 0.5, c + d * r], Stroke::new(r * 0.2, color.gamma_multiply(0.15 + 0.75 * k))); } }
/// The little bars of a song which plays.
pub fn beating(p: &Painter, c: Pos2, color: Color32, bars: &[f32], plays: bool) { for i in 0..4 { let v = if plays { bars.get(2 + i * 5).copied().unwrap_or(0.0) } else { 0.1 }; let h = 3.0 + v * 13.0; p.rect_filled(Rect::from_center_size(pos2(c.x - 6.75 + i as f32 * 4.5, c.y), vec2(3.0, h)), round(1.5), color); } }
pub fn gradient(p: &Painter, r: Rect, radius: f32, a: Color32, b: Color32) { let mut m = egui::Mesh::default(); let n = 10; let mut pts = Vec::new(); for (cx, cy, from) in [(r.right() - radius, r.top() + radius, -90f32), (r.right() - radius, r.bottom() - radius, 0.0), (r.left() + radius, r.bottom() - radius, 90.0), (r.left() + radius, r.top() + radius, 180.0)] { for i in 0..=n { let t = (from + 90.0 * i as f32 / n as f32).to_radians(); pts.push(pos2(cx + radius * t.cos(), cy + radius * t.sin())); } } let c = |q: Pos2| mix(a, b, ((q.x - r.left()) / r.width() * 0.75 + (q.y - r.top()) / r.height() * 0.25).clamp(0.0, 1.0)); m.colored_vertex(r.center(), c(r.center())); for q in &pts { m.colored_vertex(*q, c(*q)); } let k = pts.len() as u32; for i in 0..k { m.add_triangle(0, 1 + i, 1 + (i + 1) % k); } p.add(Shape::mesh(m)); }
