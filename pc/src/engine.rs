//! The C++ part, wrapped so that nobody can hold it wrong. See engine/akehook.h.
use std::ffi::{c_char, c_int, c_void, CString};
use std::sync::{Arc, Mutex, OnceLock};

#[repr(C)] pub struct RawTape { _p: [u8; 0] }
#[repr(C)] pub struct RawEngine { _p: [u8; 0] }
#[repr(C)] pub struct RawModel { _p: [u8; 0] }
#[repr(C)] pub struct RawEdge { _p: [u8; 0] }

#[repr(C)]
#[derive(Clone)]
pub struct Plan { pub start: f64, pub overlap: f64, pub cue: f64, pub enter: f64, pub speed: f64, pub beat: f64, pub gain: f64, pub style: c_int, pub matched: c_int, pub knobs: [[[f32; 129]; 4]; 2] }

#[repr(C)]
#[derive(Clone, Copy, Default, Debug)]
pub struct Status { pub song: u64, pub at: f64, pub playing: c_int, pub mixing: c_int, pub starving: c_int, pub ended: c_int, pub has_next: c_int, pub device: c_int, pub mix: f64, pub latency: f64, pub bass: f32, pub loud: f32 }

/// Tempo, key and mood of a song.
#[repr(C)]
#[derive(Clone, Copy, Debug)]
pub struct Tone { pub bpm: f64, pub tonic: c_int, pub minor: c_int, pub sure: f64, pub heard: c_int, pub style: [f32; 48], pub mood: [f32; 3] }

type Infer = extern "C" fn(*mut c_void, *const f32, *mut f32, *mut f32, *mut f32, *mut f32, *mut f32) -> c_int;

extern "C" {
    fn ak_tape_new(rate: u32, wide: c_int) -> *mut RawTape;
    fn ak_tape_free(t: *mut RawTape);
    fn ak_tape_push(t: *mut RawTape, s: *const f32, frames: u32);
    fn ak_tape_finish(t: *mut RawTape);
    fn ak_tape_finished(t: *const RawTape) -> c_int;
    fn ak_tape_ms(t: *const RawTape) -> f64;
    fn ak_tape_begins(t: *const RawTape) -> f64;
    fn ak_tape_forget(t: *mut RawTape, before: f64);
    fn ak_tape_restart(t: *mut RawTape, at: f64);
    fn ak_engine_new(rate: u32, speaker: c_int) -> *mut RawEngine;
    fn ak_engine_free(e: *mut RawEngine);
    fn ak_load(e: *mut RawEngine, t: *mut RawTape, song: u64, at: f64, play: c_int);
    fn ak_next(e: *mut RawEngine, t: *mut RawTape, song: u64, from: f64);
    fn ak_plan_set(e: *mut RawEngine, p: *const Plan);
    fn ak_play(e: *mut RawEngine, on: c_int);
    fn ak_seek(e: *mut RawEngine, at: f64);
    fn ak_volume(e: *mut RawEngine, v: f32, seconds: f32);
    fn ak_speed(e: *mut RawEngine, v: f32);
    fn ak_equalizer(e: *mut RawEngine, on: c_int, gains: *const f32, bass: f32);
    fn ak_say(e: *mut RawEngine, t: *mut RawTape, duck: f32);
    fn ak_saying(e: *const RawEngine) -> c_int;
    fn ak_status(e: *mut RawEngine, s: *mut Status);
    fn ak_bars(e: *mut RawEngine, bars: *mut f32, count: c_int);
    fn ak_render(e: *mut RawEngine, s: *mut f32, frames: u32);
    fn ak_devices(e: *mut RawEngine, names: *mut c_char, size: c_int) -> c_int;
    fn ak_device(e: *mut RawEngine, name: *const c_char);
    fn ak_model_new(json: *const c_char) -> *mut RawModel;
    fn ak_listen(t: *const RawTape, ending: c_int, m: *const RawModel, infer: Option<Infer>, user: *mut c_void) -> *mut RawEdge;
    fn ak_edge_free(e: *mut RawEdge);
    #[allow(dead_code)] fn ak_edge_about(e: *const RawEdge, bpm: *mut f64, bar: *mut f64, from: *mut f64, until: *mut f64, level: *mut f64, strong: *mut f64);
    fn ak_make_plan(m: *const RawModel, a: *const RawEdge, b: *const RawEdge, length: f64, next: f64, after: f64, to: *mut Plan);
    fn ak_tell_tone(t: *const RawTape, m: *const RawModel, infer: Option<Infer>, user: *mut c_void, to: *mut Tone) -> c_int;
    fn ak_pick(now: *const Tone, songs: *const Tone, count: c_int, m: *const RawModel) -> c_int;
    fn ak_together(a: *const Tone, b: *const Tone) -> c_int;
}

struct TapeBox(*mut RawTape);
unsafe impl Send for TapeBox {}
unsafe impl Sync for TapeBox {}
impl Drop for TapeBox { fn drop(&mut self) { unsafe { ak_tape_free(self.0) } } }

/// The decoded sound of a song. It grows while it is heard.
#[derive(Clone)]
pub struct Tape(Arc<TapeBox>);
impl Tape {
    pub fn new(rate: u32, wide: bool) -> Tape { Tape(Arc::new(TapeBox(unsafe { ak_tape_new(rate, wide as c_int) }))) }
    /// Only one thread at a time may push.
    pub fn push(&self, stereo: &[f32]) { unsafe { ak_tape_push(self.0 .0, stereo.as_ptr(), (stereo.len() / 2) as u32) } }
    pub fn finish(&self) { unsafe { ak_tape_finish(self.0 .0) } }
    pub fn finished(&self) -> bool { unsafe { ak_tape_finished(self.0 .0) != 0 } }
    pub fn ms(&self) -> f64 { unsafe { ak_tape_ms(self.0 .0) } }
    pub fn begins(&self) -> f64 { unsafe { ak_tape_begins(self.0 .0) } }
    pub fn forget(&self, before: f64) { unsafe { ak_tape_forget(self.0 .0, before) } }
    pub fn restart(&self, at: f64) { unsafe { ak_tape_restart(self.0 .0, at) } }
}

pub struct Engine(*mut RawEngine);
unsafe impl Send for Engine {}
unsafe impl Sync for Engine {}
impl Drop for Engine { fn drop(&mut self) { unsafe { ak_engine_free(self.0) } } }
impl Engine {
    pub fn new(speaker: bool) -> Engine { Engine(unsafe { ak_engine_new(0, speaker as c_int) }) }
    pub fn load(&self, t: Option<&Tape>, song: u64, at: f64, play: bool) { unsafe { ak_load(self.0, t.map_or(std::ptr::null_mut(), |t| t.0 .0), song, at, play as c_int) } }
    pub fn next(&self, t: Option<&Tape>, song: u64) { unsafe { ak_next(self.0, t.map_or(std::ptr::null_mut(), |t| t.0 .0), song, 0.0) } }
    pub fn plan(&self, p: Option<&Plan>) { unsafe { ak_plan_set(self.0, p.map_or(std::ptr::null(), |p| p)) } }
    pub fn play(&self, on: bool) { unsafe { ak_play(self.0, on as c_int) } }
    pub fn seek(&self, at: f64) { unsafe { ak_seek(self.0, at) } }
    pub fn volume(&self, v: f32, seconds: f32) { unsafe { ak_volume(self.0, v, seconds) } }
    pub fn speed(&self, v: f32) { unsafe { ak_speed(self.0, v) } }
    pub fn equalizer(&self, on: bool, gains: &[f32; 10], bass: f32) { unsafe { ak_equalizer(self.0, on as c_int, gains.as_ptr(), bass) } }
    pub fn say(&self, t: Option<&Tape>, duck: f32) { unsafe { ak_say(self.0, t.map_or(std::ptr::null_mut(), |t| t.0 .0), duck) } }
    pub fn saying(&self) -> bool { unsafe { ak_saying(self.0) != 0 } }
    pub fn status(&self) -> Status { let mut s = Status::default(); unsafe { ak_status(self.0, &mut s) }; s }
    /// Only from one thread: the bars fall slowly, and the engine remembers where they were.
    pub fn bars(&self, bars: &mut [f32]) { unsafe { ak_bars(self.0, bars.as_mut_ptr(), bars.len() as c_int) } }
    /// Sound for nobody but the caller; only for an engine without a speaker.
    #[allow(dead_code)]
    pub fn render(&self, frames: usize) -> Vec<f32> { let mut s = vec![0f32; frames * 2]; unsafe { ak_render(self.0, s.as_mut_ptr(), frames as u32) }; s }
    pub fn devices(&self) -> Vec<String> {
        let mut b = vec![0u8; 8192];
        unsafe { ak_devices(self.0, b.as_mut_ptr() as *mut c_char, b.len() as c_int) };
        let end = b.iter().position(|x| *x == 0).unwrap_or(0);
        String::from_utf8_lossy(&b[..end]).lines().map(str::to_owned).filter(|l| !l.is_empty()).collect()
    }
    pub fn device(&self, name: &str) { let n = CString::new(name).unwrap_or_default(); unsafe { ak_device(self.0, if name.is_empty() { std::ptr::null() } else { n.as_ptr() }) } }
}

/// What was heard at one end of a song.
pub struct Edge(*mut RawEdge);
unsafe impl Send for Edge {}
unsafe impl Sync for Edge {}
impl Drop for Edge { fn drop(&mut self) { unsafe { ak_edge_free(self.0) } } }
impl Edge { #[allow(dead_code)] pub fn bpm(&self) -> f64 { let mut x = [0f64; 6]; unsafe { let p = x.as_mut_ptr(); ak_edge_about(self.0, p, p.add(1), p.add(2), p.add(3), p.add(4), p.add(5)) }; x[0] } }

static MODEL: &str = include_str!("../../app/src/main/assets/automix/mixingbyakezhan.json");
static NETWORK: &[u8] = include_bytes!("../../app/src/main/assets/automix/mixingbyakezhan.onnx");

/// mixingbyakezhan: the same two networks as on the phone. The big one runs in Rust, by tract.
pub struct Ears { model: *mut RawModel, net: OnceLock<Option<Net>>, busy: Mutex<()> }
unsafe impl Send for Ears {}
unsafe impl Sync for Ears {}
type Net = std::sync::Arc<tract_onnx::prelude::TypedRunnableModel>;

impl Ears {
    pub fn get() -> &'static Ears {
        static EARS: OnceLock<Ears> = OnceLock::new();
        EARS.get_or_init(|| { let j = CString::new(MODEL).expect("no zero in the model"); Ears { model: unsafe { ak_model_new(j.as_ptr()) }, net: OnceLock::new(), busy: Mutex::new(()) } })
    }
    fn net(&self) -> Option<&Net> { self.net.get_or_init(|| load().map_err(|e| eprintln!("no ears: {e}")).ok()).as_ref() }
    extern "C" fn infer(user: *mut c_void, sheet: *const f32, beat: *mut f32, down: *mut f32, voice: *mut f32, style: *mut f32, mood: *mut f32) -> c_int {
        let ears = unsafe { &*(user as *const Ears) };
        std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| -> Option<()> {
            use tract_onnx::prelude::*;
            let x = unsafe { std::slice::from_raw_parts(sheet, 1500 * 128) };
            let t: Tensor = tract_ndarray::Array3::from_shape_vec((1, 1500, 128), x.to_vec()).ok()?.into();
            let said = ears.net()?.run(tvec!(t.into())).ok()?;
            for (i, (to, len)) in [(beat, 1500), (down, 1500), (voice, 187), (style, 48), (mood, 3)].into_iter().enumerate() {
                let v = said.get(i)?.to_plain_array_view::<f32>().ok()?;
                for (k, x) in v.iter().take(len).enumerate() { unsafe { *to.add(k) = *x } }
            }
            Some(())
        })).ok().flatten().is_some() as c_int
    }
    /// @param quick without the big network, when there is no time for it.
    pub fn listen(&self, t: &Tape, ending: bool, quick: bool) -> Option<Edge> {
        let _one = if quick { None } else { Some(self.busy.lock().unwrap_or_else(|e| e.into_inner())) };
        let e = unsafe { ak_listen(t.0 .0, ending as c_int, self.model, if quick { None } else { Some(Self::infer) }, self as *const _ as *mut c_void) };
        (!e.is_null()).then_some(Edge(e))
    }
    pub fn plan(&self, a: Option<&Edge>, b: Option<&Edge>, length: f64, next: f64, after: f64) -> Plan {
        let mut p: Plan = unsafe { std::mem::zeroed() };
        unsafe { ak_make_plan(self.model, a.map_or(std::ptr::null(), |e| e.0), b.map_or(std::ptr::null(), |e| e.0), length, next, after, &mut p) }; p
    }
    pub fn tone(&self, t: &Tape) -> Option<Tone> {
        let _one = self.busy.lock().unwrap_or_else(|e| e.into_inner());
        let mut x: Tone = unsafe { std::mem::zeroed() };
        (unsafe { ak_tell_tone(t.0 .0, self.model, Some(Self::infer), self as *const _ as *mut c_void, &mut x) } != 0).then_some(x)
    }
    pub fn pick(&self, now: &Tone, songs: &[Tone]) -> Option<usize> { let i = unsafe { ak_pick(now, songs.as_ptr(), songs.len() as c_int, self.model) }; (i >= 0).then_some(i as usize) }
}
pub fn together(a: &Tone, b: &Tone) -> bool { unsafe { ak_together(a, b) != 0 } }

fn load() -> tract_onnx::prelude::TractResult<Net> {
    use tract_onnx::prelude::*;
    tract_onnx::onnx().model_for_read(&mut std::io::Cursor::new(NETWORK))?.with_input_fact(0, f32::fact([1, 1500, 128]).into())?.into_optimized()?.into_runnable()
}

impl Tone {
    pub fn key(&self) -> Option<String> {
        if self.tonic < 0 || self.sure < 0.5 { return None; }
        const N: [&str; 12] = ["C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B"];
        Some(format!("{}{}", N[self.tonic as usize % 12], if self.minor != 0 { "m" } else { "" }))
    }
    pub fn save(&self) -> Vec<f64> { let mut v = vec![self.bpm, self.tonic as f64, self.minor as f64, self.sure, self.heard as f64]; v.extend(self.style.iter().chain(&self.mood).map(|x| (*x as f64 * 1e4).round() / 1e4)); v }
    pub fn load(v: &[f64]) -> Option<Tone> {
        if v.len() != 56 { return None; }
        let mut t = Tone { bpm: v[0], tonic: v[1] as c_int, minor: v[2] as c_int, sure: v[3], heard: v[4] as c_int, style: [0.0; 48], mood: [0.0; 3] };
        for i in 0..48 { t.style[i] = v[5 + i] as f32 } for i in 0..3 { t.mood[i] = v[53 + i] as f32 }
        Some(t)
    }
}
