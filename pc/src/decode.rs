//! Turns files and streams into sound on a tape.
use crate::{bytes::Stream, engine::Tape};
use std::path::Path;
use std::sync::{atomic::{AtomicBool, AtomicI64, Ordering}, Arc};
use std::time::Duration;
use symphonia::core::{audio::sample::Sample, codecs::audio::{AudioDecoder, AudioDecoderOptions}, errors::Error, formats::{probe::Hint, FormatOptions, FormatReader, SeekMode, SeekTo, TrackType}, io::{MediaSource, MediaSourceStream}, meta::MetadataOptions, units::Time};

/// Songs longer than that are not kept whole.
const LONG: f64 = 40.0 * 60_000.0;
/// How far ahead of the listener a long one is decoded, and how much behind them stays.
const AHEAD: f64 = 10.0 * 60_000.0;

/// A song on its way to the tape.
pub struct Job { pub tape: Tape, pub ms: Option<f64>, pub form: String, pub stop: Arc<AtomicBool>, seek: Arc<AtomicI64>, heard: Arc<AtomicI64>, long: bool }
impl Drop for Job { fn drop(&mut self) { self.stop.store(true, Ordering::Relaxed); } }
impl Job {
    /// Tells where the listener is, so that a long recording is there when it is needed.
    pub fn follows(&self, at: f64) { self.heard.store(at as i64, Ordering::Relaxed); }
    /// Makes sure that [at] will be on the tape.
    pub fn jump(&self, at: f64) { self.heard.store(at as i64, Ordering::Relaxed); if self.long && (at < self.tape.begins() || at > self.tape.ms() + 3000.0) { self.seek.store(at as i64, Ordering::Relaxed); } }
}

struct Open { format: Box<dyn FormatReader>, decoder: Box<dyn AudioDecoder>, track: u32, ms: Option<f64>, form: String, wide: bool, base: Option<symphonia::core::units::TimeBase> }

fn open(source: Box<dyn MediaSource>, end: &str) -> Result<Open, String> {
    let mut hint = Hint::new(); if !end.is_empty() { hint.with_extension(end); }
    let stream = MediaSourceStream::new(source, Default::default());
    let format = symphonia::default::get_probe().probe(&hint, stream, FormatOptions::default(), MetadataOptions::default()).map_err(|e| e.to_string())?;
    let track = format.default_track(TrackType::Audio).or_else(|| format.first_track(TrackType::Audio)).ok_or("no sound in it")?;
    let p = track.codec_params.as_ref().and_then(|p| p.audio()).ok_or("no sound in it")?.clone();
    let mut o = AudioDecoderOptions::default(); o.gapless = true;
    let decoder = symphonia::default::get_codecs().make_audio_decoder(&p, &o).map_err(|e| e.to_string())?;
    let rate = p.sample_rate.unwrap_or(44100); let bits = p.bits_per_sample.unwrap_or(16);
    let ms = track.num_frames.map(|n| n as f64 * 1000.0 / rate as f64).or_else(|| Some(track.time_base?.calc_duration(track.duration?)?.as_secs_f64() * 1000.0)).filter(|x| *x > 0.0);
    let name = symphonia::default::get_codecs().get_audio_decoder(p.codec).map(|c| c.codec.info.short_name.to_uppercase()).unwrap_or_default();
    let form = if bits > 16 || rate > 48000 { format!("{name} {bits}/{}", rate as f32 / 1000.0) } else { name };
    Ok(Open { track: track.id, base: track.time_base, ms, form, wide: bits > 16, decoder, format })
}

/// Mixes whatever there is down to two channels.
fn two(all: &[f32], channels: usize, to: &mut Vec<f32>) {
    to.clear();
    match channels {
        0 => {} 1 => for x in all { to.push(*x); to.push(*x); }, 2 => to.extend_from_slice(all),
        n => for f in all.chunks_exact(n) { let c = f[2] * 0.707; let (mut l, mut r) = (f[0] + c, f[1] + c); for (i, x) in f.iter().enumerate().skip(4) { if i % 2 == 0 { l += x * 0.6 } else { r += x * 0.6 } } to.push(l * 0.7); to.push(r * 0.7); }
    }
}

pub fn file(path: &Path) -> Result<Job, String> { let f = std::fs::File::open(path).map_err(|e| e.to_string())?; start(Box::new(f), &path.extension().unwrap_or_default().to_string_lossy(), Default::default()) }
pub fn stream(s: Stream, stop: Arc<AtomicBool>) -> Result<Job, String> { let watch = s.clone(); start(Box::new(s), "", stop).map_err(|e| watch.failed().unwrap_or(e)) }

fn start(source: Box<dyn MediaSource>, end: &str, stop: Arc<AtomicBool>) -> Result<Job, String> {
    let mut o = open(source, end)?;
    // The first piece tells the true rate: some files say another one than they have.
    let mut sound = Vec::new(); let mut stereo = Vec::new();
    let rate;
    loop { match step(&mut o, &mut sound)? { Some((r, n, _)) => if !sound.is_empty() { rate = r; two(&sound, n, &mut stereo); break; }, None => return Err("nothing to hear".into()) } }
    let tape = Tape::new(rate, o.wide); tape.push(&stereo);
    let job = Job { tape: tape.clone(), ms: o.ms, form: o.form.clone(), stop: stop.clone(), seek: Arc::new(AtomicI64::new(-1)), heard: Default::default(), long: o.ms.is_some_and(|m| m > LONG) };
    let (seek, heard, long) = (job.seek.clone(), job.heard.clone(), job.long);
    std::thread::Builder::new().name("decode".into()).spawn(move || {
        let mut skip = 0f64;
        while !stop.load(Ordering::Relaxed) {
            let wanted = seek.swap(-1, Ordering::Relaxed);
            if wanted >= 0 {
                let t = Time::try_from_secs_f64(wanted as f64 / 1000.0).unwrap_or(Time::ZERO);
                if let Ok(at) = o.format.seek(SeekMode::Accurate, SeekTo::Time { time: t, track_id: Some(o.track) }) {
                    o.decoder.reset();
                    let truly = o.base.and_then(|b| b.calc_time(at.actual_ts)).map(|t| t.as_secs_f64() * 1000.0).unwrap_or(wanted as f64);
                    skip = (wanted as f64 - truly).max(0.0); tape.restart(wanted as f64);
                }
            }
            if long {
                let at = heard.load(Ordering::Relaxed) as f64; tape.forget(at - 60_000.0);
                if tape.finished() || tape.ms() > at + AHEAD { std::thread::sleep(Duration::from_millis(100)); continue; }
            }
            match step(&mut o, &mut sound) {
                Ok(Some((r, n, _))) => {
                    if r != rate { continue; }
                    two(&sound, n, &mut stereo);
                    let cut = ((skip * rate as f64 / 1000.0) as usize).min(stereo.len() / 2); skip -= cut as f64 * 1000.0 / rate as f64; if skip < 0.05 { skip = 0.0; }
                    tape.push(&stereo[cut * 2..]);
                }
                Ok(None) | Err(_) => { tape.finish(); if !long { break; } }
            }
        }
        if !long { tape.finish(); }
    }).map_err(|e| e.to_string())?;
    Ok(job)
}

/// The next piece: its rate and how many channels it has. A broken piece is left out.
fn step(o: &mut Open, to: &mut Vec<f32>) -> Result<Option<(u32, usize, ())>, String> {
    let mut broken = 0;
    loop {
        let p = match o.format.next_packet() { Ok(Some(p)) => p, Ok(None) => return Ok(None), Err(Error::ResetRequired) => return Ok(None), Err(Error::IoError(e)) if e.kind() == std::io::ErrorKind::UnexpectedEof => return Ok(None), Err(Error::DecodeError(_)) if broken < 50 => { broken += 1; continue } Err(e) => return Err(e.to_string()) };
        if p.track_id != o.track { continue; }
        match o.decoder.decode(&p) {
            Ok(b) => { let (r, n) = (b.spec().rate(), b.spec().channels().count()); b.copy_to_vec_interleaved::<f32>(to); return Ok(Some((r, n, ()))); }
            Err(Error::DecodeError(_) | Error::IoError(_)) if broken < 200 => broken += 1,
            Err(e) => return Err(e.to_string()),
        }
    }
}

/// Forty seconds from the middle of a file, for whoever wants to know its tempo and key.
pub fn middle(path: &Path) -> Option<Tape> {
    let mut o = open(Box::new(std::fs::File::open(path).ok()?), &path.extension().unwrap_or_default().to_string_lossy()).ok()?;
    let ms = o.ms?; let from = (ms / 2.0 - 20_000.0).max(0.0);
    if from > 0.0 { o.format.seek(SeekMode::Coarse, SeekTo::Time { time: Time::try_from_secs_f64(from / 1000.0)?, track_id: Some(o.track) }).ok()?; o.decoder.reset(); }
    let (mut tape, mut all, mut stereo): (Option<Tape>, _, _) = (None, Vec::new(), Vec::new());
    while tape.as_ref().is_none_or(|t| t.ms() < 40_000.0) { let Ok(Some((r, n, _))) = step(&mut o, &mut all) else { break }; two(&all, n, &mut stereo); tape.get_or_insert_with(|| Tape::new(r, false)).push(&stereo); }
    let t = tape?; t.finish(); Some(t)
}
const _: f32 = <f32 as Sample>::MID;
/// A short piece out of memory, all of it.
pub fn piece(b: &'static [u8]) -> Option<Tape> {
    let mut o = open(Box::new(std::io::Cursor::new(b)), "ogg").ok()?; let (mut tape, mut all, mut stereo): (Option<Tape>, _, _) = (None, Vec::new(), Vec::new());
    while let Ok(Some((r, n, _))) = step(&mut o, &mut all) { two(&all, n, &mut stereo); tape.get_or_insert_with(|| Tape::new(r, false)).push(&stereo); }
    let t = tape?; t.finish(); Some(t)
}
#[cfg(test)]
mod tests {
    use super::*;
    use crate::bytes::Address;
    use std::{io::{Read, Write}, net::TcpListener};
    /// A small server which gives pieces of the files of a folder, as those of the big sites do.
    fn serve(dir: std::path::PathBuf) -> String {
        let l = TcpListener::bind("127.0.0.1:0").unwrap(); let at = format!("http://{}", l.local_addr().unwrap());
        std::thread::spawn(move || for s in l.incoming().flatten() { let dir = dir.clone(); std::thread::spawn(move || { let mut s = s; let mut b = [0u8; 4096]; let n = s.read(&mut b).unwrap_or(0); let q = String::from_utf8_lossy(&b[..n]).to_string(); let name = q.split_whitespace().nth(1).unwrap_or("/").trim_start_matches('/').to_owned(); let Ok(f) = std::fs::read(dir.join(name)) else { let _ = s.write_all(b"HTTP/1.1 404 No\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"); return };
            let r = q.lines().find_map(|l| l.to_lowercase().strip_prefix("range: bytes=").map(str::to_owned)).and_then(|r| { let (a, b) = r.split_once('-')?; Some((a.trim().parse::<usize>().ok()?, b.trim().parse::<usize>().ok()?)) });
            let (head, body) = match r { Some((a, z)) => { let z = z.min(f.len() - 1); (format!("HTTP/1.1 206 Part\r\nContent-Range: bytes {a}-{z}/{}\r\n", f.len()), &f[a..=z]) } None => ("HTTP/1.1 200 OK\r\n".to_owned(), &f[..]) }; let _ = s.write_all(format!("{head}Content-Length: {}\r\nConnection: close\r\n\r\n", body.len()).as_bytes()); let _ = s.write_all(body); }); }); at
    }
    /// AKEHOOK_STREAMS is a folder with whole.m4a, parts.mp4 (fragments), list.m3u8 (transport stream) and mp3.m3u8, each of the same hundred seconds.
    #[test] #[ignore = "needs files made with ffmpeg"] fn streams_play() {
        let at = serve(std::env::var_os("AKEHOOK_STREAMS").unwrap().into());
        for (name, list) in [("whole.m4a", false), ("parts.mp4", false), ("list.m3u8", true), ("mp3.m3u8", true), ("whole.mp3", false)] {
            let url = format!("{at}/{name}"); let stop = Arc::new(AtomicBool::new(false)); let a = if list { Address::Playlist { url, headers: vec![] } } else { Address::File { url, headers: vec![] } };
            let t = std::time::Instant::now(); let j = stream(Stream::open(a, stop.clone(), || None), stop).unwrap_or_else(|e| panic!("{name}: {e}")); let first = t.elapsed(); while !j.tape.finished() { std::thread::sleep(Duration::from_millis(5)); assert!(t.elapsed().as_secs() < 20, "{name}"); }
            println!("{name}: {} {:?} first after {first:?}, whole after {:?}, {} ms", j.form, j.ms, t.elapsed(), j.tape.ms()); assert!((j.tape.ms() - 100_000.0).abs() < 120.0, "{name} {}", j.tape.ms());
        }
        let stop = Arc::new(AtomicBool::new(false)); assert!(stream(Stream::open(Address::File { url: format!("{at}/none"), headers: vec![] }, stop.clone(), || None), stop).is_err());
    }
}
