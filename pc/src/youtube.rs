//! YouTube Music: search, what is alike, the first page, and the address of the sound. As YouTubeMusicRepository.kt in the app.
use crate::{bytes::Address, net::{self, Answer}, song::{now, Place, Song}};
use serde_json::{json, Value};
use std::sync::Mutex;

const MUSIC: &str = "https://music.youtube.com";
const PLAYER: &str = "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false";
const VISION: &str = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15";
const ANDROID: &str = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip";
const IOS: &str = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)";

fn ask(what: &str, mut body: Value, language: &str) -> Answer<Value> {
    body["context"] = json!({"client": {"clientName": "WEB_REMIX", "clientVersion": "1.20250910.01.00", "hl": language, "gl": "US"}});
    net::post(&format!("{MUSIC}/youtubei/v1/{what}?prettyPrint=false"), &[("Origin", MUSIC), ("Referer", "https://music.youtube.com/"), ("X-YouTube-Client-Name", "67"), ("X-YouTube-Client-Version", "1.20250910.01.00")], &body)
}

pub fn search(q: &str, language: &str) -> Answer<Vec<Song>> {
    let j = ask("search", json!({"query": q, "params": "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"}), language)?;
    let mut all = Vec::new(); items(&j, &mut all); Ok(once(all))
}
/// What YouTube Music plays after a song by itself.
pub fn like(id: &str, language: &str) -> Answer<Vec<Song>> {
    let j = ask("next", json!({"videoId": id, "playlistId": format!("RDAMVM{id}"), "isAudioOnly": true}), language)?;
    let mut all = Vec::new(); items(&j, &mut all); let mut all = once(all); all.retain(|s| s.id != format!("yt_{id}")); Ok(all)
}
/// The rows of the first page which hold songs.
pub fn home(language: &str) -> Answer<Vec<(String, Vec<Song>)>> {
    let mut rows = Vec::new();
    for page in ["FEmusic_home", "FEmusic_charts", "FEmusic_explore"] {
        let Ok(j) = ask("browse", json!({"browseId": page}), language) else { continue };
        shelves(&j, &mut rows); if rows.len() >= 6 { break; }
    }
    if rows.is_empty() { Err("nothing came".into()) } else { Ok(rows) }
}
fn shelves(j: &Value, to: &mut Vec<(String, Vec<Song>)>) {
    match j {
        Value::Object(m) => {
            for k in ["musicCarouselShelfRenderer", "musicShelfRenderer"] { if let Some(s) = m.get(k) {
                let name = [&s["header"]["musicCarouselShelfBasicHeaderRenderer"]["title"], &s["title"]].into_iter().map(runs).find(|t| !t.is_empty()).unwrap_or_default();
                let mut all = Vec::new(); items(&s["contents"], &mut all); let all = once(all);
                if all.len() >= 3 && !to.iter().any(|r| r.0 == name) { to.push((name, all)); } return;
            } }
            m.values().for_each(|v| shelves(v, to));
        }
        Value::Array(a) => a.iter().for_each(|v| shelves(v, to)), _ => {}
    }
}
fn once(all: Vec<Song>) -> Vec<Song> { let mut seen = std::collections::HashSet::new(); all.into_iter().filter(|s| seen.insert(s.id.clone())).collect() }

fn runs(t: &Value) -> String { if let Some(s) = t["simpleText"].as_str() { return s.to_owned(); } t["runs"].as_array().map(|a| a.iter().filter_map(|r| r["text"].as_str()).collect::<String>()).unwrap_or_default().trim().to_owned() }
fn length(t: &str) -> Option<f64> { let p: Vec<f64> = t.trim().split(':').map(|x| x.parse().ok()).collect::<Option<_>>()?; match p[..] { [m, s] => Some((m * 60.0 + s) * 1000.0), [h, m, s] => Some((h * 3600.0 + m * 60.0 + s) * 1000.0), _ => None } }
/// "Song", "1.2M plays": not the name of anybody.
fn label(t: &str) -> bool { let t = t.trim().to_lowercase(); ["композиция", "песня", "трек", "сингл", "видео", "видеоклип", "клип", "аудио", "song", "track", "single", "video", "music video", "audio", "episode", "выпуск"].contains(&t.as_str()) || ["просмотр", "views", "подписчик", "subscribers", "plays", "прослушив"].iter().any(|w| t.contains(w)) }
fn cover(t: &Value, id: &str) -> Option<String> {
    let u = t.as_array().and_then(|a| a.last()).and_then(|x| x["url"].as_str()).map(|u| if u.starts_with("//") { format!("https:{u}") } else { u.to_owned() });
    Some(match u { Some(u) if u.contains("googleusercontent.com") || u.contains("ggpht.com") => { let end = u.rfind('=').filter(|i| u[*i..].starts_with("=w") || u[*i..].starts_with("=s")).unwrap_or(u.len()); format!("{}=w544-h544-l90-rj", &u[..end]) } Some(u) => u, None => format!("https://i.ytimg.com/vi/{id}/hqdefault.jpg") })
}
fn make(id: &str, title: String, about: &str, ms: Option<f64>, thumbs: &Value, item: &Value) -> Option<Song> {
    if id.is_empty() || title.is_empty() { return None; }
    let mut ms = ms; let mut parts = Vec::new();
    for p in about.split('•').map(str::trim).filter(|p| !p.is_empty()) { if let Some(l) = length(p) { ms = Some(l) } else if !label(p) { parts.push(p.to_owned()) } }
    let year = parts.iter().position(|p| p.len() == 4 && p.bytes().all(|b| b.is_ascii_digit())).map(|i| parts.remove(i)).and_then(|y| y.parse().ok()).unwrap_or(0);
    let mut parts = parts.into_iter();
    Some(Song { id: format!("yt_{id}"), title, artist: parts.next().unwrap_or_else(|| "YouTube Music".into()), album: parts.next().unwrap_or_default(), ms: ms.unwrap_or(0.0), place: Place::YouTube(id.into()), cover: cover(thumbs, id), added: now(), number: 0, year, genre: String::new(), explicit: item.to_string().contains("MUSIC_EXPLICIT_BADGE"), form: String::new() })
}
fn items(j: &Value, to: &mut Vec<Song>) {
    match j {
        Value::Object(m) => {
            if let Some(i) = m.get("musicResponsiveListItemRenderer") {
                let column = |n: usize| runs(&i["flexColumns"][n]["musicResponsiveListItemFlexColumnRenderer"]["text"]);
                let id = i["playlistItemData"]["videoId"].as_str().or_else(|| i["overlay"]["musicItemThumbnailOverlayRenderer"]["content"]["musicPlayButtonRenderer"]["playNavigationEndpoint"]["watchEndpoint"]["videoId"].as_str()).unwrap_or("");
                let mut about = column(1); for n in 2..4 { let c = column(n); if !c.is_empty() { about = format!("{about}•{c}"); } }
                to.extend(make(id, column(0), &about, length(&runs(&i["fixedColumns"][0]["musicResponsiveListItemFixedColumnRenderer"]["text"])), &i["thumbnail"]["musicThumbnailRenderer"]["thumbnail"]["thumbnails"], i)); return;
            }
            if let Some(i) = m.get("musicTwoRowItemRenderer") { to.extend(make(i["navigationEndpoint"]["watchEndpoint"]["videoId"].as_str().unwrap_or(""), runs(&i["title"]), &runs(&i["subtitle"]), None, &i["thumbnailRenderer"]["musicThumbnailRenderer"]["thumbnail"]["thumbnails"], i)); return; }
            if let Some(i) = m.get("playlistPanelVideoRenderer") { to.extend(make(i["videoId"].as_str().unwrap_or(""), runs(&i["title"]), &runs(&i["longBylineText"]), length(&runs(&i["lengthText"])), &i["thumbnail"]["thumbnails"], i)); return; }
            m.values().for_each(|v| items(v, to));
        }
        Value::Array(a) => a.iter().for_each(|v| items(v, to)), _ => {}
    }
}

static VISITOR: Mutex<Option<String>> = Mutex::new(None);
fn visitor() -> Option<String> {
    if let Some(v) = VISITOR.lock().ok()?.clone() { return Some(v); }
    let j = net::post("https://youtubei.googleapis.com/youtubei/v1/visitor_id?prettyPrint=false", &[("User-Agent", ANDROID)], &json!({"context": {"client": {"clientName": "ANDROID", "clientVersion": "20.10.38", "androidSdkVersion": 34, "osName": "Android", "osVersion": "14", "hl": "en", "gl": "US"}}})).ok()?;
    let v = j["responseContext"]["visitorData"].as_str()?.to_owned(); *VISITOR.lock().ok()? = Some(v.clone()); Some(v)
}

/// Where the sound of [id] is. Several of YouTube's own players are asked one after the other: not each gets an answer for each song.
/// @param turn which of them to begin with, so that another one is asked when an address did not work.
pub fn address(id: &str, turn: usize) -> Answer<Address> {
    let v = visitor().unwrap_or_default(); let mut why = None;
    // The first one is asked once more at the end: the same question gets now this answer and now that.
    for k in 0..4 {
        let r = match (k + turn) % 3 {
            // The player of the glasses gets nearly every song, as a file and as a playlist with sound alone.
            0 => vision(id, &v).and_then(|j| best(&j, VISION)), 1 => vision(id, &v).and_then(|j| list(&j)),
            _ => ask_player(id, &v, json!({"clientName": "IOS", "clientVersion": "20.10.4", "deviceMake": "Apple", "deviceModel": "iPhone16,2", "osName": "iPhone", "osVersion": "18.3.2.22D82", "hl": "en", "gl": "US", "visitorData": v}), "5", IOS).and_then(|j| best(&j, IOS)),
        };
        match r { Ok(a) => return Ok(a), Err(e) => { why.get_or_insert(e); } }
    }
    Err(why.unwrap_or_default())
}
fn ask_player(id: &str, visitor: &str, client: Value, number: &str, agent: &str) -> Answer<Value> {
    let version = client["clientVersion"].as_str().unwrap_or("").to_owned();
    net::post(PLAYER, &[("User-Agent", agent), ("X-YouTube-Client-Name", number), ("X-YouTube-Client-Version", &version), ("X-Goog-Visitor-Id", visitor)], &json!({"videoId": id, "contentCheckOk": true, "racyCheckOk": true, "context": {"client": client}}))
}
fn vision(id: &str, visitor: &str) -> Answer<Value> { ask_player(id, visitor, json!({"clientName": "VISIONOS", "clientVersion": "1.02", "deviceMake": "Apple", "deviceModel": "RealityDevice17,1", "userAgent": VISION, "osName": "visionOS", "osVersion": "26.5.23O471", "hl": "en", "gl": "US", "timeZone": "UTC", "utcOffsetMinutes": 0, "visitorData": visitor}), "101", VISION) }
/// Only AAC: Opus is not among what can be decoded here.
fn best(j: &Value, agent: &str) -> Answer<Address> {
    let f = j["streamingData"]["adaptiveFormats"].as_array().into_iter().flatten().filter(|f| f["mimeType"].as_str().is_some_and(|m| m.starts_with("audio/mp4") && m.contains("mp4a")) && f["url"].is_string()).max_by_key(|f| (f["audioTrack"]["audioIsDefault"].as_bool().unwrap_or(true), !f["isDrc"].as_bool().unwrap_or(false), f["bitrate"].as_u64().unwrap_or(0)));
    match f { Some(f) => Ok(Address::File { url: f["url"].as_str().unwrap_or("").into(), headers: vec![("User-Agent".into(), agent.into())] }), None => Err(refusal(j)) }
}
fn list(j: &Value) -> Answer<Address> {
    let master = j["streamingData"]["hlsManifestUrl"].as_str().ok_or_else(|| refusal(j))?; let text = net::text(master, &[("User-Agent", VISION)])?;
    let all: Vec<&str> = text.lines().filter(|l| l.starts_with("#EXT-X-MEDIA:") && l.contains("TYPE=AUDIO")).filter_map(|l| l.split("URI=\"").nth(1)?.split('"').next()).collect();
    let u = all.iter().find(|u| u.contains("/itag/234/")).or(all.first()).ok_or("no sound in the playlist")?; Ok(Address::Playlist { url: net::join(master, u), headers: vec![("User-Agent".into(), VISION.into())] })
}
fn refusal(j: &Value) -> String { j["playabilityStatus"]["reason"].as_str().unwrap_or("no sound in the answer").to_owned() }

#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn a_row_becomes_a_song() {
        let j = json!({"x": [{"musicResponsiveListItemRenderer": {"playlistItemData": {"videoId": "abc"}, "badges": [{"icon": "MUSIC_EXPLICIT_BADGE"}], "flexColumns": [{"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Name"}]}}}, {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Song"}, {"text": " • "}, {"text": "Someone"}, {"text": " • "}, {"text": "Record"}, {"text": " • "}, {"text": "3:05"}]}}}], "thumbnail": {"musicThumbnailRenderer": {"thumbnail": {"thumbnails": [{"url": "https://lh3.googleusercontent.com/a=w60-h60-l90"}]}}}}}]});
        let mut all = Vec::new(); items(&j, &mut all); let s = &all[0];
        assert_eq!((s.title.as_str(), s.artist.as_str(), s.album.as_str(), s.ms, s.explicit), ("Name", "Someone", "Record", 185_000.0, true)); assert_eq!(s.cover.as_deref(), Some("https://lh3.googleusercontent.com/a=w544-h544-l90-rj"));
    }
    #[test] #[ignore = "asks the network"] fn it_answers() {
        let s = search("The Neighbourhood Softcore", "ru").unwrap(); for x in s.iter().take(3) { println!("{x:?}"); }
        let Place::YouTube(id) = &s[0].place else { panic!() }; let l = like(id, "ru").unwrap(); println!("like {} {:?}", l.len(), l.first().map(|s| (&s.title, &s.artist, s.ms)));
        println!("home {:?}", home("ru").map(|r| r.iter().map(|x| (x.0.clone(), x.1.len())).collect::<Vec<_>>()));
        for t in 0..3 { println!("{t}: {}", match address(id, t) { Ok(Address::File { url, .. }) => format!("file {}", &url[..60]), Ok(Address::Playlist { url, .. }) => format!("list {}", &url[..60]), Err(e) => e }); }
    }
}
