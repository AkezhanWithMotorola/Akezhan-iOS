use serde::{Deserialize, Serialize};
use std::path::PathBuf;

/// Where the sound of a song comes from.
#[derive(Clone, Debug, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub enum Place { File(PathBuf), YouTube(String), SoundCloud(String) }

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Song {
    pub id: String,
    pub title: String,
    pub artist: String,
    #[serde(default)] pub album: String,
    #[serde(default)] pub ms: f64,
    pub place: Place,
    /// An address, or nothing: then it is looked for in the file.
    #[serde(default)] pub cover: Option<String>,
    #[serde(default)] pub added: u64,
    #[serde(default)] pub number: u32,
    #[serde(default)] pub year: u32,
    #[serde(default)] pub genre: String,
    #[serde(default)] pub explicit: bool,
    /// "FLAC 24/96", "MP3 320".
    #[serde(default)] pub form: String,
}
impl Song {
    pub fn local(&self) -> bool { matches!(self.place, Place::File(_)) }
    pub fn matches(&self, words: &[String]) -> bool { let all = format!("{} {} {}", self.title, self.artist, self.album).to_lowercase(); words.iter().all(|w| all.contains(w)) }
    /// A name for the album which is the same for all of its songs.
    pub fn album_key(&self) -> String { self.album.to_lowercase() }
}
pub fn words(q: &str) -> Vec<String> { q.to_lowercase().split_whitespace().map(str::to_owned).collect() }
pub fn time(ms: f64) -> String { let s = (ms.max(0.0) / 1000.0) as u64; if s >= 3600 { format!("{}:{:02}:{:02}", s / 3600, s / 60 % 60, s % 60) } else { format!("{}:{:02}", s / 60, s % 60) } }
pub fn now() -> u64 { std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0) }
/// The same number for the same text on every computer.
pub fn hash(s: &str) -> u64 { s.bytes().fold(0xcbf29ce484222325, |h, b| (h ^ b as u64).wrapping_mul(0x100000001b3)) }
