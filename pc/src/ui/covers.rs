//! Pictures are loaded by threads of their own and kept as long as they are looked at.
use super::glass::Small;
use crate::{library, net, song::{hash, Place, Song}, store};
use eframe::egui::{self, ColorImage, TextureHandle, TextureOptions};
use std::{collections::HashMap, sync::{mpsc, Arc, Condvar, Mutex}};

pub struct Cover { pub texture: TextureHandle }
/// What the colours of a cover say.
#[derive(Clone)] pub struct Tones { pub accent: [u8; 3], pub small: Small, pub id: u64 }
struct Wish { key: String, song: Song, size: u32 }
struct Done { key: String, size: u32, image: Option<ColorImage>, tones: Option<Tones> }
#[derive(Default)] struct Desk { wishes: Mutex<Vec<Wish>>, bell: Condvar }
pub struct Covers { all: HashMap<(String, u32), (Option<Cover>, u64)>, tones: HashMap<String, Option<Tones>>, desk: Arc<Desk>, done: mpsc::Receiver<Done>, frame: u64 }

/// Songs of one album in one folder share a picture.
pub fn key(s: &Song) -> String { match (&s.cover, &s.place) { (Some(u), _) => u.clone(), (None, Place::File(p)) if !s.album.is_empty() => format!("{}/{}", p.parent().unwrap_or(p).display(), s.album), _ => s.id.clone() } }

fn bytes(s: &Song) -> Option<Vec<u8>> {
    let u = match (&s.cover, &s.place) { (Some(u), _) => u, (None, Place::File(p)) => return library::cover(p), _ => return None };
    let f = store::cached("covers", u); if let Ok(b) = std::fs::read(&f) { return Some(b); }
    let b = net::bytes(u, &[]).ok()?; let _ = std::fs::write(&f, &b); Some(b)
}
fn load(w: &Wish) -> Done {
    let made = bytes(&w.song).and_then(|b| image::load_from_memory(&b).ok()).map(|i| { let (x, y) = (i.width(), i.height()); let n = x.min(y); let i = i.crop_imm((x - n) / 2, (y - n) / 2, n, n); let tones = tones(&i, hash(&w.key)); let i = if n > w.size { i.resize_exact(w.size, w.size, if w.size < 200 { image::imageops::FilterType::Triangle } else { image::imageops::FilterType::CatmullRom }) } else { i }.to_rgba8(); (ColorImage::from_rgba_unmultiplied([i.width() as usize, i.height() as usize], &i), tones) });
    let (image, tones) = match made { Some((i, t)) => (Some(i), Some(t)), None => (None, None) }; Done { key: w.key.clone(), size: w.size, image, tones }
}
/// The liveliest colour which takes some room, and the picture as a few soft points.
fn tones(i: &image::DynamicImage, id: u64) -> Tones {
    let small = i.resize_exact(48, 48, image::imageops::FilterType::Triangle).to_rgb8(); let mut bins = [(0f32, [0f32; 3]); 24];
    for p in small.pixels() { let h = egui::ecolor::Hsva::from_srgb(p.0); let w = h.s * h.s * h.v * if h.v < 0.15 { 0.1 } else { 1.0 }; let b = &mut bins[(h.h * 24.0) as usize % 24]; b.0 += w; for k in 0..3 { b.1[k] += p.0[k] as f32 * w; } }
    let best = bins.iter().max_by(|a, b| a.0.total_cmp(&b.0)).unwrap(); let accent = if best.0 > 12.0 { best.1.map(|x| (x / best.0) as u8) } else { let mut s = [0f32; 3]; for p in small.pixels() { for k in 0..3 { s[k] += p.0[k] as f32 / 2304.0; } } s.map(|x| x as u8) };
    let soft = image::imageops::blur(&image::DynamicImage::ImageRgb8(small).resize_exact(32, 32, image::imageops::FilterType::Triangle).to_rgba8(), 2.6); Tones { accent, small: Arc::new(soft.into_raw()), id }
}

impl Covers {
    pub fn new(ctx: &egui::Context) -> Covers {
        let desk = Arc::new(Desk::default()); let (say, done) = mpsc::channel();
        for _ in 0..4 { let (d, say, ctx) = (desk.clone(), say.clone(), ctx.clone()); let _ = std::thread::Builder::new().name("covers".into()).spawn(move || loop { let w = { let mut l = d.wishes.lock().unwrap(); loop { if let Some(w) = l.pop() { break w; } l = d.bell.wait(l).unwrap(); } }; let r = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| load(&w))).unwrap_or(Done { key: w.key, size: w.size, image: None, tones: None }); if say.send(r).is_err() { break; } ctx.request_repaint(); }); }
        Covers { all: HashMap::new(), tones: HashMap::new(), desk, done, frame: 0 }
    }
    pub fn turn(&mut self, ctx: &egui::Context) {
        self.frame += 1;
        for d in self.done.try_iter().take(24) { let c = d.image.map(|i| { let texture = ctx.load_texture(format!("{}{}", d.key, d.size), i, TextureOptions::LINEAR); Cover { texture } }); if c.is_none() || d.tones.is_some() { self.tones.insert(d.key.clone(), d.tones); } self.all.insert((d.key, d.size), (c, self.frame)); }
        // What nobody has looked at for a while goes: big ones sooner.
        if self.frame % 120 == 0 && self.all.len() > 260 { let f = self.frame; self.all.retain(|k, v| f - v.1 < if k.1 > 500 { 120 } else { 900 }); }
    }
    /// The picture of [s] with at least [size] points, or a smaller one until it is there.
    pub fn get(&mut self, s: &Song, size: f32) -> Option<&Cover> {
        let size = if size <= 128.0 { 128 } else if size <= 420.0 { 420 } else { 1000 }; let k = key(s); let f = self.frame;
        if !self.all.contains_key(&(k.clone(), size)) { let mut w = self.desk.wishes.lock().unwrap(); if !w.iter().any(|w| w.key == k && w.size == size) { if w.len() > 150 { let old = w.remove(0); self.all.remove(&(old.key, old.size)); } w.push(Wish { key: k.clone(), song: s.clone(), size }); self.desk.bell.notify_one(); } drop(w); self.all.insert((k.clone(), size), (None, f)); }
        let best = [size, 420, 128, 1000].into_iter().find(|z| self.all.get(&(k.clone(), *z)).is_some_and(|c| c.0.is_some()))?; let e = self.all.get_mut(&(k, best))?; e.1 = f; e.0.as_ref()
    }
    pub fn tones(&self, s: &Song) -> Option<Tones> { self.tones.get(&key(s)).cloned().flatten() }
}
#[cfg(test)] mod tests { use super::*; #[test] fn the_colour_of_a_cover() { let i = image::DynamicImage::ImageRgb8(image::RgbImage::from_fn(300, 300, |x, _| if x < 200 { image::Rgb([20, 20, 22]) } else { image::Rgb([220, 40, 60]) })); let t = tones(&i, 1); assert!(t.accent[0] > 180 && t.accent[1] < 80, "{:?}", t.accent); assert_eq!(t.small.len(), 4096); } }
