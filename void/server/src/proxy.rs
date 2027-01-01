//! The way into the network for the whole app. It sees names and sizes, never what is inside: HTTPS goes through as it is.
use crate::{api::Desk, http::{self, Ask}};
use std::{io::{Read, Write}, net::{IpAddr, Shutdown, TcpStream, ToSocketAddrs}, sync::{atomic::{AtomicU64, Ordering}, Arc}, time::{Duration, Instant}};

pub struct Way { pub host: String, pub port: u16, pub up: AtomicU64, pub down: AtomicU64, pub begun: Instant, pub took: AtomicU64, pub state: AtomicU64 }

fn allowed(a: &Ask, d: &Desk) -> bool { a.head("proxy-authorization").and_then(|v| v.strip_prefix("Basic ")).and_then(base64).is_some_and(|w| same(&w, format!("akehook:{}", d.word).as_bytes())) }
/// Takes as long for a wrong word as for the right one.
pub fn same(a: &[u8], b: &[u8]) -> bool { a.len() == b.len() && a.iter().zip(b).fold(0, |x, (p, q)| x | (p ^ q)) == 0 }
pub fn base64(s: &str) -> Option<Vec<u8>> {
    let mut r = Vec::new(); let (mut n, mut k) = (0u32, 0);
    for c in s.trim().trim_end_matches('=').bytes() { let v = match c { b'A'..=b'Z' => c - b'A', b'a'..=b'z' => c - b'a' + 26, b'0'..=b'9' => c - b'0' + 52, b'+' => 62, b'/' => 63, _ => return None }; n = n << 6 | v as u32; k += 6; if k >= 8 { k -= 8; r.push((n >> k) as u8); n &= (1 << k) - 1; } } Some(r)
}
/// Asks for the word and keeps the line open: Android gives its answer on the same one. False when the line cannot be used again.
fn ask(s: &mut TcpStream, rest: &mut Vec<u8>, a: &Ask) -> bool { http::body(s, rest, a, 1 << 20).is_ok() && a.head("transfer-encoding").is_none() && http::answer(s, 407, "text/plain", "Proxy-Authenticate: Basic realm=\"AkeHook\"\r\n", b"Only for AkeHook").is_ok() }

/// Names first become numbers, then one number after the other is tried, IPv4 and IPv6 in turn.
fn reach(host: &str, port: u16) -> Result<TcpStream, String> {
    let name = host.trim_start_matches('[').trim_end_matches(']'); let all: Vec<_> = (name, port).to_socket_addrs().map_err(|e| format!("{name}: {e}"))?.collect();
    let (four, six): (Vec<_>, Vec<_>) = all.into_iter().partition(|a| a.is_ipv4()); let mut order = Vec::new(); let (mut a, mut b) = (four.into_iter(), six.into_iter()); loop { let (x, y) = (a.next(), b.next()); if x.is_none() && y.is_none() { break; } order.extend(x); order.extend(y); }
    let mut why = format!("{name}: no address");
    // What listens on the phone itself is not the business of a page.
    for a in order { if a.ip().is_loopback() || a.ip().is_unspecified() || matches!(a.ip(), IpAddr::V6(v) if v.to_ipv4_mapped().is_some_and(|v| v.is_loopback())) { why = format!("{name} is this phone"); continue; } match TcpStream::connect_timeout(&a, Duration::from_secs(6)) { Ok(s) => { let _ = s.set_nodelay(true); return Ok(s); } Err(e) => why = format!("{name}: {e}") } } Err(why)
}
fn split(t: &str, usual: u16) -> Option<(String, u16)> { match t.rsplit_once(':') { Some((h, p)) if !h.ends_with(':') && (h.ends_with(']') || !h.contains(':')) => Some((h.to_owned(), p.parse().ok()?)), _ => Some((t.to_owned(), usual)) } }

/// True when the same line may ask again.
pub fn tunnel(s: &mut TcpStream, rest: &mut Vec<u8>, a: &Ask, d: &Desk) -> bool {
    if !allowed(a, d) { return ask(s, rest, a); } let Some((host, port)) = split(&a.target, 443) else { let _ = http::answer(s, 400, "text/plain", "", b""); return false };
    let w = d.way(&host, port);
    match reach(&host, port) {
        Ok(mut out) => { w.took.store(w.begun.elapsed().as_millis() as u64, Ordering::Relaxed); w.state.store(1, Ordering::Relaxed); if s.write_all(b"HTTP/1.1 200 Connection established\r\n\r\n").is_err() || !rest.is_empty() && out.write_all(rest).is_err() { return false; } w.up.fetch_add(rest.len() as u64, Ordering::Relaxed); rest.clear(); both(s, out, &w); w.state.store(2, Ordering::Relaxed); }
        Err(e) => { w.state.store(3, Ordering::Relaxed); let _ = http::answer(s, 502, "text/plain; charset=utf-8", "Connection: close\r\n", e.as_bytes()); }
    }
    false
}
fn both(a: &TcpStream, b: TcpStream, w: &Arc<Way>) {
    let (Ok(a1), Ok(a2), Ok(b1)) = (a.try_clone(), a.try_clone(), b.try_clone()) else { return }; for s in [&a1, &b] { let _ = s.set_read_timeout(None); }
    let u = w.clone(); let t = std::thread::Builder::new().stack_size(128 << 10).spawn(move || pour(a1, b1, |n| { u.up.fetch_add(n, Ordering::Relaxed); })); pour(b, a2, |n| { w.down.fetch_add(n, Ordering::Relaxed); }); if let Ok(t) = t { let _ = t.join(); }
}
/// One direction. When it ends the other side is told, but may go on.
fn pour(mut from: TcpStream, mut to: TcpStream, count: impl Fn(u64)) { let mut b = vec![0u8; 32 << 10]; loop { match from.read(&mut b) { Ok(0) => break, Ok(n) => { if to.write_all(&b[..n]).is_err() { let _ = from.shutdown(Shutdown::Both); break; } count(n as u64); } Err(e) if e.kind() == std::io::ErrorKind::Interrupted => {} Err(_) => break } } let _ = to.shutdown(Shutdown::Write); }

/// HTTP without S: the request is passed on without what was meant for this server alone. One request for each connection to the other side.
/// libsoup, which WebKit uses, puts the address of this server in the place of the site when it asks again with the word. So [asked] keeps what the line has asked for before.
pub fn plain(s: &mut TcpStream, rest: &mut Vec<u8>, a: &mut Ask, d: &Desk, asked: &mut Option<String>) -> bool {
    if !allowed(a, d) { *asked = Some(a.target.clone()); return ask(s, rest, a); }
    if let Some(t) = asked.take() { let site = |t: &str| t[7..].split(['/', '?']).next().unwrap_or("").to_owned(); if site(&a.target).starts_with("127.0.0.1:") && a.head("host").is_some_and(|h| h.eq_ignore_ascii_case(&site(&t))) { a.target = t; } }
    let u = &a.target[7..]; let (place, path) = match u.find('/') { Some(i) => (&u[..i], &u[i..]), None => (u, "/") }; let Some((host, port)) = split(place.rsplit('@').next().unwrap_or(place), 80) else { return false }; let w = d.way(&host, port);
    let Ok(mut out) = reach(&host, port).map_err(|e| { w.state.store(3, Ordering::Relaxed); let _ = http::answer(s, 502, "text/plain; charset=utf-8", "Connection: close\r\n", e.as_bytes()); }) else { return false }; w.took.store(w.begun.elapsed().as_millis() as u64, Ordering::Relaxed); w.state.store(1, Ordering::Relaxed);
    let mut head = format!("{} {path} {}\r\n", a.method, a.version); for (k, v) in &a.heads { if !["proxy-authorization", "proxy-connection", "connection", "keep-alive"].contains(&k.to_lowercase().as_str()) { head += &format!("{k}: {v}\r\n"); } } head += "Connection: close\r\n\r\n";
    if out.write_all(head.as_bytes()).is_err() || !rest.is_empty() && out.write_all(rest).is_err() { return false; } w.up.fetch_add((head.len() + rest.len()) as u64, Ordering::Relaxed); rest.clear(); both(s, out, &w); w.state.store(2, Ordering::Relaxed); false
}
#[cfg(test)] mod tests { use super::*;
    #[test] fn places() { assert_eq!(split("a.b:443", 1), Some(("a.b".into(), 443))); assert_eq!(split("a.b", 80), Some(("a.b".into(), 80))); assert_eq!(split("[::1]:8", 1), Some(("[::1]".into(), 8))); assert_eq!(base64("YWtlOjEy").unwrap(), b"ake:12"); assert!(same(b"ab", b"ab") && !same(b"ab", b"ac") && !same(b"a", b"ab")); }
    #[test] fn not_to_the_phone_itself() { assert!(reach("127.0.0.1", 1).unwrap_err().contains("this phone")); assert!(reach("localhost", 1).is_err()); }
}
