//! Talks to the network. Whoever asks is a browser like any other: nothing about the listener is told.
use serde_json::Value;
use std::sync::OnceLock;
use std::time::Duration;

pub const BROWSER: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36";
pub type Answer<T> = Result<T, String>;

pub fn agent() -> &'static ureq::Agent {
    static A: OnceLock<ureq::Agent> = OnceLock::new();
    A.get_or_init(|| {
        let tls = ureq::tls::TlsConfig::builder().root_certs(ureq::tls::RootCerts::PlatformVerifier).build();
        ureq::Agent::config_builder().tls_config(tls).timeout_connect(Some(Duration::from_secs(8))).timeout_recv_response(Some(Duration::from_secs(15))).timeout_global(Some(Duration::from_secs(180))).http_status_as_error(false).build().new_agent()
    })
}

pub fn get(url: &str, headers: &[(&str, &str)]) -> Answer<(u16, Vec<u8>)> {
    let mut q = agent().get(url);
    if !headers.iter().any(|h| h.0.eq_ignore_ascii_case("user-agent")) { q = q.header("User-Agent", BROWSER); }
    for (k, v) in headers { q = q.header(*k, *v); }
    let mut r = q.call().map_err(|e| e.to_string())?;
    let code = r.status().as_u16();
    let body = r.body_mut().with_config().limit(400 << 20).read_to_vec().map_err(|e| e.to_string())?;
    Ok((code, body))
}
pub fn bytes(url: &str, headers: &[(&str, &str)]) -> Answer<Vec<u8>> { let (c, b) = get(url, headers)?; if (200..300).contains(&c) { Ok(b) } else { Err(format!("HTTP {c}")) } }
pub fn text(url: &str, headers: &[(&str, &str)]) -> Answer<String> { Ok(String::from_utf8_lossy(&bytes(url, headers)?).into_owned()) }
pub fn json(url: &str, headers: &[(&str, &str)]) -> Answer<Value> { serde_json::from_slice(&bytes(url, headers)?).map_err(|e| e.to_string()) }
pub fn post(url: &str, headers: &[(&str, &str)], body: &Value) -> Answer<Value> {
    let mut q = agent().post(url).header("Content-Type", "application/json");
    if !headers.iter().any(|h| h.0.eq_ignore_ascii_case("user-agent")) { q = q.header("User-Agent", BROWSER); }
    for (k, v) in headers { q = q.header(*k, *v); }
    let mut r = q.send(body.to_string()).map_err(|e| e.to_string())?;
    let code = r.status().as_u16();
    let b = r.body_mut().with_config().limit(64 << 20).read_to_vec().map_err(|e| e.to_string())?;
    if !(200..300).contains(&code) { return Err(format!("HTTP {code}")); }
    serde_json::from_slice(&b).map_err(|e| e.to_string())
}
pub fn escape(s: &str) -> String { s.bytes().map(|b| if b.is_ascii_alphanumeric() || b"-_.~".contains(&b) { (b as char).to_string() } else { format!("%{b:02X}") }).collect() }
/// An address in a playlist, seen from the playlist.
pub fn join(base: &str, to: &str) -> String {
    if to.starts_with("http://") || to.starts_with("https://") { return to.to_owned(); }
    let root = base.find("://").and_then(|i| base[i + 3..].find('/').map(|k| i + 3 + k)).unwrap_or(base.len());
    if to.starts_with("//") { return format!("https:{to}"); }
    if to.starts_with('/') { return format!("{}{to}", &base[..root]); }
    let path = base.split(['?', '#']).next().unwrap_or(base);
    format!("{}/{to}", &path[..path.rfind('/').unwrap_or(path.len())])
}
