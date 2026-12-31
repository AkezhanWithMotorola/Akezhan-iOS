//! The words of a song: next to the file, in the file, or from the sites which the app asks, too. Words with their own times are liked best.
use crate::{net, song::{Place, Song}};
use serde::{Deserialize, Serialize};
use serde_json::Value;

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Word { pub at: f64, pub end: f64, pub text: String }
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Line { pub at: f64, pub end: f64, pub text: String, #[serde(default)] pub words: Vec<Word> }
#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
pub struct Lyrics { pub lines: Vec<Line>, pub from: String }
impl Lyrics {
    pub fn timed(&self) -> bool { self.lines.iter().any(|l| l.at > 0.0) }
    fn rank(&self) -> u8 { if self.lines.is_empty() { 0 } else if self.lines.iter().any(|l| l.words.len() > 1) { 3 } else if self.timed() { 2 } else { 1 } }
    /// The line which is sung at [t], if one has begun.
    pub fn line_at(&self, t: f64) -> Option<usize> { if !self.timed() { return None; } self.lines.partition_point(|l| l.at <= t).checked_sub(1) }
}

fn stamp(s: &str) -> Option<f64> { let (m, r) = s.split_once(':')?; let m: f64 = m.trim().parse().ok()?; let r: f64 = if r.contains(':') { let (a, b) = r.split_once(':')?; a.parse::<f64>().ok()? + format!("0.{b}").parse::<f64>().ok()? } else { r.replace(',', ".").parse().ok()? }; Some((m * 60.0 + r) * 1000.0) }
fn clean(s: &str) -> String { s.replace("&#x27;", "'").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace('\u{200b}', "") }

/// LRC, with times of words in angle brackets or without; NetEase's own form with `[at,length](at,length,0)word`; or plain text.
pub fn parse(text: &str) -> Vec<Line> {
    let text = clean(text); let mut lines: Vec<Line> = Vec::new(); let mut shift = 0.0; let mut plain = Vec::new();
    for raw in text.lines() {
        let mut rest = raw.trim(); let mut times = Vec::new(); let mut own: Option<(f64, f64)> = None;
        if rest.starts_with('{') { continue; }
        while let Some(r) = rest.strip_prefix('[') {
            let Some((tag, r)) = r.split_once(']') else { break };
            if let Some(t) = stamp(tag) { times.push(t); } else if let Some((a, b)) = tag.split_once(',').and_then(|(a, b)| Some((a.parse().ok()?, b.parse().ok()?))) { own = Some((a, b)); }
            else if let Some(o) = tag.strip_prefix("offset:") { shift = o.trim().parse().unwrap_or(0.0); rest = ""; break; }
            else if tag.split_once(':').is_some_and(|(k, _)| k.chars().all(|c| c.is_ascii_alphabetic())) { rest = ""; break; } else { break }
            rest = r.trim_start();
        }
        if let Some((at, length)) = own {
            let mut words = Vec::new();
            for p in rest.split('(').skip(1) { let Some((n, w)) = p.split_once(')') else { continue }; let n: Vec<f64> = n.split(',').filter_map(|x| x.parse().ok()).collect(); if n.len() >= 2 && !w.is_empty() { words.push(Word { at: n[0], end: n[0] + n[1], text: w.into() }); } }
            let t: String = words.iter().map(|w| w.text.as_str()).collect(); if !t.trim().is_empty() { lines.push(Line { at, end: at + length, text: t.trim().into(), words }); } continue;
        }
        if times.is_empty() { if !rest.is_empty() { plain.push(rest.to_owned()); } continue; }
        // "v1:" and "v2:" say who sings, not what is sung.
        for v in ["v1:", "v2:", "v3:"] { rest = rest.strip_prefix(v).unwrap_or(rest).trim_start(); }
        let mut words = Vec::new(); let mut shown = String::new(); let mut at = times[0]; let mut left = rest;
        while let Some(i) = left.find('<') { let Some(k) = left[i..].find('>') else { break }; let Some(t) = stamp(&left[i + 1..i + k]) else { shown.push_str(&left[..i + k + 1]); left = &left[i + k + 1..]; continue }; if !left[..i].is_empty() { words.push(Word { at, end: t, text: left[..i].into() }); shown.push_str(&left[..i]); } at = t; left = &left[i + k + 1..]; }
        shown.push_str(left); if !words.is_empty() && !left.trim().is_empty() { words.push(Word { at, end: at + 400.0, text: left.into() }); }
        words.retain(|w| !w.text.trim().is_empty());
        for t in &times { lines.push(Line { at: *t, end: 0.0, text: shown.split_whitespace().collect::<Vec<_>>().join(" "), words: if times.len() == 1 { words.clone() } else { Vec::new() } }); }
    }
    if lines.is_empty() { return plain.into_iter().map(|t| Line { at: 0.0, end: 0.0, text: t, words: Vec::new() }).collect(); }
    for l in &mut lines { l.at -= shift; l.end = (l.end - shift).max(0.0); for w in &mut l.words { w.at -= shift; w.end -= shift; } }
    lines.sort_by(|a, b| a.at.total_cmp(&b.at));
    for i in 0..lines.len() { let next = lines.get(i + 1).map_or(lines[i].at + 6000.0, |n| n.at); let sung = lines[i].words.last().map(|w| w.end).unwrap_or(0.0); let l = &mut lines[i]; if l.end <= l.at { l.end = if sung > l.at { sung.min(next.max(sung)) } else { next } } for w in &mut l.words { if w.end <= w.at { w.end = w.at + 200.0 } } }
    // An empty line is a rest; two of them say no more than one.
    let mut out: Vec<Line> = Vec::new(); for l in lines { if l.text.is_empty() && out.last().is_none_or(|p| p.text.is_empty()) { continue; } out.push(l); }
    while out.last().is_some_and(|l| l.text.is_empty()) { out.pop(); } out
}

/// "Song (feat. X) [Official Video]" is the same song as "Song".
pub fn plain(s: &str) -> String { let mut r = String::new(); let mut deep = 0; for c in s.chars() { match c { '(' | '[' => deep += 1, ')' | ']' => deep = (deep - 1i32).max(0), c if deep == 0 => r.push(c), _ => {} } } let l = r.to_lowercase(); let end = [" feat.", " ft.", " prod."].iter().filter_map(|w| l.find(w)).min().filter(|i| r.is_char_boundary(*i)).unwrap_or(r.len()); let r = r[..end].trim(); if r.is_empty() { s.trim().into() } else { r.into() } }
fn same(a: &str, b: &str) -> bool { let f = |s: &str| plain(s).to_lowercase().chars().filter(|c| c.is_alphanumeric()).collect::<String>(); let (a, b) = (f(a), f(b)); !a.is_empty() && !b.is_empty() && (a == b || a.contains(&b) || b.contains(&a)) }

fn lrclib(s: &Song) -> Option<Lyrics> {
    let j = net::json(&format!("https://lrclib.net/api/search?track_name={}&artist_name={}", net::escape(&plain(&s.title)), net::escape(first(&s.artist))), &[]).ok()?;
    let best = j.as_array()?.iter().filter(|x| x["trackName"].as_str().is_some_and(|t| same(t, &s.title)) && x["instrumental"].as_bool() != Some(true)).filter(|x| s.ms <= 0.0 || (x["duration"].as_f64().unwrap_or(0.0) - s.ms / 1000.0).abs() < 4.0).max_by_key(|x| (x["syncedLyrics"].is_string(), -((x["duration"].as_f64().unwrap_or(0.0) * 1000.0 - s.ms).abs() as i64)))?;
    Some(Lyrics { lines: parse(best["syncedLyrics"].as_str().or(best["plainLyrics"].as_str())?), from: "LRCLIB".into() })
}
fn first(artist: &str) -> &str { artist.split([',', '&', ';', '/']).next().unwrap_or(artist).trim() }
fn simp(s: &Song) -> Option<Lyrics> {
    let Place::YouTube(id) = &s.place else { return None }; let j = net::json(&format!("https://api-lyrics.simpmusic.org/v1/{id}"), &[]).ok()?;
    j["data"].as_array()?.iter().flat_map(|x| ["richSyncLyrics", "syncedLyrics"].map(|k| Lyrics { lines: x[k].as_str().map(parse).unwrap_or_default(), from: "SimpMusic".into() })).filter(|l| l.timed()).max_by_key(|l| l.rank())
}
fn netease(s: &Song) -> Option<Lyrics> {
    let h = [("Referer", "https://music.163.com")]; let j = net::json(&format!("https://music.163.com/api/search/get?s={}&type=1&offset=0&limit=10", net::escape(&format!("{} {}", plain(&s.title), first(&s.artist)))), &h).ok()?;
    let off = |x: &Value| (x["duration"].as_f64().unwrap_or(0.0) - s.ms).abs();
    let id = j["result"]["songs"].as_array()?.iter().filter(|x| x["name"].as_str().is_some_and(|n| same(n, &s.title)) && x["artists"].as_array().is_some_and(|a| a.iter().any(|a| a["name"].as_str().is_some_and(|n| same(n, first(&s.artist))))) && (s.ms <= 0.0 || off(x) < 4000.0)).min_by(|a, b| off(a).total_cmp(&off(b)))?["id"].as_u64()?;
    let j = net::json(&format!("https://music.163.com/api/song/lyric/v1?id={id}&cp=false&lv=0&kv=0&tv=0&rv=0&yv=0&ytv=0&yrv=0"), &h).ok()?;
    ["yrc", "lrc"].iter().filter_map(|k| j[*k]["lyric"].as_str()).map(|t| Lyrics { lines: parse(t).into_iter().filter(|l| !credit(&l.text)).collect(), from: "NetEase".into() }).find(|l| l.timed())
}
/// "作词 : ..." and the like: who wrote it, not what is sung.
fn credit(t: &str) -> bool { t.split_once([':', '：']).is_some_and(|(k, _)| k.chars().count() <= 14 && k.chars().any(|c| ('\u{4e00}'..='\u{9fff}').contains(&c))) }

/// Everything next to the file and in it, and then the sites. @param local the words which the tags of the file hold.
pub fn find(s: &Song, local: Option<String>, online: bool) -> Option<Lyrics> {
    let mut best = Lyrics::default(); let mut take = |l: Option<Lyrics>| { if let Some(l) = l { if l.rank() > best.rank() { best = l; } } best.rank() };
    if let Place::File(p) = &s.place { if let Ok(b) = std::fs::read(p.with_extension("lrc")) { take(Some(Lyrics { lines: parse(&String::from_utf8_lossy(&b)), from: "LRC".into() })); } }
    let have = take(local.map(|t| Lyrics { lines: parse(&t), from: "файл".into() }));
    if online && have < 2 {
        // All at once: one of them is often slow.
        let all: Vec<Option<Lyrics>> = std::thread::scope(|x| [simp as fn(&Song) -> Option<Lyrics>, netease, lrclib].map(|f| x.spawn(move || f(s))).into_iter().map(|t| t.join().ok().flatten()).collect());
        for l in all { take(l); }
    }
    (best.rank() > 0).then_some(best)
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn plain_lrc() { let l = parse("[ar:Someone]\n[offset:+100]\n[00:01.50]One\n[00:03.00][00:09.00]Two &amp; it&#x27;s\n[00:12.00]\n[00:13]"); assert_eq!(l.iter().map(|x| (x.at, x.text.as_str())).collect::<Vec<_>>(), [(1400.0, "One"), (2900.0, "Two & it's"), (8900.0, "Two & it's")]); assert_eq!(l[0].end, 2900.0); }
    #[test] fn words_with_times() { let l = parse("[00:01.00]v1:<00:01.00>Hel<00:01.20>lo <00:01.50>you<00:02.00>\n[00:05.00]Next"); assert_eq!(l[0].text, "Hello you"); assert_eq!(l[0].words.iter().map(|w| (w.at, w.end, w.text.as_str())).collect::<Vec<_>>(), [(1000.0, 1200.0, "Hel"), (1200.0, 1500.0, "lo "), (1500.0, 2000.0, "you")]); assert_eq!(l[0].end, 2000.0); }
    #[test] fn the_form_of_netease() { let l = parse("{\"t\":0}\n[1000,900](1000,300,0)One (1300,600,0)two"); assert_eq!((l[0].text.as_str(), l[0].at, l[0].end, l[0].words.len()), ("One two", 1000.0, 1900.0, 2)); }
    #[test] fn names() { assert_eq!(plain("Song (feat. X) [Official Video]"), "Song"); assert!(same("Softcore", "Softcore (Slowed)")); assert!(!same("One", "Two")); let l = Lyrics { lines: parse("[00:01]a\n[00:03]b"), from: String::new() }; assert_eq!((l.line_at(500.0), l.line_at(1000.0), l.line_at(9000.0)), (None, Some(0), Some(1))); }
    #[test] #[ignore = "asks the network"] fn it_answers() { for (t, a, ms) in [("Softcore", "The Neighbourhood", 206_000.0), ("Blinding Lights", "The Weeknd", 200_000.0)] { let s = Song { id: "yt_x".into(), title: t.into(), artist: a.into(), album: String::new(), ms, place: Place::YouTube("fHI8X4OXluQ".into()), cover: None, added: 0, number: 0, year: 0, genre: String::new(), explicit: false, form: String::new() }; for f in [lrclib as fn(&Song) -> Option<Lyrics>, netease, simp] { println!("{t}: {:?}", f(&s).map(|l| (l.from.clone(), l.rank(), l.lines.len(), l.lines.get(3).cloned()))); } } }
}
