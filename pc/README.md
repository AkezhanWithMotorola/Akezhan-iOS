# AkeHook for the desktop

The player for Windows and Linux, written anew in **Rust** and **C++**. It is not a port of the app: only the models, the voices of the radio and the way AutoMix decides come from there.

| | |
|---|---|
| ![The first page](../docs/pc-home.png) | ![The page of a song](../docs/pc-player.png) |

## What it does
- **Your music**: folders are read with their tags and covers (MP3, FLAC, ALAC, AAC, Vorbis, WAV, AIFF; Opus is not decoded yet). Songs, albums, artists, favourites, playlists, search.
- **YouTube Music and SoundCloud**: search, what is alike, what is popular. No account is needed.
- **AutoMix**: both ends of the songs are heard by `mixingbyakezhan`, the same model as on the phone, and one song goes over into the other beat to beat. The place of the mix is shown on the time bar. The next song can be chosen by tempo and key.
- **Радио Акежана**: your songs without pauses, with Aliya and Timur between them.
- **Words** from a `.lrc` next to the file, from its tags, LRCLIB, NetEase and SimpMusic; they fill with light as they are sung. A click on a line goes there.
- Equalizer with ten bands, speed at the same pitch, sleep timer, choice of the sound device, media keys, Russian and English, light and dark.
- Glass which bends what lies under it, a background made of the cover, and snow in winter.

Keys: Space, ← → (5 s), Ctrl+← → (songs), Ctrl+↑ ↓ (volume), Ctrl+F (search), Ctrl+L (favourite), T (words), Q (queue), M (mute), F11.

Settings and lists are kept in `%APPDATA%\AkeHook` or `~/.local/share/akehook`. With a folder `data` beside the program they stay there, so it can live on a stick.

## How it is made
| Where | What |
|---|---|
| `engine/` | C++20, plain C to the outside (`akehook.h`). `engine.cpp`: a bus with two decks and a voice above them, gapless, mixes to the sample, equalizer, limiter, speaker (miniaudio). `dsp.hpp`: resampling, speed without pitch (WSOLA), the filter and the echo of a DJ. `ears.cpp`: tempo, beats, bars, phrases, key. `plan.cpp`: where a mix begins and how the knobs move. |
| `src/` | Rust. `decode.rs` (Symphonia) turns files and streams into tapes, `player.rs` holds the queue and tells the engine what comes next, `engine.rs` wraps the engine and runs the big network (tract), `youtube.rs`, `soundcloud.rs`, `lyrics.rs` ask the network. |
| `src/ui/` | The window (egui). `glass.rs` holds the shaders. |

## Building
```sh
cargo build --release                                   # Linux: libasound2-dev, a C++20 compiler
cargo build --release --target x86_64-pc-windows-gnu    # Windows from Linux: g++-mingw-w64-x86-64-posix
cargo test --release
g++ -std=c++20 -O2 tests/engine_test.cpp engine/*.cpp -lpthread -ldl -lm -o /tmp/engine_test && /tmp/engine_test ../app/src/main/assets/automix/mixingbyakezhan.json
```
The Windows file needs nothing beside it. On macOS it has never been built.
