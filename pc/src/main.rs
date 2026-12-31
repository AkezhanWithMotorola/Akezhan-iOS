#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]
mod bytes;
mod decode;
mod engine;
mod library;
mod lyrics;
mod net;
mod player;
mod radio;
mod song;
mod soundcloud;
mod store;
mod ui;
mod youtube;

fn main() {
    if let Err(e) = ui::run() { eprintln!("AkeHook: {e}"); std::process::exit(1); }
}
