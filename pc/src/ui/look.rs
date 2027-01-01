//! Colours, letters and words.
use eframe::egui::{self, Color32, FontData, FontDefinitions, FontFamily, FontId};
use std::sync::{atomic::{AtomicBool, Ordering}, Arc};

#[derive(Clone, Copy, PartialEq)] pub struct Look { pub dark: bool, pub ground: Color32, pub card: Color32, pub glass: Color32, pub ink: Color32, pub dim: Color32, pub faint: Color32, pub line: Color32, pub fill: Color32, pub accent: Color32 }
impl Look {
    pub fn new(dark: bool, accent: Color32, clear: f32) -> Look {
        let a = (225.0 - clear * 130.0) as u8;
        if dark { Look { dark, ground: Color32::from_rgb(13, 13, 15), card: Color32::from_rgb(28, 28, 31), glass: Color32::from_rgba_unmultiplied(34, 34, 40, a), ink: Color32::from_rgb(246, 246, 248), dim: Color32::from_rgb(160, 160, 168), faint: Color32::from_rgb(104, 104, 112), line: Color32::from_white_alpha(20), fill: Color32::from_white_alpha(20), accent } }
        else { Look { dark, ground: Color32::from_rgb(250, 250, 252), card: Color32::from_rgb(255, 255, 255), glass: Color32::from_rgba_unmultiplied(255, 255, 255, a), ink: Color32::from_rgb(22, 22, 26), dim: Color32::from_rgb(104, 104, 112), faint: Color32::from_rgb(156, 156, 164), line: Color32::from_black_alpha(18), fill: Color32::from_black_alpha(14), accent } }
    }
}
/// An accent which can be read on the ground: not too dark on dark, not too light on light.
pub fn readable(c: [u8; 3], dark: bool) -> Color32 {
    let mut h = egui::ecolor::Hsva::from_srgb(c); if h.s < 0.12 { return if dark { Color32::from_rgb(230, 230, 236) } else { Color32::from_rgb(60, 60, 68) }; }
    h.s = h.s.clamp(0.5, 0.86); h.v = if dark { h.v.max(0.93) } else { h.v.clamp(0.45, 0.74) }; h.into()
}
/// What can be read on [c].
pub fn on(c: Color32) -> Color32 { if 0.30 * c.r() as f32 + 0.59 * c.g() as f32 + 0.11 * c.b() as f32 > 165.0 { Color32::from_rgb(24, 24, 28) } else { Color32::WHITE } }
pub fn mix(a: Color32, b: Color32, t: f32) -> Color32 { let f = |x: u8, y: u8| (x as f32 + (y as f32 - x as f32) * t.clamp(0.0, 1.0)).round() as u8; Color32::from_rgba_premultiplied(f(a.r(), b.r()), f(a.g(), b.g()), f(a.b(), b.b()), f(a.a(), b.a())) }

pub fn regular(s: f32) -> FontId { FontId::new(s, FontFamily::Proportional) }
pub fn medium(s: f32) -> FontId { FontId::new(s, FontFamily::Name("medium".into())) }
pub fn heavy(s: f32) -> FontId { FontId::new(s, FontFamily::Name("heavy".into())) }
pub fn icon(s: f32) -> FontId { FontId::new(s, FontFamily::Name("icon".into())) }
pub fn solid(s: f32) -> FontId { FontId::new(s, FontFamily::Name("solid".into())) }

pub fn letters(ctx: &egui::Context) {
    let mut f = FontDefinitions::empty();
    let all: [(&str, &'static [u8]); 5] = [("regular", include_bytes!("../../assets/inter-regular.ttf")), ("medium", include_bytes!("../../assets/inter-medium.ttf")), ("heavy", include_bytes!("../../assets/inter-heavy.ttf")), ("icon", egui_phosphor::Variant::Regular.font_bytes()), ("solid", egui_phosphor::Variant::Fill.font_bytes())];
    for (n, b) in all { f.font_data.insert(n.into(), Arc::new(FontData::from_static(b))); f.families.insert(FontFamily::Name(n.into()), vec![n.into(), "regular".into()]); }
    f.families.insert(FontFamily::Proportional, vec!["regular".into(), "icon".into()]); f.families.insert(FontFamily::Monospace, vec!["regular".into()]); ctx.set_fonts(f);
}
pub fn dress(ctx: &egui::Context, l: &Look) {
    ctx.set_theme(if l.dark { egui::Theme::Dark } else { egui::Theme::Light });
    ctx.global_style_mut(|s| {
        let v = &mut s.visuals; *v = if l.dark { egui::Visuals::dark() } else { egui::Visuals::light() }; v.override_text_color = Some(l.ink); v.panel_fill = l.ground; v.window_fill = l.card; v.window_stroke = egui::Stroke::new(1.0, l.line); v.window_corner_radius = 16.into(); v.menu_corner_radius = 14.into(); v.extreme_bg_color = l.card; v.selection.bg_fill = l.accent.gamma_multiply(0.35); v.selection.stroke = egui::Stroke::new(1.0, l.accent); v.hyperlink_color = l.accent;
        v.popup_shadow = egui::Shadow { offset: [0, 10], blur: 30, spread: 0, color: Color32::from_black_alpha(if l.dark { 120 } else { 40 }) }; v.window_shadow = v.popup_shadow;
        for w in [&mut v.widgets.inactive, &mut v.widgets.hovered, &mut v.widgets.active, &mut v.widgets.open] { w.corner_radius = 9.into(); w.bg_stroke = egui::Stroke::NONE; w.expansion = 0.0; w.fg_stroke.color = l.ink; } v.widgets.inactive.weak_bg_fill = Color32::TRANSPARENT; v.widgets.inactive.bg_fill = l.fill; v.widgets.hovered.weak_bg_fill = l.fill; v.widgets.hovered.bg_fill = l.fill; v.widgets.active.weak_bg_fill = l.fill; v.widgets.active.bg_fill = l.fill; v.widgets.open.weak_bg_fill = l.fill; v.widgets.noninteractive.bg_stroke = egui::Stroke::new(1.0, l.line);
        s.spacing.item_spacing = egui::vec2(8.0, 6.0); s.spacing.button_padding = egui::vec2(12.0, 7.0); s.spacing.menu_margin = egui::Margin::same(7); s.spacing.scroll = egui::style::ScrollStyle { bar_width: 7.0, floating_width: 3.0, floating_allocated_width: 0.0, ..egui::style::ScrollStyle::floating() };
        for (k, f) in s.text_styles.iter_mut() { *f = match k { egui::TextStyle::Heading => heavy(26.0), egui::TextStyle::Small => regular(11.5), _ => regular(14.0) }; } s.interaction.selectable_labels = false; s.interaction.tooltip_delay = 0.6;
    });
}

static ENGLISH: AtomicBool = AtomicBool::new(false);
pub fn language(l: &str) { ENGLISH.store(l == "en", Ordering::Relaxed); }
pub fn english() -> bool { ENGLISH.load(Ordering::Relaxed) }
/// Says it in Russian or in English.
pub fn t(ru: &'static str, en: &'static str) -> &'static str { if english() { en } else { ru } }
pub fn count(n: usize) -> String { if english() { format!("{n} song{}", if n == 1 { "" } else { "s" }) } else { let (a, b) = (n % 10, n % 100); format!("{n} {}", if a == 1 && b != 11 { "песня" } else if (2..=4).contains(&a) && !(12..=14).contains(&b) { "песни" } else { "песен" }) } }
pub fn span(ms: f64) -> String { let m = (ms / 60000.0).round() as u64; if m < 60 { format!("{m} {}", t("мин", "min")) } else { format!("{} {} {} {}", m / 60, t("ч", "h"), m % 60, t("мин", "min")) } }
/// Of the system, when it says one.
pub fn usual() -> &'static str { let l = std::env::var("LC_ALL").or_else(|_| std::env::var("LANG")).unwrap_or_default().to_lowercase(); if l.starts_with("en") && !cfg!(windows) { "en" } else { "ru" } }
#[cfg(test)] mod tests { use super::*; #[test] fn numbers_and_words() { language("ru"); assert_eq!([1, 2, 5, 11, 21, 112].map(count), ["1 песня", "2 песни", "5 песен", "11 песен", "21 песня", "112 песен"]); assert_eq!(span(3_900_000.0), "1 ч 5 мин"); } }
