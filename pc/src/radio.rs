//! Радио Акежана: the listener's own songs, one going over into the other, with the hosts of the app between them.
use crate::{decode, player::Player, song::Song};
use std::{sync::{atomic::{AtomicBool, Ordering}, Arc}, time::Duration};
include!(concat!(env!("OUT_DIR"), "/clips.rs"));

#[derive(serde::Deserialize)] struct Clip { file: String, kind: String, #[serde(default)] say: String, #[serde(default)] host: String, #[serde(default)] bpm: f64, #[serde(default = "none")] tonic: i32, text: String }
fn none() -> i32 { -1 }
fn clips_in(all: &[Clip], key: Option<i32>, bpm: f64) -> bool { all.iter().any(|c| c.kind == "name" && c.bpm == bpm && Some(c.tonic) == key) }
pub struct Radio { on: Arc<AtomicBool> }
impl Radio {
    pub fn new() -> Radio { Radio { on: Default::default() } }
    pub fn on(&self) -> bool { self.on.load(Ordering::Relaxed) }
    pub fn stop(&self, p: &Player) { if self.on.swap(false, Ordering::Relaxed) { p.engine.say(None, 1.0); } }
    pub fn start(&mut self, p: &Arc<Player>, songs: &[Song], hour: u64, tell: impl Fn(String) + Send + 'static) {
        self.on.store(false, Ordering::Relaxed); self.on = Arc::new(AtomicBool::new(true)); p.shuffle(songs);
        let (p, on) = (p.clone(), self.on.clone());
        std::thread::Builder::new().name("radio".into()).spawn(move || {
            let clips: Vec<Clip> = serde_json::from_str(include_str!("../../app/src/main/assets/radio/clips.json")).unwrap_or_default(); let mut seed = crate::song::now(); let mut last = 0u64; let mut count = 0; let mut spoken = 0u64; let mut used: Vec<String> = Vec::new();
            let mut say = |f: &dyn Fn(&Clip) -> bool, used: &mut Vec<String>| { let mut all: Vec<&Clip> = clips.iter().filter(|c| f(c)).collect(); if all.iter().any(|c| !used.contains(&c.file)) { all.retain(|c| !used.contains(&c.file)); } if all.is_empty() { return; } seed = seed.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407); let c = all[(seed >> 33) as usize % all.len()]; used.push(c.file.clone()); if used.len() > 14 { used.remove(0); } if let Some(t) = CLIPS.iter().find(|x| x.0 == c.file).and_then(|x| decode::piece(x.1)) { p.engine.say(Some(&t), if c.kind != "name" { 0.32 } else { 0.5 }); if !c.host.is_empty() { tell(format!("{}: {}", if c.host == "ALIYA" { "Алия" } else { "Тимур" }, c.text)); } } };
            let part = match hour { 5..=10 => "morning", 11..=16 => "day", 17..=22 => "evening", _ => "night" };
            while on.load(Ordering::Relaxed) {
                std::thread::sleep(Duration::from_millis(60)); let v = p.view(); if v.song.is_none() || !v.playing { continue; }
                if v.key != last { last = v.key; count += 1; }
                if spoken == v.key || p.engine.saying() { continue; }
                // The first song: the name of the station, and good morning over its beginning. Then something around every other mix.
                if count == 1 { if v.at > 700.0 { spoken = v.key; say(&|c| c.kind == "greeting" && c.say == part, &mut used); } }
                else if let Some((from, to)) = v.mark { if v.at > from - 1400.0 && v.at < to { spoken = v.key; match count % 4 {
                    0 => say(&|c| ["next", "following", "station", "stay", "only"].contains(&c.say.as_str()), &mut used),
                    // The name is sung in the key of the song when there is one in it, and at the nearer tempo.
                    2 => { let b = v.tone.map_or(120.0, |t| t.bpm); let near = if (b - 104.0).abs() < (b - 139.0).abs() { 104.0 } else { 139.0 }; let key = v.tone.filter(|t| t.sure >= 0.5).map(|t| if t.minor != 0 { (t.tonic + 3) % 12 } else { t.tonic }); let fits = |c: &Clip| c.kind == "name" && c.bpm == near; let same = clips_in(&clips, key, near); say(&|c| fits(c) && (!same || Some(c.tonic) == key), &mut used) }
                    _ => say(&|c| c.kind == "words", &mut used),
                } } }
            }
        }).ok();
    }
}
