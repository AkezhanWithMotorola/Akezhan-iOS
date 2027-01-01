//! Runs inside the Void Linux container of AkeHook. Everything the app wants from the network goes through here.
mod api;
mod http;
mod proxy;

fn main() {
    let port: u16 = std::env::var("AKEHOOK_PORT").ok().and_then(|p| p.parse().ok()).unwrap_or(0);
    // The word which only the app knows: other apps on the phone reach this address, too.
    let word = std::env::var("AKEHOOK_WORD").unwrap_or_default();
    if word.len() < 16 { eprintln!("AKEHOOK_WORD is missing or too short"); std::process::exit(2); }
    let server = match std::net::TcpListener::bind(("127.0.0.1", port)) { Ok(s) => s, Err(e) => { eprintln!("no port: {e}"); std::process::exit(3); } };
    println!("READY {}", server.local_addr().map(|a| a.port()).unwrap_or(0));
    use std::io::Write; let _ = std::io::stdout().flush();
    // When the app goes away its end of the pipe closes, and the container goes, too.
    std::thread::spawn(|| { let mut b = [0u8; 64]; loop { match std::io::Read::read(&mut std::io::stdin(), &mut b) { Ok(0) | Err(_) => std::process::exit(0), Ok(_) => {} } } });
    let desk = std::sync::Arc::new(api::Desk::new(word));
    for s in server.incoming().flatten() { let d = desk.clone(); let _ = std::thread::Builder::new().stack_size(512 << 10).spawn(move || http::serve(s, &d)); }
}
