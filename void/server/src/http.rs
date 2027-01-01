//! As much of HTTP as a browser on the same phone needs.
use crate::{api::Desk, proxy};
use std::{io::{self, Read, Write}, net::TcpStream, time::Duration};

pub struct Ask { pub method: String, pub target: String, pub version: String, pub heads: Vec<(String, String)> }
impl Ask {
    pub fn head(&self, name: &str) -> Option<&str> { self.heads.iter().find(|h| h.0.eq_ignore_ascii_case(name)).map(|h| h.1.as_str()) }
}
/// Reads up to the empty line. What came after it belongs to the body and is given back.
pub fn read(s: &mut TcpStream, rest: &mut Vec<u8>) -> io::Result<Option<Ask>> {
    let mut part = [0u8; 8192];
    loop {
        if let Some(e) = rest.windows(4).position(|w| w == b"\r\n\r\n") {
            let head: Vec<u8> = rest.drain(..e + 4).collect(); let text = String::from_utf8_lossy(&head).into_owned(); let mut lines = text.split("\r\n"); let mut first = lines.next().unwrap_or("").split(' ');
            let (method, target, version) = (first.next().unwrap_or("").to_owned(), first.next().unwrap_or("").to_owned(), first.next().unwrap_or("HTTP/1.1").to_owned());
            if method.is_empty() || target.is_empty() { return Err(io::Error::other("not HTTP")); }
            let heads = lines.filter_map(|l| l.split_once(':')).map(|(k, v)| (k.trim().to_owned(), v.trim().to_owned())).collect(); return Ok(Some(Ask { method, target, version, heads }));
        }
        if rest.len() > 64 << 10 { return Err(io::Error::other("too long")); }
        let n = s.read(&mut part)?; if n == 0 { return if rest.is_empty() { Ok(None) } else { Err(io::ErrorKind::UnexpectedEof.into()) }; } rest.extend_from_slice(&part[..n]);
    }
}
pub fn body(s: &mut TcpStream, rest: &mut Vec<u8>, a: &Ask, most: usize) -> io::Result<Vec<u8>> {
    let n: usize = a.head("content-length").and_then(|v| v.parse().ok()).unwrap_or(0); if n > most { return Err(io::Error::other("too much")); }
    let mut part = [0u8; 16 << 10]; while rest.len() < n { let k = s.read(&mut part)?; if k == 0 { return Err(io::ErrorKind::UnexpectedEof.into()); } rest.extend_from_slice(&part[..k]); } Ok(rest.drain(..n).collect())
}
pub fn answer(s: &mut TcpStream, code: u16, kind: &str, more: &str, body: &[u8]) -> io::Result<()> {
    let why = match code { 200 => "OK", 400 => "Bad Request", 403 => "Forbidden", 404 => "Not Found", 407 => "Proxy Authentication Required", 502 => "Bad Gateway", _ => "Error" };
    let mut b = format!("HTTP/1.1 {code} {why}\r\nContent-Type: {kind}\r\nContent-Length: {}\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n{more}\r\n", body.len()).into_bytes(); b.extend_from_slice(body); s.write_all(&b)
}
pub fn serve(mut s: TcpStream, d: &Desk) {
    let _ = s.set_nodelay(true); let _ = s.set_read_timeout(Some(Duration::from_secs(90))); let mut rest = Vec::new(); let mut asked = None;
    while let Ok(Some(mut a)) = read(&mut s, &mut rest) {
        let go_on = if a.method == "CONNECT" { proxy::tunnel(&mut s, &mut rest, &a, d) } else if a.target.starts_with("http://") { proxy::plain(&mut s, &mut rest, &mut a, d, &mut asked) } else { d.page(&mut s, &mut rest, &a).is_ok() && !a.head("connection").is_some_and(|c| c.eq_ignore_ascii_case("close")) };
        if !go_on { break; }
    }
}
