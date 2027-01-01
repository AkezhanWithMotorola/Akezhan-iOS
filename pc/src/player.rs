//! What plays, what comes next, and how one goes over into the other. A thread of its own keeps an eye on it, whether the window is open or not.
use crate::{bytes::{Address, Stream}, decode::{self, Job}, engine::{together, Ears, Edge, Engine, Status, Tape, Tone}, net::Answer, song::{Place, Song}, soundcloud, store::{self, Repeat, Settings}, youtube};
use std::{collections::HashMap, path::PathBuf, sync::{atomic::{AtomicBool, AtomicU64, Ordering}, mpsc, Arc, Mutex, MutexGuard}, time::{Duration, Instant}};

/// One place in the queue. The same song may stand in it twice.
#[derive(Clone)] pub struct Entry { pub key: u64, pub song: Song, /** The listener put it there: it is not moved. */ pub chosen: bool }
struct Loaded { key: u64, job: Job }
struct Heard { a: u64, b: u64, ending: Option<Arc<Edge>>, begin: Option<Arc<Edge>>, last: bool }

#[derive(Default)]
struct Inside {
    queue: Vec<Entry>, at: Option<usize>, now: Option<Loaded>, next: Option<Loaded>, loading: Option<u64>, loading_next: Option<u64>, failed: HashMap<u64, u32>,
    heard: Option<Heard>, listening: bool, planned: bool, mark: Option<(f64, f64)>, tones: HashMap<String, Option<Tone>>, picked: Option<u64>, picking: bool,
    settings: Settings, wants: bool, sleep: Option<(Instant, Duration)>, fading: bool, notices: Vec<String>, filling: bool, played: Vec<Song>, error_run: u32, before: Vec<Song>, start_at: f64,
    /// The number under which the song which plays comes once more.
    again: Option<u64>,
}
/// What the window shows. Made anew whenever it is asked for.
#[derive(Clone, Default)]
pub struct View { pub song: Option<Song>, pub key: u64, pub at: f64, pub ms: f64, pub playing: bool, pub loading: bool, pub mixing: bool, pub mark: Option<(f64, f64)>, pub form: String, pub tone: Option<Tone>, pub sleep: Option<(f64, f64)>, pub bass: f32, pub speaker: bool }

pub struct Player { pub engine: Engine, inside: Mutex<Inside>, keys: AtomicU64, say: mpsc::Sender<Told>, quit: AtomicBool, rng: AtomicU64, pub library: Mutex<Arc<Vec<Song>>> }
enum Told { Ready(u64, Answer<Job>), Edges(Heard), Tone(String, Option<Tone>), Picked, More(Vec<Song>) }

impl Player {
    pub fn new(settings: Settings, speaker: bool) -> Arc<Player> {
        let (say, ears) = mpsc::channel(); let engine = Engine::new(speaker);
        let seed = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_nanos() as u64).unwrap_or(1) | 1;
        let tones: HashMap<String, Vec<f64>> = store::load("tones.json");
        let p = Arc::new(Player { engine, inside: Mutex::new(Inside { tones: tones.iter().map(|(k, v)| (k.clone(), Tone::load(v))).collect(), ..Default::default() }), keys: AtomicU64::new(1), say, quit: AtomicBool::new(false), rng: AtomicU64::new(seed), library: Default::default() });
        if !settings.device.is_empty() { p.engine.device(&settings.device); }
        p.set(settings);
        let w = Arc::downgrade(&p);
        std::thread::Builder::new().name("player".into()).spawn(move || while let Some(p) = w.upgrade() { if p.quit.load(Ordering::Relaxed) { break; } while let Ok(t) = ears.try_recv() { p.told(t); } p.tick(); drop(p); std::thread::sleep(Duration::from_millis(40)); }).expect("a thread");
        p
    }
    fn lock(&self) -> MutexGuard<'_, Inside> { self.inside.lock().unwrap_or_else(|e| e.into_inner()) }
    pub fn leave(&self) { self.quit.store(true, Ordering::Relaxed); let i = self.lock(); let t: HashMap<&String, Vec<f64>> = i.tones.iter().filter_map(|(k, v)| Some((k, v.as_ref()?.save()))).collect(); store::save("tones.json", &t); }
    fn random(&self, n: usize) -> usize { let mut x = self.rng.load(Ordering::Relaxed); x ^= x << 13; x ^= x >> 7; x ^= x << 17; self.rng.store(x, Ordering::Relaxed); (x % n.max(1) as u64) as usize }
    fn entry(&self, song: Song, chosen: bool) -> Entry { Entry { key: self.keys.fetch_add(1, Ordering::Relaxed), song, chosen } }
    fn mix_up(&self, all: &mut [Entry]) { for i in (1..all.len()).rev() { all.swap(i, self.random(i + 1)); } }

    /// Takes over what was changed in the settings.
    pub fn set(&self, s: Settings) {
        let mut i = self.lock(); let old = std::mem::replace(&mut i.settings, s.clone());
        if !i.fading { self.engine.volume(s.volume, 0.05); } self.engine.speed(s.speed); self.engine.equalizer(s.eq, &s.gains, s.bass);
        if old.device != s.device { self.engine.device(&s.device); }
        if old.shuffle != s.shuffle { let from = i.at.map_or(0, |a| a + 1); if s.shuffle { i.before = i.queue.iter().map(|e| e.song.clone()).collect(); let mut rest = i.queue.split_off(from); self.mix_up(&mut rest); i.queue.extend(rest); }
            // Back to the order in which they were given.
            else { let order: HashMap<String, usize> = i.before.iter().enumerate().map(|(n, s)| (s.id.clone(), n)).collect(); let here = i.at.and_then(|a| order.get(&i.queue[a].song.id).copied()).unwrap_or(0); let mut rest = i.queue.split_off(from); rest.sort_by_key(|e| { let n = order.get(&e.song.id).copied().unwrap_or(usize::MAX); (n < here, n) }); i.queue.extend(rest); } self.changed(&mut i); }
        if old.repeat != s.repeat { self.changed(&mut i); }
        if old.automix != s.automix || old.speed != s.speed { i.planned = false; i.mark = None; if !s.automix || s.speed != 1.0 { self.engine.plan(None); } }
    }

    pub fn play(&self, songs: &[Song], from: usize) {
        if songs.is_empty() { return; }
        let mut i = self.lock(); let from = from.min(songs.len() - 1); i.before = songs.to_vec(); let mut q: Vec<Entry> = songs.iter().map(|s| self.entry(s.clone(), false)).collect(); let mut at = from;
        if i.settings.shuffle { q.swap(0, from); self.mix_up(&mut q[1..]); at = 0; }
        i.queue = q; i.failed.clear(); i.error_run = 0; self.go(&mut i, at, 0.0, true);
    }
    pub fn shuffle(&self, songs: &[Song]) { if songs.is_empty() { return; } let n = self.random(songs.len()); let mut all = songs.to_vec(); all.swap(0, n); for k in (2..all.len()).rev() { let j = 1 + self.random(k); all.swap(k, j); } self.play(&all, 0); }
    /// As it was when the program was closed, but silent.
    pub fn restore(&self, songs: Vec<Song>, at: usize, ms: f64) { if songs.is_empty() { return; } let mut i = self.lock(); i.before = songs.clone(); i.queue = songs.into_iter().map(|s| self.entry(s, false)).collect(); let at = at.min(i.queue.len() - 1); self.go(&mut i, at, ms, false); }
    pub fn play_next(&self, s: Song) { let mut i = self.lock(); let e = self.entry(s, true); if i.at.is_none() { i.queue = vec![e]; return self.go(&mut i, 0, 0.0, true); } let mut k = i.at.unwrap() + 1; while i.queue.get(k).is_some_and(|e| e.chosen) { k += 1; } i.queue.insert(k, e); self.changed(&mut i); }
    pub fn play_last(&self, s: Song) { let mut i = self.lock(); let e = self.entry(s, true); if i.at.is_none() { i.queue = vec![e]; return self.go(&mut i, 0, 0.0, true); } i.queue.push(e); self.changed(&mut i); }
    pub fn jump(&self, key: u64) { let mut i = self.lock(); if let Some(k) = i.queue.iter().position(|e| e.key == key) { i.failed.clear(); self.go(&mut i, k, 0.0, true); } }
    pub fn remove(&self, key: u64) { let mut i = self.lock(); if let Some(k) = i.queue.iter().position(|e| e.key == key) { if i.at == Some(k) { return; } i.queue.remove(k); if let Some(a) = i.at { if k < a { i.at = Some(a - 1); } } self.changed(&mut i); } }
    pub fn shift(&self, key: u64, to: usize) { let mut i = self.lock(); let Some(a) = i.at else { return }; if let Some(k) = i.queue.iter().position(|e| e.key == key) { if k <= a { return; } let mut e = i.queue.remove(k); e.chosen = true; let to = (a + 1 + to).min(i.queue.len()); i.queue.insert(to, e); self.changed(&mut i); } }
    pub fn clear_rest(&self) { let mut i = self.lock(); let k = i.at.map_or(0, |a| a + 1); i.queue.truncate(k); self.changed(&mut i); }
    pub fn queue(&self) -> (Vec<Entry>, Option<usize>) { let i = self.lock(); (i.queue.clone(), i.at) }
    pub fn toggle(&self) { let on = !self.lock().wants; self.run(on); }
    pub fn run(&self, on: bool) { let mut i = self.lock(); if i.queue.is_empty() { return; } if on && i.now.is_none() && i.loading.is_none() { let a = i.at.unwrap_or(0); return self.go(&mut i, a, 0.0, true); } let s = self.engine.status(); if on && s.ended != 0 { let a = i.at.unwrap_or(0); return self.go(&mut i, a, 0.0, true); } i.wants = on; self.engine.play(on); }
    pub fn forward(&self) { let mut i = self.lock(); let Some(a) = i.at else { return }; if a + 1 < i.queue.len() { self.go(&mut i, a + 1, 0.0, true) } else if i.settings.repeat != Repeat::Off || i.settings.shuffle { self.go(&mut i, 0, 0.0, true) } }
    pub fn back(&self) { let s = self.engine.status(); let mut i = self.lock(); let Some(a) = i.at else { return }; if s.at > 4000.0 || a == 0 { drop(i); self.seek(0.0) } else { self.go(&mut i, a - 1, 0.0, true) } }
    pub fn seek(&self, ms: f64) { let mut i = self.lock(); let s = self.engine.status(); if s.ended != 0 { let a = i.at.unwrap_or(0); return self.go(&mut i, a, ms, true); } let ms = i.now.as_ref().and_then(|n| n.job.ms).map_or(ms, |l| ms.min(l - 500.0)).max(0.0); if let Some(n) = &i.now { n.job.jump(ms); } i.planned = false; i.mark = None; self.engine.plan(None); self.engine.seek(ms); }
    pub fn sleep(&self, minutes: Option<f64>) { let mut i = self.lock(); if i.fading { i.fading = false; self.engine.volume(i.settings.volume, 0.3); } i.sleep = minutes.map(|m| { let d = Duration::from_secs_f64(m * 60.0); (Instant::now() + d, d) }); }
    pub fn notices(&self) -> Vec<String> { std::mem::take(&mut self.lock().notices) }
    /// Songs which began to play since this was asked the last time.
    pub fn played(&self) -> Vec<Song> { std::mem::take(&mut self.lock().played) }
    pub fn view(&self) -> View {
        let i = self.lock(); let s = self.engine.status(); let Some(e) = i.at.and_then(|a| i.queue.get(a)) else { return View { speaker: s.device != 0, sleep: left(&i), ..Default::default() } };
        let n = i.now.as_ref().filter(|n| n.key == e.key); let here = s.song == e.key;
        View { ms: n.and_then(|n| n.job.ms.or_else(|| n.job.tape.finished().then(|| n.job.tape.ms()))).unwrap_or(e.song.ms), at: if here { (s.at - if s.playing != 0 { s.latency } else { 0.0 }).max(0.0) } else { i.start_at }, playing: i.wants, loading: i.loading.is_some() || here && s.starving != 0 && i.wants, mixing: s.mixing != 0, mark: i.mark, form: n.map(|n| n.job.form.clone()).filter(|_| !e.song.local()).unwrap_or_else(|| e.song.form.clone()), tone: i.tones.get(&e.song.id).copied().flatten(), sleep: left(&i), bass: s.bass, speaker: s.device != 0, key: e.key, song: Some(e.song.clone()) }
    }

    /// The queue behind the song which plays is another one now.
    fn changed(&self, i: &mut Inside) { let want = self.follows(i).map(|e| e.0); if i.next.as_ref().map(|n| n.key) != want { i.loading_next = None; if i.next.take().is_some() { self.engine.next(None, 0); } i.heard = None; i.planned = false; i.mark = None; } }
    /// What comes next, and its number.
    fn follows(&self, i: &mut Inside) -> Option<(u64, Song)> {
        let a = i.at?; let e = if i.settings.repeat == Repeat::One { i.queue.get(a) } else { i.queue.get(a + 1).or_else(|| if i.settings.repeat == Repeat::All { i.queue.first() } else { None }) }?.clone();
        // The very same place once more needs a number of its own.
        if e.key == i.queue[a].key { let k = *i.again.get_or_insert_with(|| self.keys.fetch_add(1, Ordering::Relaxed)); return Some((k, e.song)); } Some((e.key, e.song))
    }

    fn go(&self, i: &mut Inside, at: usize, ms: f64, play: bool) {
        let key = i.queue[at].key; i.at = Some(at); i.wants = play; i.heard = None; i.planned = false; i.mark = None; i.picked = None; i.start_at = ms; i.again = None;
        // It is ready already when it was the next one anyway.
        if i.next.as_ref().is_some_and(|n| n.key == key) { i.now = i.next.take(); i.loading = None; let t = i.now.as_ref().unwrap().job.tape.clone(); self.engine.load(Some(&t), key, ms, play); self.began(i); return; }
        i.next = None; i.now = None; i.loading_next = None; i.loading = Some(key); self.engine.play(false); self.engine.next(None, 0); self.fetch(key, i.queue[at].song.clone(), i.failed.get(&key).copied().unwrap_or(0));
    }
    fn began(&self, i: &mut Inside) { i.error_run = 0; if let Some(s) = i.at.and_then(|a| i.queue.get(a)).map(|e| e.song.clone()) { i.played.push(s); } }
    fn fetch(&self, key: u64, song: Song, turn: u32) { let say = self.say.clone(); std::thread::spawn(move || { let _ = say.send(Told::Ready(key, open(&song, turn as usize))); }); }

    fn told(&self, t: Told) {
        let mut i = self.lock();
        match t {
            Told::Ready(key, r) => {
                let now = i.loading == Some(key); let next = i.loading_next == Some(key); if now { i.loading = None } else if next { i.loading_next = None } else { return }
                match r {
                    Ok(job) => if now { let t = job.tape.clone(); let ms = i.start_at; job.jump(ms); i.now = Some(Loaded { key, job }); self.engine.load(Some(&t), key, ms, i.wants); self.began(&mut i); }
                        else if self.follows(&mut i).is_some_and(|e| e.0 == key) { self.engine.next(Some(&job.tape), key); i.next = Some(Loaded { key, job }); i.planned = false; },
                    Err(e) => {
                        let n = i.failed.entry(key).or_insert(0); *n += 1; let n = *n; let Some(k) = i.queue.iter().position(|e| e.key == key) else { return }; let song = i.queue[k].song.clone(); eprintln!("{}: {e}", song.title);
                        // From the network the next way is tried first.
                        if !song.local() && n < 3 { if now { i.loading = Some(key) } else { i.loading_next = Some(key) } return self.fetch(key, song, n); }
                        i.error_run += 1; i.notices.push(format!("{} — {}", song.title, e));
                        if now { if i.error_run < 6 && i.wants && k + 1 < i.queue.len() { i.queue.remove(k); self.go(&mut i, k, 0.0, true); } else { i.wants = false; } } else { i.queue.remove(k); if let Some(a) = i.at { if k < a { i.at = Some(a - 1); } } }
                    }
                }
            }
            Told::Edges(h) => { i.listening = !h.last; if i.now.as_ref().is_some_and(|n| n.key == h.a) && i.next.as_ref().is_some_and(|n| n.key == h.b) { i.heard = Some(h); i.planned = false; } }
            Told::Tone(id, t) => { i.tones.insert(id, t); }
            Told::Picked => i.picking = false,
            Told::More(all) => { i.filling = false; let known: std::collections::HashSet<String> = i.queue.iter().map(|e| e.song.id.clone()).collect(); let new: Vec<Entry> = all.into_iter().filter(|s| !known.contains(&s.id)).take(25).map(|s| self.entry(s, false)).collect(); i.queue.extend(new); self.changed(&mut i); }
        }
    }

    fn tick(&self) {
        let s = self.engine.status(); let mut i = self.lock();
        if let Some((end, _)) = i.sleep { let rest = end.saturating_duration_since(Instant::now()).as_secs_f32(); if rest <= 0.0 { i.sleep = None; i.wants = false; self.engine.play(false); if i.fading { i.fading = false; let v = i.settings.volume; std::thread::sleep(Duration::from_millis(30)); self.engine.volume(v, 0.5); } } else if rest < 15.0 && !i.fading { i.fading = true; self.engine.volume(0.0, rest); } }
        // The next song is heard now.
        if i.next.as_ref().is_some_and(|n| n.key == s.song) && s.song != 0 {
            let n = i.next.take().unwrap(); i.now = Some(n); match i.queue.iter().position(|e| e.key == s.song) { Some(k) => i.at = Some(k), None => if let Some(a) = i.at { i.queue[a].key = s.song; } } i.again = None; i.heard = None; i.planned = false; i.mark = None; i.picked = None; self.began(&mut i);
            if i.queue.len() > 400 { let a = i.at.unwrap_or(0); if a > 100 { i.queue.drain(..a - 100); i.at = Some(100); } }
        }
        if let Some(n) = &i.now { if s.song == n.key { n.job.follows(s.at); } }
        if s.ended != 0 && i.wants && i.next.is_none() && i.loading.is_none() && i.now.as_ref().is_some_and(|n| n.key == s.song) { let again = i.again; match self.follows(&mut i).and_then(|(k, _)| i.queue.iter().position(|e| e.key == k).or(if again == Some(k) { i.at } else { None })) { Some(k) => { self.go(&mut i, k, 0.0, true); } None if !i.filling => i.wants = false, None => {} } return; }
        let Some(a) = i.at else { return };
        // More of the same kind, before it gets silent.
        if i.settings.goes_on && i.settings.repeat == Repeat::Off && !i.filling && i.queue.len() - a <= 3 && i.now.is_some() { i.filling = true; let song = i.queue[a].song.clone(); let (say, library, language, online, n) = (self.say.clone(), self.library.lock().unwrap().clone(), i.settings.language.clone(), i.settings.online, self.random(1 << 30)); std::thread::spawn(move || { let _ = say.send(Told::More(more(&song, &library, &language, online, n))); std::thread::sleep(Duration::from_millis(1)); }); }
        self.pick(&mut i, &s);
        let Some(rest) = i.now.as_ref().map(|n| n.job.ms.unwrap_or(f64::MAX) - s.at) else { return };
        if i.picking && rest > 45_000.0 { return; }
        let Some((key, song)) = self.follows(&mut i) else { return };
        let whole = i.now.as_ref().is_some_and(|n| n.job.tape.finished());
        if i.next.is_none() && i.loading_next.is_none() && (whole || rest < 90_000.0) { i.loading_next = Some(key); return self.fetch(key, song, i.failed.get(&key).copied().unwrap_or(0)); }
        self.mix(&mut i, &s, whole);
    }

    /// Listens to both ends and lays the plan for the mix.
    fn mix(&self, i: &mut Inside, s: &Status, whole: bool) {
        if !i.settings.automix || i.settings.speed != 1.0 || i.settings.repeat == Repeat::One || s.mixing != 0 || !whole { return; }
        let (Some(n), Some(m)) = (&i.now, &i.next) else { return }; if s.song != n.key { return; }
        let length = n.job.tape.ms(); if length < 20_000.0 || !(m.job.tape.finished() || m.job.tape.ms() > 62_000.0) { return; }
        if i.heard.as_ref().is_none_or(|h| (h.a, h.b) != (n.key, m.key)) && !i.listening && s.at > 1500.0 {
            let (a, b, x, y, say) = (n.key, m.key, n.job.tape.clone(), m.job.tape.clone(), self.say.clone()); i.listening = true;
            let hurry = length - s.at < 45_000.0;
            std::thread::Builder::new().name("ears".into()).spawn(move || {
                let ears = Ears::get(); let both = |quick| std::thread::scope(|t| { let e = t.spawn(|| ears.listen(&x, true, quick)); (e.join().ok().flatten().map(Arc::new), ears.listen(&y, false, quick).map(Arc::new)) });
                // What can be told at once is enough for a mix; the network then finds the beats for certain.
                if hurry { let (ending, begin) = both(true); let _ = say.send(Told::Edges(Heard { a, b, ending, begin, last: false })); }
                let (ending, begin) = both(false); let _ = say.send(Told::Edges(Heard { a, b, ending, begin, last: true }));
            }).ok();
        }
        let late = i.mark.is_some_and(|m| s.at > m.0 + 500.0);
        if (!i.planned || late) && i.heard.is_some() {
            let h = i.heard.as_ref().unwrap(); let next = i.next.as_ref().unwrap().job.ms.unwrap_or(0.0);
            let p = Ears::get().plan(h.ending.as_deref(), h.begin.as_deref(), length, next, s.at + 600.0);
            i.planned = true; if p.start > s.at + 100.0 { i.mark = Some((p.start, p.start + p.overlap)); self.engine.plan(Some(&p)); } else { i.mark = None; self.engine.plan(None); }
        }
    }

    /// Puts the most fitting of the next songs first: the same tempo, a key which goes with it.
    fn pick(&self, i: &mut Inside, s: &Status) {
        if !i.settings.automix || !i.settings.picks || i.settings.repeat != Repeat::Off || i.picking || s.mixing != 0 { return; }
        let Some(a) = i.at else { return }; let (key, song) = (i.queue[a].key, i.queue[a].song.clone()); if i.picked == Some(key) || i.now.as_ref().is_none_or(|n| n.key != key) || s.song != key { return; }
        let left = i.now.as_ref().unwrap().job.ms.unwrap_or(0.0) - s.at; i.picked = Some(key);
        if left < 60_000.0 || i.queue.get(a + 1).is_none_or(|e| e.chosen) { return; }
        let songs: Vec<Song> = i.queue[a + 1..].iter().take(12).take_while(|e| !e.chosen).map(|e| e.song.clone()).collect(); let known = i.tones.clone(); let mine = i.now.as_ref().filter(|n| n.job.tape.finished()).map(|n| n.job.tape.clone());
        if songs.iter().chain([&song]).all(|s| !s.local() || known.contains_key(&s.id)) { return self.choose(i); }
        // Listening takes some seconds for each; what was heard is remembered for good. The choice is made when all of it was told.
        i.picked = None; i.picking = true; let say = self.say.clone();
        std::thread::Builder::new().name("tones".into()).spawn(move || {
            let until = Instant::now() + Duration::from_secs(45); let ears = Ears::get(); let tell = |s: &Song, t: Option<Tape>| { let _ = say.send(Told::Tone(s.id.clone(), t.and_then(|t| ears.tone(&t)))); };
            for s in std::iter::once(&song).chain(&songs) { if known.contains_key(&s.id) { continue; } match &s.place { Place::File(p) if Instant::now() < until => tell(s, decode::middle(p)), Place::File(_) => {} _ => if s.id == song.id { if let Some(t) = &mine { tell(s, Some(t.clone())); } } } }
            let _ = say.send(Told::Picked);
        }).ok();
    }
    fn choose(&self, i: &mut Inside) {
        let Some(a) = i.at else { return }; let Some(Some(now)) = i.tones.get(&i.queue[a].song.id).copied() else { return };
        let mut at = Vec::new(); let mut tones = Vec::new(); for (k, e) in i.queue.iter().enumerate().skip(a + 1).take(12) { if e.chosen { break; } if let Some(Some(t)) = i.tones.get(&e.song.id) { at.push(k); tones.push(*t); } }
        // The one which is there anyway stays when it goes well.
        if at.first() == Some(&(a + 1)) && together(&now, &tones[0]) { return; }
        if let Some(k) = Ears::get().pick(&now, &tones) { let k = at[k]; if k > a + 1 { let e = i.queue.remove(k); i.queue.insert(a + 1, e); self.changed(i); } }
    }
}
impl Drop for Player { fn drop(&mut self) { self.quit.store(true, Ordering::Relaxed); } }
fn left(i: &Inside) -> Option<(f64, f64)> { i.sleep.map(|(e, d)| (e.saturating_duration_since(Instant::now()).as_secs_f64(), d.as_secs_f64())) }

fn open(s: &Song, turn: usize) -> Answer<Job> {
    let ask: Box<dyn Fn(usize) -> Answer<Address> + Send> = match &s.place {
        Place::File(p) => return decode::file(&PathBuf::from(p)),
        Place::YouTube(id) => { let id = id.clone(); Box::new(move |t| youtube::address(&id, t)) }
        Place::SoundCloud(id) => { let id = id.clone(); Box::new(move |t| soundcloud::address(&id, t)) }
    };
    let stop = Arc::new(AtomicBool::new(false)); let first = ask(turn)?; let mut job = decode::stream(Stream::open(first, stop.clone(), move || ask(turn).ok()), stop)?;
    if job.ms.is_none() && s.ms > 0.0 { job.ms = Some(s.ms); } Ok(job)
}
/// Songs like [s]: from where it came, or from the library.
fn more(s: &Song, library: &[Song], language: &str, online: bool, seed: usize) -> Vec<Song> {
    let there = match &s.place { Place::YouTube(id) => youtube::like(id, language).ok(), Place::SoundCloud(id) => soundcloud::like(id).ok(), Place::File(_) => None };
    if let Some(l) = there.filter(|l| !l.is_empty()) { return l; }
    if library.len() > 3 { let near = |x: &Song| (x.artist == s.artist) as u8 * 2 + (!s.genre.is_empty() && x.genre == s.genre) as u8; let mut all: Vec<(u8, u64, &Song)> = library.iter().filter(|x| x.id != s.id).map(|x| (near(x), crate::song::hash(&format!("{}{seed}", x.id)), x)).collect(); all.sort_by_key(|x| (std::cmp::Reverse(x.0.min(1)), x.1)); let half: Vec<Song> = all.iter().filter(|x| x.0 > 0).take(8).chain(all.iter().filter(|x| x.0 == 0).take(17)).map(|x| x.2.clone()).collect(); return half; }
    if !online { return Vec::new(); }
    youtube::search(&format!("{} {}", s.artist, s.title), language).ok().and_then(|f| f.first().cloned()).and_then(|f| if let Place::YouTube(id) = f.place { youtube::like(&id, language).ok() } else { None }).unwrap_or_default()
}

#[cfg(test)]
mod tests {
    use super::*;
    /// A song made of kicks, hats and a chord, as a file.
    fn song(dir: &std::path::Path, name: &str, bpm: f64, seconds: usize) -> Song {
        let rate = 44100usize; let mut b: Vec<u8> = Vec::new(); let n = rate * seconds; b.extend(b"RIFF"); b.extend(((36 + n * 4) as u32).to_le_bytes()); b.extend(b"WAVEfmt "); b.extend(16u32.to_le_bytes()); b.extend(1u16.to_le_bytes()); b.extend(2u16.to_le_bytes()); b.extend((rate as u32).to_le_bytes()); b.extend((rate as u32 * 4).to_le_bytes()); b.extend(4u16.to_le_bytes()); b.extend(16u16.to_le_bytes()); b.extend(b"data"); b.extend(((n * 4) as u32).to_le_bytes());
        for i in 0..n { let t = i as f64 / rate as f64; let beat = 60.0 / bpm; let k = t % beat; let h = (t + beat / 2.0) % beat; let first = (t / beat) as usize % 4 == 0; let tau = std::f64::consts::TAU;
            let v = if k < 0.12 { (tau * 60.0 * k).sin() * (-k * 30.0).exp() * if first { 0.8 } else { 0.6 } } else { 0.0 } + if h < 0.03 { ((i * 7919 % 1000) as f64 / 500.0 - 1.0) * (-h * 180.0).exp() * 0.15 } else { 0.0 } + 0.06 * (tau * 220.0 * t).sin() + 0.05 * (tau * 277.2 * t).sin() + 0.05 * (tau * 329.6 * t).sin();
            let x = ((v * 30000.0) as i16).to_le_bytes(); b.extend(x); b.extend(x); }
        let p = dir.join(format!("{name}.wav")); std::fs::write(&p, b).unwrap(); crate::library::read(&p, 1)
    }
    fn wait(p: &Player, what: &str, seconds: f64, f: impl Fn(&View) -> bool) -> View { let t = Instant::now(); loop { let v = p.view(); if f(&v) { return v; } assert!(t.elapsed().as_secs_f64() < seconds, "{what}: {} at {} mark {:?}", v.song.map_or(String::new(), |s| s.title), v.at, v.mark); std::thread::sleep(Duration::from_millis(20)); } }
    #[test] fn a_queue_is_mixed_and_goes_on() {
        let dir = std::env::temp_dir().join(format!("akehook-test-{}", std::process::id())); std::fs::create_dir_all(&dir).unwrap(); std::env::set_var("AKEHOOK_HOME", &dir);
        let all = [song(&dir, "One", 124.0, 100), song(&dir, "Two", 90.0, 100), song(&dir, "Three", 126.0, 100)];
        let p = Player::new(Settings { online: false, goes_on: false, ..Default::default() }, true);
        p.play(&all, 0); let v = wait(&p, "it plays", 5.0, |v| v.at > 1600.0 && v.playing); assert_eq!(v.song.unwrap().title, "One"); assert!((v.ms - 100_000.0).abs() < 2.0);
        // The one which goes with it is put next, and there is a place for the mix.
        let v = wait(&p, "it finds the mix", 60.0, |v| v.mark.is_some()); let (q, at) = p.queue(); assert_eq!((q[1].song.title.as_str(), at), ("Three", Some(0))); assert!((v.tone.unwrap().bpm - 124.0).abs() < 1.0);
        let m = v.mark.unwrap(); assert!(m.0 > 50_000.0 && m.1 < 100_000.0, "{m:?}");
        p.seek(m.0 - 6000.0); let v = wait(&p, "the mix is laid again", 5.0, |v| v.mark.is_some()); p.seek(v.mark.unwrap().0 - 2000.0); wait(&p, "it mixes", 12.0, |v| v.mixing);
        let v = wait(&p, "the next one is shown", 30.0, |v| v.song.as_ref().is_some_and(|s| s.title == "Three")); assert!(v.at > 100.0); wait(&p, "the mix ends", 30.0, |v| !v.mixing);
        // Pause, back, once more, sleep.
        p.toggle(); assert!(!p.view().playing); p.toggle(); p.back(); wait(&p, "back to the beginning", 3.0, |v| v.at < 3000.0);
        p.set(Settings { online: false, goes_on: false, automix: false, repeat: Repeat::One, ..Default::default() }); std::thread::sleep(Duration::from_millis(300)); p.seek(98_500.0); wait(&p, "nearly over", 3.0, |v| v.at > 98_000.0); let v = wait(&p, "the same once more", 6.0, |v| v.at < 5000.0); assert_eq!(v.song.unwrap().title, "Three");
        p.sleep(Some(0.02)); wait(&p, "it falls asleep", 6.0, |v| !v.playing); assert_eq!(p.played().iter().map(|s| s.title.clone()).collect::<Vec<_>>(), ["One", "Three", "Three"]);
        p.play_next(all[1].clone()); p.forward(); wait(&p, "forward", 5.0, |v| v.song.as_ref().is_some_and(|s| s.title == "Two") && v.at > 200.0); p.leave(); let _ = std::fs::remove_dir_all(&dir);
    }
}
