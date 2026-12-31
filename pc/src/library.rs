//! The songs on this computer.
use crate::song::{hash, Place, Song};
use lofty::{file::{AudioFile, TaggedFileExt}, tag::{Accessor, ItemKey}};
use std::{collections::HashMap, path::{Path, PathBuf}, time::UNIX_EPOCH};

const ENDS: [&str; 14] = ["mp3", "flac", "m4a", "m4b", "aac", "alac", "ogg", "oga", "wav", "aif", "aiff", "caf", "mka", "mp4"];
pub fn ours(p: &Path) -> bool { p.extension().is_some_and(|e| ENDS.contains(&e.to_string_lossy().to_lowercase().as_str())) }

fn walk(at: &Path, deep: usize, to: &mut Vec<(PathBuf, u64)>) {
    let Ok(all) = std::fs::read_dir(at) else { return };
    for e in all.flatten() {
        let (p, name) = (e.path(), e.file_name()); if name.to_string_lossy().starts_with('.') { continue; }
        let Ok(m) = std::fs::metadata(&p) else { continue };
        if m.is_dir() { if deep < 12 && !e.file_type().is_ok_and(|t| t.is_symlink()) { walk(&p, deep + 1, to); } }
        else if ours(&p) && m.len() > 10_000 { to.push((p, m.modified().ok().and_then(|t| t.duration_since(UNIX_EPOCH).ok()).map_or(0, |d| d.as_secs()))); }
    }
}
/// @param known what was read before: only new and changed files are opened. @param tell how many of how many.
pub fn scan(folders: &[PathBuf], known: &[Song], tell: impl Fn(usize, usize)) -> Vec<Song> {
    let mut files = Vec::new(); for f in folders { walk(f, 0, &mut files); } files.sort(); files.dedup();
    let old: HashMap<&Path, &Song> = known.iter().filter_map(|s| if let Place::File(p) = &s.place { Some((p.as_path(), s)) } else { None }).collect();
    let n = files.len();
    files.iter().enumerate().map(|(i, (p, t))| { if i % 25 == 0 { tell(i, n); } match old.get(p.as_path()) { Some(s) if s.added == *t => (*s).clone(), _ => read(p, *t) } }).collect()
}
pub fn read(p: &Path, changed: u64) -> Song {
    let stem = p.file_stem().unwrap_or_default().to_string_lossy().trim().to_owned();
    let mut s = Song { id: format!("pc_{:016x}", hash(&p.to_string_lossy())), title: String::new(), artist: String::new(), album: String::new(), ms: 0.0, place: Place::File(p.into()), cover: None, added: changed, number: 0, year: 0, genre: String::new(), explicit: false, form: String::new() };
    if let Ok(f) = lofty::read_from_path(p) {
        let q = f.properties(); s.ms = q.duration().as_secs_f64() * 1000.0; let kind = p.extension().unwrap_or_default().to_string_lossy().to_uppercase();
        s.form = match (q.bit_depth(), q.sample_rate(), q.audio_bitrate()) { (Some(b), Some(r), _) if b > 16 || r > 48000 => format!("{kind} {b}/{}", r as f32 / 1000.0), (Some(_), _, _) => kind, (_, _, Some(b)) if b > 0 => format!("{kind} {b}"), _ => kind };
        if let Some(t) = f.primary_tag().or(f.first_tag()) {
            let x = |v: Option<std::borrow::Cow<str>>| v.map(|v| v.trim().trim_matches('\0').to_owned()).unwrap_or_default();
            s.title = x(t.title()); s.artist = x(t.artist()); s.album = x(t.album()); s.genre = x(t.genre()); s.number = t.track().unwrap_or(0) + t.disk().unwrap_or(0) * 1000; s.year = t.get_string(ItemKey::RecordingDate).or(t.get_string(ItemKey::Year)).and_then(|y| y.get(..4)).and_then(|y| y.parse().ok()).unwrap_or(0);
            s.explicit = t.get_string(ItemKey::ParentalAdvisory).is_some_and(|a| a == "1" || a == "4");
        }
    }
    // "Artist - Title.mp3"
    if s.title.is_empty() { match stem.split_once(" - ") { Some((a, t)) if !t.trim().is_empty() => { s.title = t.trim().into(); if s.artist.is_empty() { s.artist = a.trim().trim_start_matches(|c: char| c.is_ascii_digit() || c == '.' || c == ' ').into(); } } _ => s.title = stem } }
    s
}
/// The picture in the file, or the one which lies beside it.
pub fn cover(p: &Path) -> Option<Vec<u8>> {
    if let Ok(f) = lofty::read_from_path(p) { for t in f.tags() { if let Some(x) = t.pictures().iter().find(|x| x.pic_type() == lofty::picture::PictureType::CoverFront).or(t.pictures().first()) { if x.data().len() > 100 { return Some(x.data().to_vec()); } } } }
    let d = p.parent()?; ["cover", "folder", "front", "album"].iter().flat_map(|n| ["jpg", "jpeg", "png", "webp"].map(|e| d.join(format!("{n}.{e}")))).find_map(|f| std::fs::read(f).ok())
}
pub fn words(p: &Path) -> Option<String> { let f = lofty::read_from_path(p).ok()?; f.tags().iter().find_map(|t| t.get_string(ItemKey::Lyrics).or(t.get_string(ItemKey::UnsyncLyrics)).map(str::to_owned)).filter(|t| t.trim().len() > 10) }
/// Where people keep their music.
pub fn usual() -> Vec<PathBuf> { let h = home(); ["Music", "Музыка", "My Music"].iter().map(|n| h.join(n)).filter(|p| p.is_dir()).take(1).collect() }
pub fn home() -> PathBuf { std::env::var_os(if cfg!(windows) { "USERPROFILE" } else { "HOME" }).map(PathBuf::from).unwrap_or_default() }
