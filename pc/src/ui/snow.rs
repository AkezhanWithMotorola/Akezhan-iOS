//! Snow falls past the window and stays on the glass of the player until somebody touches it.
use eframe::egui::{Color32, Painter, Pos2, Rect, Shape, Stroke, pos2, vec2};
#[derive(Clone, Copy)] struct Flake { x: f32, y: f32, z: f32, turn: f32 }
#[derive(Default)] pub struct Snow { flakes: Vec<Flake>, drift: Vec<f32>, seed: u32 }
impl Snow {
    fn chance(&mut self) -> f32 { self.seed = self.seed.wrapping_mul(1664525).wrapping_add(1013904223); (self.seed >> 8) as f32 / 16777216.0 }
    /// @param bar what it falls on. @param finger where the pointer is.
    pub fn draw(&mut self, p: &Painter, all: Rect, bar: Option<Rect>, dt: f32, finger: Option<Pos2>, dark: bool) {
        let wish = (all.width() * all.height() / 16000.0).min(110.0) as usize; while self.flakes.len() < wish { let f = Flake { x: self.chance(), y: self.chance(), z: self.chance(), turn: self.chance() * 6.3 }; self.flakes.push(f); } self.flakes.truncate(wish);
        let c = if dark { Color32::WHITE } else { Color32::from_rgb(150, 176, 214) }; let n = 96; if self.drift.len() != n { self.drift = vec![0.0; n]; } let dt = dt.min(0.05);
        for k in 0..self.flakes.len() {
            let mut f = self.flakes[k]; let speed = 22.0 + f.z * 46.0; f.y += speed * dt / all.height(); f.turn += dt * (0.6 + f.z); f.x += (f.turn.sin() * 9.0) * dt / all.width(); let q = pos2(all.left() + f.x * all.width(), all.top() + f.y * all.height()); let mut gone = f.y > 1.02;
            if let Some(b) = bar { if q.x > b.left() + 14.0 && q.x < b.right() - 14.0 { let i = (((q.x - b.left()) / b.width()) * n as f32) as usize % n; if q.y >= b.top() - self.drift[i] && q.y < b.top() + 12.0 { self.drift[i] = (self.drift[i] + 0.8 + f.z).min(9.0); gone = true; } } }
            if gone { f = Flake { x: self.chance(), y: -0.02, z: self.chance(), turn: self.chance() * 6.3 }; } self.flakes[k] = f; p.circle_filled(q, 0.8 + f.z * 1.7, c.gamma_multiply(0.25 + 0.45 * f.z));
        }
        let Some(b) = bar else { return }; let old = self.drift.clone();
        for i in 0..n { let l = old[i.saturating_sub(1)]; let r = old[(i + 1).min(n - 1)]; self.drift[i] += ((l + r) / 2.0 - old[i]) * 2.2 * dt; self.drift[i] = (self.drift[i] - 0.05 * dt).max(0.0); let x = b.left() + (i as f32 + 0.5) / n as f32 * b.width(); if let Some(f) = finger { if (f.x - x).abs() < 34.0 && (f.y - b.top()).abs() < 26.0 { self.drift[i] *= 1.0 - 9.0 * dt; } } }
        // The ends lie round on the corners.
        let round = 24.0; let edge = |x: f32| { let d = (x - b.left()).min(b.right() - x); if d < round { round - (round * round - (round - d) * (round - d)).max(0.0).sqrt() } else { 0.0 } };
        let mut m = eframe::egui::Mesh::default(); let white = if dark { Color32::from_rgb(236, 242, 252) } else { Color32::from_rgb(252, 253, 255) }; let mut top = Vec::new();
        for i in 0..n { let x = b.left() + (i as f32 + 0.5) / n as f32 * b.width(); let fade = ((x - b.left()).min(b.right() - x) / 26.0).clamp(0.0, 1.0); let y = b.top() + edge(x) + 0.8; let h = self.drift[i] * fade; let a = (h / 1.5).clamp(0.0, 1.0); m.colored_vertex(pos2(x, y - h), white.gamma_multiply(0.95 * a)); m.colored_vertex(pos2(x, y + 0.6), white.gamma_multiply(0.85 * a)); top.push(pos2(x, y - h)); if i > 0 { let k = i as u32 * 2; m.add_triangle(k - 2, k - 1, k); m.add_triangle(k - 1, k, k + 1); } }
        p.add(Shape::mesh(m)); if !dark { for w in top.windows(2) { if w[0].y < b.top() + edge(w[0].x) - 0.5 { p.line_segment([w[0] + vec2(0.0, -0.2), w[1] + vec2(0.0, -0.2)], Stroke::new(0.6, Color32::from_rgba_unmultiplied(150, 170, 200, 110))); } } }
    }
}
