//! What the app asks about the container itself: GET /api/system.
use crate::{http::{self, Ask}, proxy::{self, Way}};
use std::{collections::VecDeque, io, net::TcpStream, process::Command, sync::{atomic::{AtomicU64, Ordering}, Arc, Mutex}, time::Instant};

pub struct Desk { pub word: String, ways: Mutex<VecDeque<Arc<Way>>>, begun: Instant, asked: AtomicU64, up: AtomicU64, down: AtomicU64 }
impl Desk {
    pub fn new(word: String) -> Desk { Desk { word, ways: Mutex::new(VecDeque::new()), begun: Instant::now(), asked: AtomicU64::new(0), up: AtomicU64::new(0), down: AtomicU64::new(0) } }
    pub fn way(&self, host: &str, port: u16) -> Arc<Way> {
        let w = Arc::new(Way { host: host.trim_matches(['[', ']']).to_owned(), port, up: AtomicU64::new(0), down: AtomicU64::new(0), begun: Instant::now(), took: AtomicU64::new(0), state: AtomicU64::new(0) }); let mut i = self.ways.lock().unwrap_or_else(|e| e.into_inner()); i.push_front(w.clone());
        // Old ones are counted and forgotten.
        while i.len() > 200 { if let Some(o) = i.pop_back() { self.up.fetch_add(o.up.load(Ordering::Relaxed), Ordering::Relaxed); self.down.fetch_add(o.down.load(Ordering::Relaxed), Ordering::Relaxed); } } self.asked.fetch_add(1, Ordering::Relaxed); w
    }
    pub fn page(&self, s: &mut TcpStream, rest: &mut Vec<u8>, a: &Ask) -> io::Result<()> {
        if !a.head("x-akehook").is_some_and(|h| proxy::same(h.as_bytes(), self.word.as_bytes())) { http::answer(s, 403, "text/plain", "Connection: close\r\n", b"Only for AkeHook")?; return Err(io::ErrorKind::PermissionDenied.into()); }
        http::body(s, rest, a, 64 << 10)?; if a.method == "GET" && a.target == "/api/system" { http::answer(s, 200, "application/json; charset=utf-8", "", self.system().as_bytes()) } else { http::answer(s, 404, "text/plain", "", b"") }
    }
    fn system(&self) -> String {
        let os = std::fs::read_to_string("/etc/os-release").unwrap_or_default(); let of = |k: &str| os.lines().find_map(|l| l.strip_prefix(k)).unwrap_or("").trim_matches('"').to_owned(); let tell = |c: &str, a: &[&str]| Command::new(c).args(a).output().ok().map(|o| String::from_utf8_lossy(&o.stdout).trim().to_owned()).unwrap_or_default();
        let i = self.ways.lock().unwrap_or_else(|e| e.into_inner()); let (up, down) = i.iter().fold((self.up.load(Ordering::Relaxed), self.down.load(Ordering::Relaxed)), |x, w| (x.0 + w.up.load(Ordering::Relaxed), x.1 + w.down.load(Ordering::Relaxed))); let hosts: Vec<String> = i.iter().take(20).map(|w| format!("{{\"host\":{},\"port\":{},\"up\":{},\"down\":{},\"took\":{},\"state\":{}}}", quoted(&w.host), w.port, w.up.load(Ordering::Relaxed), w.down.load(Ordering::Relaxed), w.took.load(Ordering::Relaxed), w.state.load(Ordering::Relaxed))).collect(); drop(i);
        format!("{{\"name\":{},\"id\":{},\"kernel\":{},\"packages\":{},\"up\":{},\"asked\":{},\"sent\":{up},\"got\":{down},\"ways\":[{}]}}", quoted(&of("PRETTY_NAME=")), quoted(&of("ID=")), quoted(&tell("uname", &["-srm"])), tell("xbps-query", &["-l"]).lines().count(), self.begun.elapsed().as_secs(), self.asked.load(Ordering::Relaxed), hosts.join(","))
    }
}
fn quoted(s: &str) -> String { let mut r = String::from("\""); for c in s.chars() { match c { '"' | '\\' => { r.push('\\'); r.push(c) } c if c < ' ' => r += &format!("\\u{:04x}", c as u32), c => r.push(c) } } r.push('"'); r }

#[cfg(test)]
mod tests {
    use super::*; use std::{io::{Read, Write}, net::TcpListener, time::Duration};
    const WORD: &str = "0123456789abcdef"; const KEY: &str = "YWtlaG9vazowMTIzNDU2Nzg5YWJjZGVm";
    fn server() -> (u16, Arc<Desk>) { let l = TcpListener::bind("127.0.0.1:0").unwrap(); let p = l.local_addr().unwrap().port(); let d = Arc::new(Desk::new(WORD.into())); let e = d.clone(); std::thread::spawn(move || for s in l.incoming().flatten() { let d = e.clone(); std::thread::spawn(move || http::serve(s, &d)); }); (p, d) }
    fn say(port: u16, text: &str) -> String { let mut s = TcpStream::connect(("127.0.0.1", port)).unwrap(); s.write_all(text.as_bytes()).unwrap(); let _ = s.shutdown(std::net::Shutdown::Write); let mut r = Vec::new(); let _ = s.read_to_end(&mut r); String::from_utf8_lossy(&r).into_owned() }
    #[test] fn strangers_stay_outside() {
        let (p, _) = server(); for t in ["GET /api/system HTTP/1.1\r\n\r\n", "GET /api/system HTTP/1.1\r\nX-AkeHook: 0123456789abcdeX\r\n\r\n"] { assert!(say(p, t).starts_with("HTTP/1.1 403")); } assert!(say(p, "CONNECT a.b:443 HTTP/1.1\r\n\r\n").starts_with("HTTP/1.1 407")); assert!(say(p, "GET http://a.b/ HTTP/1.1\r\nProxy-Authorization: Basic YWtlOmhvb2s=\r\n\r\n").starts_with("HTTP/1.1 407"));
        let r = say(p, &format!("GET /api/system HTTP/1.1\r\nX-AkeHook: {WORD}\r\n\r\n")); assert!(r.contains("\"kernel\":\"Linux") && r.contains("\"asked\":0"), "{r}"); assert_eq!(quoted("a\"\\\n"), "\"a\\\"\\\\\\u000a\"");
    }
    #[test] fn old_ways_are_still_counted() { let d = Desk::new(WORD.into()); for _ in 0..500 { d.way("a", 1).down.fetch_add(2, Ordering::Relaxed); } let s = d.system(); assert!(s.contains("\"asked\":500") && s.contains("\"got\":1000"), "{s}"); }
    #[test] fn bytes_go_through() {
        // Something far away, as far as the test goes: an address of this computer which is not the loop.
        let Ok(u) = std::net::UdpSocket::bind("0.0.0.0:0") else { return }; if u.connect("192.0.2.1:9").is_err() { return; } let ip = u.local_addr().unwrap().ip(); if ip.is_loopback() { return; } let l = TcpListener::bind((ip, 0)).unwrap(); let at = l.local_addr().unwrap();
        std::thread::spawn(move || for s in l.incoming().flatten() { let mut s = s; std::thread::spawn(move || { let mut b = [0u8; 512]; let n = s.read(&mut b).unwrap(); let _ = s.write_all(format!("HTTP/1.1 200 OK\r\nContent-Length: {n}\r\n\r\n").as_bytes()); let _ = s.write_all(&b[..n]); }); });
        let (p, d) = server(); let r = say(p, &format!("GET http://{at}/x HTTP/1.1\r\nHost: {at}\r\nProxy-Authorization: Basic {KEY}\r\n\r\n")); assert!(r.contains("GET /x HTTP/1.1") && !r.contains(KEY), "{r}");
        // libsoup loses the address when it is asked for the word.
        let mut s = TcpStream::connect(("127.0.0.1", p)).unwrap(); let mut b = [0u8; 600]; s.write_all(format!("GET http://{at}/a?b=1 HTTP/1.1\r\nHost: {at}\r\n\r\n").as_bytes()).unwrap(); let n = s.read(&mut b).unwrap(); assert!(b[..n].starts_with(b"HTTP/1.1 407"));
        s.write_all(format!("GET http://127.0.0.1:{p}/ HTTP/1.1\r\nHost: {at}\r\nProxy-Authorization: Basic {KEY}\r\n\r\n").as_bytes()).unwrap(); let mut r = Vec::new(); let _ = s.read_to_end(&mut r); assert!(String::from_utf8_lossy(&r).contains("GET /a?b=1 HTTP/1.1"), "{}", String::from_utf8_lossy(&r));
        let mut s = TcpStream::connect(("127.0.0.1", p)).unwrap();
        // Android asks without the word first and then again on the same line.
        s.write_all(format!("CONNECT {at} HTTP/1.1\r\n\r\n").as_bytes()).unwrap(); let mut b = [0u8; 600]; let n = s.read(&mut b).unwrap(); let t = String::from_utf8_lossy(&b[..n]); assert!(t.starts_with("HTTP/1.1 407") && t.ends_with("Only for AkeHook"), "{t}");
        s.write_all(format!("CONNECT {at} HTTP/1.1\r\nProxy-Authorization: Basic {KEY}\r\n\r\n").as_bytes()).unwrap(); let mut b = [0u8; 200]; let n = s.read(&mut b).unwrap(); assert!(b[..n].starts_with(b"HTTP/1.1 200")); s.write_all(b"hello").unwrap(); let n = s.read(&mut b).unwrap(); assert!(String::from_utf8_lossy(&b[..n]).contains("200 OK")); std::thread::sleep(Duration::from_millis(50)); let w = d.ways.lock().unwrap()[0].clone(); assert_eq!((w.up.load(Ordering::Relaxed), w.host.as_str()), (5, at.ip().to_string().as_str()));
    }
}
