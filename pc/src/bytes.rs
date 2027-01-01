//! The bytes of a song which come from the network while it is already playing.
use crate::net;
use std::io::{self, Read, Seek, SeekFrom};
use std::sync::{atomic::{AtomicBool, Ordering}, Arc, Condvar, Mutex};
use std::time::Duration;

#[derive(Default)]
struct Pot { data: Vec<u8>, done: bool, length: Option<u64>, failed: Option<String> }
/// Fills up from the network; whoever reads further than it is filled waits.
#[derive(Clone, Default)]
pub struct Stream { pot: Arc<(Mutex<Pot>, Condvar)>, at: u64, stop: Arc<AtomicBool> }

/// Where the bytes are.
pub enum Address { File { url: String, headers: Vec<(String, String)> }, Playlist { url: String, headers: Vec<(String, String)> } }

impl Stream {
    /// @param again gives a new address when the old one has run out.
    pub fn open(address: Address, stop: Arc<AtomicBool>, again: impl Fn() -> Option<Address> + Send + 'static) -> Stream {
        let s = Stream { pot: Default::default(), at: 0, stop };
        let t = s.clone();
        std::thread::Builder::new().name("bytes".into()).spawn(move || {
            let mut address = address;
            let mut tries = 0;
            loop {
                let r = match &address { Address::File { url, headers } => t.file(url, headers), Address::Playlist { url, headers } => t.playlist(url, headers) };
                match r {
                    Ok(()) => break,
                    Err(e) if t.stop.load(Ordering::Relaxed) || tries >= 3 => { t.with(|p| p.failed = Some(e)); break; }
                    Err(_) => { tries += 1; std::thread::sleep(Duration::from_millis(400 * tries)); if tries > 1 { if let Some(a) = again() { if matches!((&a, &address), (Address::File { .. }, Address::File { .. })) || t.pot.0.lock().unwrap().data.is_empty() { address = a; } } } }
                }
            }
            t.with(|p| p.done = true);
        }).ok();
        s
    }
    fn with(&self, f: impl FnOnce(&mut Pot)) { f(&mut self.pot.0.lock().unwrap_or_else(|e| e.into_inner())); self.pot.1.notify_all(); }
    pub fn failed(&self) -> Option<String> { self.pot.0.lock().ok()?.failed.clone() }

    /// In pieces: a server which gives a whole file at once often gives it only as fast as it is played.
    fn file(&self, url: &str, headers: &[(String, String)]) -> net::Answer<()> {
        const PIECE: u64 = 1 << 20;
        loop {
            if self.stop.load(Ordering::Relaxed) { return Err("stopped".into()); }
            let have = self.pot.0.lock().unwrap().data.len() as u64;
            let mut q = net::agent().get(url);
            for (k, v) in headers { q = q.header(k.as_str(), v.as_str()); }
            let mut r = q.header("Range", format!("bytes={have}-{}", have + PIECE - 1)).call().map_err(|e| e.to_string())?;
            let code = r.status().as_u16();
            if code == 416 { return Ok(()); }
            if code != 206 && code != 200 { return Err(format!("HTTP {code}")); }
            let whole = r.headers().get("content-range").and_then(|v| v.to_str().ok()).and_then(|v| v.rsplit('/').next()).and_then(|v| v.parse::<u64>().ok())
                .or_else(|| if code == 200 { r.body().content_length() } else { None });
            self.with(|p| { if code == 200 { p.data.clear(); } if whole.is_some() { p.length = whole; } });
            let mut body = r.body_mut().as_reader();
            let mut part = vec![0u8; 64 << 10];
            let mut got = 0u64;
            loop {
                if self.stop.load(Ordering::Relaxed) { return Err("stopped".into()); }
                let n = body.read(&mut part).map_err(|e| e.to_string())?;
                if n == 0 { break; }
                got += n as u64;
                self.with(|p| p.data.extend_from_slice(&part[..n]));
            }
            let end = have + got;
            if code == 200 || whole.is_some_and(|w| end >= w) || got == 0 || whole.is_none() && got < PIECE { return Ok(()); }
        }
    }

    fn playlist(&self, url: &str, headers: &[(String, String)]) -> net::Answer<()> {
        let h: Vec<(&str, &str)> = headers.iter().map(|(k, v)| (k.as_str(), v.as_str())).collect();
        let mut url = url.to_owned();
        let mut text = net::text(&url, &h)?;
        // A list of lists: the last one is usually the best.
        if text.contains("#EXT-X-STREAM-INF") { let next = text.lines().rfind(|l| !l.starts_with('#') && !l.trim().is_empty()).ok_or("empty playlist")?; url = net::join(&url, next.trim()); text = net::text(&url, &h)?; }
        if text.contains("METHOD=AES-128") || text.contains("METHOD=SAMPLE-AES") { return Err("the playlist is encrypted".into()); }
        let mut parts = Vec::new();
        for l in text.lines() { let l = l.trim(); if let Some(m) = l.strip_prefix("#EXT-X-MAP:") { if let Some(u) = m.split("URI=\"").nth(1).and_then(|x| x.split('"').next()) { parts.push(net::join(&url, u)); } } else if !l.is_empty() && !l.starts_with('#') { parts.push(net::join(&url, l)); } }
        if parts.is_empty() { return Err("empty playlist".into()); }
        // What was loaded before something went wrong stays only when nothing was played of it.
        self.with(|p| p.data.clear());
        let mut ts = Packets::default();
        for u in parts {
            if self.stop.load(Ordering::Relaxed) { return Err("stopped".into()); }
            let mut b = net::bytes(&u, &h); for i in 1..4 { if b.is_ok() { break; } std::thread::sleep(Duration::from_millis(300 * i)); b = net::bytes(&u, &h); }
            let b = b?; let b = if b.first() == Some(&0x47) && b.len() % 188 == 0 { ts.sound(&b) } else { skip_info(skip_id3(&b)).to_vec() };
            self.with(|p| p.data.extend_from_slice(&b));
        }
        Ok(())
    }
}
fn skip_id3(b: &[u8]) -> &[u8] { if b.len() > 10 && &b[..3] == b"ID3" { let n = b[6..10].iter().fold(0usize, |a, x| a << 7 | (*x & 127) as usize) + 10; if n < b.len() { return skip_id3(&b[n..]); } } b }

/// A piece of an MP3 may begin with a frame which says how long the piece is; taken for the whole song, it would end there.
fn skip_info(b: &[u8]) -> &[u8] {
    if b.len() < 200 || b[0] != 0xff || b[1] & 0xe6 != 0xe2 { return b; }
    let one = b[1] & 0x08 != 0; const A: [usize; 15] = [0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320]; const B: [usize; 15] = [0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160];
    let (k, r) = ((b[2] >> 4) as usize, (b[2] >> 2 & 3) as usize); if k == 0 || k == 15 || r == 3 { return b; }
    let rate = [44100, 48000, 32000][r] >> if one { 0 } else if b[1] & 0x10 != 0 { 1 } else { 2 }; let n = if one { 144 * A[k] * 1000 / rate } else { 72 * B[k] * 1000 / rate } + (b[2] >> 1 & 1) as usize;
    if n < b.len() && b[4..n.min(48)].windows(4).any(|w| w == b"Xing" || w == b"Info") { &b[n..] } else { b }
}

/// Takes the sound out of a transport stream: AAC or MP3 as it is.
#[derive(Default)]
pub struct Packets { map: Option<u16>, sound: Option<u16> }
impl Packets {
    pub fn sound(&mut self, all: &[u8]) -> Vec<u8> {
        let mut out = Vec::with_capacity(all.len());
        for p in all.chunks_exact(188) {
            if p[0] != 0x47 { continue; }
            let begins = p[1] & 0x40 != 0; let id = ((p[1] & 0x1f) as u16) << 8 | p[2] as u16; let kind = p[3] >> 4 & 3;
            if kind & 1 == 0 { continue; }
            let mut at = 4; if kind & 2 != 0 { at += 1 + p[4] as usize; }
            if at >= 188 { continue; }
            let d = &p[at..];
            if id == 0 && begins { let s = d[0] as usize + 1; if d.len() > s + 12 { self.map = Some(((d[s + 10] & 0x1f) as u16) << 8 | d[s + 11] as u16); } }
            else if Some(id) == self.map && begins {
                let s = d[0] as usize + 1; if d.len() < s + 12 { continue; }
                let end = (s + 3 + (((d[s + 1] & 0xf) as usize) << 8 | d[s + 2] as usize)).saturating_sub(4).min(d.len()); let mut i = s + 12 + (((d[s + 10] & 0xf) as usize) << 8 | d[s + 11] as usize);
                while i + 5 <= end { if matches!(d[i], 0x03 | 0x04 | 0x0f) { self.sound = Some(((d[i + 1] & 0x1f) as u16) << 8 | d[i + 2] as u16); break; } i += 5 + (((d[i + 3] & 0xf) as usize) << 8 | d[i + 4] as usize); }
            } else if Some(id) == self.sound { if begins { if d.len() > 9 && d[..3] == [0, 0, 1] { let s = 9 + d[8] as usize; if s < d.len() { out.extend_from_slice(&d[s..]); } } } else { out.extend_from_slice(d); } }
        }
        out
    }
}

impl Read for Stream {
    fn read(&mut self, to: &mut [u8]) -> io::Result<usize> {
        let mut p = self.pot.0.lock().map_err(|_| io::Error::other("broken"))?;
        loop {
            if self.stop.load(Ordering::Relaxed) { return Err(io::Error::other("stopped")); }
            let have = p.data.len() as u64;
            if self.at < have { let a = self.at as usize; let n = to.len().min(p.data.len() - a); to[..n].copy_from_slice(&p.data[a..a + n]); self.at += n as u64; return Ok(n); }
            if p.done { return match &p.failed { Some(e) => Err(io::Error::other(e.clone())), None => Ok(0) }; }
            p = self.pot.1.wait_timeout(p, Duration::from_millis(200)).map_err(|_| io::Error::other("broken"))?.0;
        }
    }
}
impl Seek for Stream {
    fn seek(&mut self, to: SeekFrom) -> io::Result<u64> {
        let at = match to { SeekFrom::Start(x) => x as i64, SeekFrom::Current(d) => self.at as i64 + d, SeekFrom::End(d) => self.length().ok_or_else(|| io::Error::other("no end yet"))? as i64 + d };
        if at < 0 { return Err(io::Error::other("before the beginning")); }
        self.at = at as u64; Ok(self.at)
    }
}
impl Stream { fn length(&self) -> Option<u64> { let p = self.pot.0.lock().ok()?; if p.done { Some(p.data.len() as u64) } else { p.length } } }
impl symphonia::core::io::MediaSource for Stream {
    // To look at the end of it would mean to wait for all of it.
    fn is_seekable(&self) -> bool { self.pot.0.lock().map(|p| p.done).unwrap_or(false) }
    fn byte_len(&self) -> Option<u64> { self.length() }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn a_transport_stream_gives_its_sound() {
        let mut pat = vec![0x47, 0x40, 0, 0x10, 0, 0, 0xb0, 13, 0, 1, 0xc1, 0, 0, 0, 1, 0xe1, 0]; pat.resize(188, 0xff);
        let mut pmt = vec![0x47, 0x41, 0, 0x10, 0, 2, 0xb0, 18, 0, 1, 0xc1, 0, 0, 0xe1, 1, 0xf0, 0, 0x0f, 0xe1, 1, 0xf0, 0, 0, 0, 0, 0]; pmt.resize(188, 0xff);
        let mut one = vec![0x47, 0x41, 1, 0x10, 0, 0, 1, 0xc0, 0, 0, 0x80, 0x80, 5, 1, 2, 3, 4, 5]; one.extend(0..170u8);
        let mut two = vec![0x47, 1, 1, 0x30, 3, 0, 0, 0]; two.extend(vec![7u8; 180]);
        let all: Vec<u8> = [pat, pmt, one, two].concat(); let s = Packets::default().sound(&all);
        assert_eq!(s.len(), 170 + 180); assert_eq!(&s[..3], &[0, 1, 2]); assert_eq!(s[170], 7);
    }
    #[test] fn addresses_are_joined() { assert_eq!(net::join("https://a.b/c/d.m3u8?x=1/2", "e.ts"), "https://a.b/c/e.ts"); assert_eq!(net::join("https://a.b/c/d", "/e"), "https://a.b/e"); assert_eq!(net::escape("а b"), "%D0%B0%20b"); }
}
