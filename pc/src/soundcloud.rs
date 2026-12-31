//! SoundCloud: search, what is alike, and the address of the sound. As SoundCloudTransport.kt in the app.
use crate::{bytes::Address, net::{self, Answer}, song::{now, Place, Song}};
use serde_json::Value;
use std::sync::Mutex;

const API: &str = "https://api-v2.soundcloud.com";
static CLIENT: Mutex<String> = Mutex::new(String::new());
const HEAD: [(&str, &str); 2] = [("Origin", "https://soundcloud.com"), ("Referer", "https://soundcloud.com/")];

fn client(anew: bool) -> String {
    let mut c = CLIENT.lock().unwrap_or_else(|e| e.into_inner());
    if c.is_empty() { *c = "3GKD969NJWD1eB6gvQJN0GnueYbcWszv".into(); }
    if anew { if let Some(n) = look() { *c = n; } }
    c.clone()
}
/// The page of SoundCloud itself says under which name it asks.
fn look() -> Option<String> {
    let page = net::text("https://soundcloud.com/discover", &HEAD).ok()?;
    let all: Vec<&str> = page.split('"').filter(|s| s.starts_with("https://") && s.contains(".sndcdn.com/assets/") && s.ends_with(".js")).collect();
    all.iter().rev().find_map(|u| { let js = net::text(u, &HEAD).ok()?; js.split("client_id").skip(1).find_map(|r| { let id: String = r.trim_start_matches([':', '=', '"', ' ']).chars().take_while(|c| c.is_ascii_alphanumeric()).collect(); (id.len() == 32).then_some(id) }) })
}
fn ask(path: &str) -> Answer<Value> {
    let mut why = String::new();
    for i in 0..2 { let c = client(i > 0); let u = format!("{}{path}{}client_id={c}", if path.starts_with("http") { "" } else { API }, if path.contains('?') { '&' } else { '?' }); match net::json(&u, &HEAD) { Ok(j) => return Ok(j), Err(e) if e.contains("401") || e.contains("403") => why = e, Err(e) => return Err(e) } }
    Err(why)
}
fn songs(j: &Value) -> Vec<Song> { j["collection"].as_array().into_iter().flatten().filter_map(|i| song(if i["track"].is_object() { &i["track"] } else { i })).collect() }
fn song(t: &Value) -> Option<Song> {
    let id = t["id"].as_u64()?; let title = t["title"].as_str()?.trim().to_owned();
    if t["policy"].as_str() == Some("BLOCK") { return None; }
    let art = t["artwork_url"].as_str().or_else(|| t["user"]["avatar_url"].as_str()).map(|u| u.replace("-large", "-t500x500"));
    Some(Song { id: format!("sc_{id}"), title, artist: t["publisher_metadata"]["artist"].as_str().filter(|a| !a.trim().is_empty()).or_else(|| t["user"]["username"].as_str()).unwrap_or("SoundCloud").trim().into(), album: t["publisher_metadata"]["album_title"].as_str().unwrap_or("").into(), ms: t["full_duration"].as_f64().filter(|x| *x > 0.0).or_else(|| t["duration"].as_f64()).unwrap_or(0.0), place: Place::SoundCloud(id.to_string()), cover: art, added: now(), number: 0, year: 0, genre: t["genre"].as_str().unwrap_or("").into(), explicit: t["publisher_metadata"]["explicit"].as_bool().unwrap_or(false), form: String::new() })
}
pub fn search(q: &str) -> Answer<Vec<Song>> { Ok(songs(&ask(&format!("/search/tracks?q={}&limit=40&offset=0", net::escape(q)))?)) }
pub fn like(id: &str) -> Answer<Vec<Song>> { Ok(songs(&ask(&format!("/tracks/{id}/related?limit=30&offset=0"))?)) }

/// The forms of a track in the order in which to try them. Encrypted ones and Opus are left out; a whole track goes before a piece of it, a plain file before a list.
fn forms(t: &Value) -> Vec<(String, bool)> {
    let mut all: Vec<_> = t["media"]["transcodings"].as_array().into_iter().flatten().filter_map(|f| {
        let (u, p, m) = (f["url"].as_str()?, f["format"]["protocol"].as_str()?, f["format"]["mime_type"].as_str().unwrap_or(""));
        if !["hls", "progressive"].contains(&p) || m.contains("ogg") || m.contains("opus") { return None; }
        Some(((f["snipped"].as_bool().unwrap_or(false) || u.contains("/preview/"), p == "hls"), u.to_owned()))
    }).collect();
    all.sort_by_key(|x| x.0); all.into_iter().map(|((_, hls), u)| (u, hls)).collect()
}
pub fn address(id: &str, turn: usize) -> Answer<Address> {
    let t = ask(&format!("/tracks/{id}"))?; let mut all = forms(&t); if all.is_empty() { return Err("SoundCloud gives this track only to its own app".into()); }
    let n = all.len(); all.rotate_left(turn % n);
    let word = t["track_authorization"].as_str().map(|a| format!("track_authorization={}", net::escape(a))).unwrap_or_default(); let mut why = String::from("SoundCloud did not answer");
    for (u, hls) in all { match ask(&format!("{u}{}{word}", if u.contains('?') { '&' } else { '?' })) { Ok(j) => if let Some(url) = j["url"].as_str() { let headers = vec![("User-Agent".to_owned(), net::BROWSER.to_owned())]; return Ok(if hls { Address::Playlist { url: url.into(), headers } } else { Address::File { url: url.into(), headers } }); }, Err(e) => why = e } }
    Err(why)
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn whole_plain_files_come_first() {
        let f = |u: &str, p: &str, m: &str, s: bool| serde_json::json!({"url": u, "snipped": s, "format": {"protocol": p, "mime_type": m}});
        let t = serde_json::json!({"media": {"transcodings": [f("a", "hls", "audio/ogg; codecs=\"opus\"", false), f("b", "ctr-encrypted-hls", "audio/mp4", false), f("c", "progressive", "audio/mpeg", true), f("d", "hls", "audio/mpeg", false), f("e", "progressive", "audio/mpeg", false)]}});
        assert_eq!(forms(&t), [("e".to_owned(), false), ("d".to_owned(), true), ("c".to_owned(), false)]);
    }
}
