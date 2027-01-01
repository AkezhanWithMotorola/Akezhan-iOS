//! What stays when the program is closed. Everything is in one folder, as JSON.
use crate::{library, lyrics::Lyrics, song::{hash, Song}};
use serde::{de::DeserializeOwned, Deserialize, Serialize};
use std::{collections::HashMap, path::PathBuf, sync::OnceLock};

#[derive(Clone, Copy, PartialEq, Eq, Debug, Default, Serialize, Deserialize)] pub enum Theme { #[default] Auto, Light, Dark }
#[derive(Clone, Copy, PartialEq, Eq, Debug, Default, Serialize, Deserialize)] pub enum Repeat { #[default] Off, All, One }

#[derive(Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct Settings { pub folders: Vec<PathBuf>, pub volume: f32, pub speed: f32, pub automix: bool, pub picks: bool, pub goes_on: bool, pub shuffle: bool, pub repeat: Repeat, pub eq: bool, pub gains: [f32; 10], pub bass: f32, pub preset: String, pub theme: Theme, pub accent: u32, pub cover_colors: bool, pub glass: f32, pub snow: bool, pub language: String, pub device: String, pub online: bool, pub scale: f32 }
impl Default for Settings { fn default() -> Self { Settings { folders: library::usual(), volume: 0.85, speed: 1.0, automix: true, picks: true, goes_on: true, shuffle: false, repeat: Repeat::Off, eq: false, gains: [0.0; 10], bass: 0.0, preset: String::new(), theme: Theme::Auto, accent: 0xFA2D55, cover_colors: true, glass: 0.6, snow: true, language: String::new(), device: String::new(), online: true, scale: 1.0 } } }

#[derive(Clone, Default, Serialize, Deserialize)] pub struct Playlist { pub id: u64, pub name: String, pub songs: Vec<Song> }
#[derive(Clone, Default, Serialize, Deserialize)] #[serde(default)] pub struct Kept { pub loved: Vec<Song>, pub playlists: Vec<Playlist>, pub recent: Vec<Song>, pub plays: HashMap<String, u32>, pub queue: Vec<Song>, pub at: usize, pub ms: f64 }

/// AKEHOOK_HOME puts it elsewhere; a folder "data" beside the program makes it portable.
pub fn folder() -> &'static PathBuf {
    static F: OnceLock<PathBuf> = OnceLock::new();
    F.get_or_init(|| {
        let beside = std::env::current_exe().ok().and_then(|e| Some(e.parent()?.join("data"))).filter(|p| p.is_dir());
        let d = std::env::var_os("AKEHOOK_HOME").map(PathBuf::from).or(beside).unwrap_or_else(|| if cfg!(windows) { std::env::var_os("APPDATA").map(PathBuf::from).unwrap_or_else(library::home).join("AkeHook") } else if cfg!(target_os = "macos") { library::home().join("Library/Application Support/AkeHook") } else { std::env::var_os("XDG_DATA_HOME").map(PathBuf::from).unwrap_or_else(|| library::home().join(".local/share")).join("akehook") });
        for s in ["covers", "lyrics"] { let _ = std::fs::create_dir_all(d.join(s)); } d
    })
}
/// A file which cannot be read is put aside, not written over.
pub fn load<T: DeserializeOwned + Default>(name: &str) -> T {
    let p = folder().join(name); let Ok(b) = std::fs::read(&p) else { return T::default() };
    serde_json::from_slice(&b).unwrap_or_else(|e| { eprintln!("{name}: {e}"); let _ = std::fs::rename(&p, p.with_extension("broken")); T::default() })
}
/// Written beside it first: a computer which goes out in the middle leaves the old one.
pub fn save<T: Serialize>(name: &str, x: &T) { let p = folder().join(name); let t = p.with_extension("new"); if let Ok(b) = serde_json::to_vec(x) { if std::fs::write(&t, b).is_ok() { let _ = std::fs::rename(&t, &p); } } }
pub fn cached(kind: &str, key: &str) -> PathBuf { folder().join(kind).join(format!("{:016x}", hash(key))) }
pub fn lyrics(id: &str) -> Option<Lyrics> { serde_json::from_slice(&std::fs::read(cached("lyrics", id)).ok()?).ok() }
pub fn keep_lyrics(id: &str, l: &Lyrics) { if let Ok(b) = serde_json::to_vec(l) { let _ = std::fs::write(cached("lyrics", id), b); } }
