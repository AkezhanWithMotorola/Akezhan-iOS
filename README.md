# 🎵 AkeHook

<img src="docs/icon.png" width="96" alt="App icon">

> A modified version of [LorMusic](https://github.com/lorvance/LorMusic) 1.9.1 by Lorvance, changed in December 2026: liquid glass windows and dock, snow, new motion, haptics and sounds, a working Lorraine, and bars that follow the music. Licensed under GPL-3.0, like the original.

> **Modern, expressive Android music player crafted with Kotlin, Jetpack Compose, Material 3 Expressive, and AndroidX Media3 (ExoPlayer).**

[![Android](https://img.shields.io/badge/Platform-Android_8.0+-3DDC84.svg?logo=android&logoColor=white)](https://android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0+-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203%20Expressive-4285F4.svg?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Media3](https://img.shields.io/badge/Media3-ExoPlayer-red.svg)](https://developer.android.com/media/media3)
[![Releases](https://img.shields.io/github/v/release/AkezhanWithMotorola/Akezhan-iOS?logo=github&color=blue)](https://github.com/AkezhanWithMotorola/Akezhan-iOS/releases/latest)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

---

## 🌟 Features

### 🎧 3-in-1 Media Streaming & Local Library
- **📁 Local Media**:
  - High-performance MediaStore scanner with lossless artwork extraction and folder hierarchy navigation.
  - Built-in synthwave cover fallback generator for tracks without embedded art.
- **▶️ YouTube Music**:
  - Personalized feeds, trending charts, mood filters, and "My Wave" recommendation stream.
  - Secure browser-based Google authorization.
  - Offline song downloads with embedded metadata and high-resolution cover artwork.
  - Direct share sheet integration.
- **☁️ SoundCloud**:
  - Full SoundCloud catalog search, trending tracks by genre, Daily Drops, and Weekly Wave.
  - High-quality audio streaming via Media3 ExoPlayer HLS.
  - Personal profile support: view liked tracks, avatar, track counts, and followers.
  - In-app login via WebView or auth token.
  - Direct track downloading and link sharing.

### 🔀 Unified Playlists & Favorites
- Combine tracks from **Local Device**, **YouTube Music**, and **SoundCloud** into seamless custom playlists.
- Automatic gapless transitions between local audio files and remote streams.
- **Unified Favorites**: A single dedicated hub for favorite tracks across all platforms.

### 🧭 Browser and keyboard
- Sign-in pages, links and what Lorraine finds on the web open in a browser like Safari: three layouts, tabs, bookmarks, search on the page, share sheet.
- A keyboard of iOS for the fields of the app and for pages: Russian, English, Kazakh, Ukrainian, German, Polish, suggestions, emoji, dictation. What is typed is kept nowhere.

### ✅ Account and verified users
- Sign in with Telegram, Google or GitHub, or only with a name: badge, achievements and favourite song come back on another phone.
- Badges, the queue and the page for the author run on a small site of one's own ([how](server/verify/README.md)).

### 📻 Radio Akezhan
- A station of your own songs, run by Lorraine: two AI hosts name every song, the station's name is sung in the key and on the beat of the song, and up to ten samplers with the names of the songs show what comes next. The host's voice is on the beat and in the key of both songs.
- **Request desk**: ask for a song or a mood in your own words; it is found while the current song plays.
- Voices, effects, jingles and samplers are made on the phone ([how](tools/radio/README.md)). What the hosts say is written by Lorraine for the moment: by the language model connected to her, or without one by her own small one on the phone.
- Gemma 4 E2B can lead the show on the phone, without internet: the listener turns it on in the settings of the radio and it is loaded once ([how](tools/gemma/README.md)).

### ♟️ Checkers with the cat
- A cat plays checkers by itself on the phone: it looks at the board, thinks aloud, reaches over and moves the piece with its paw. It thinks with the network of AlphaCheckers-Zero and a tree search, on three levels, without internet ([how](tools/checkers/export.py)).

### ✨ Recommendations
- Rows made for the listener and songs which fit after the current one, from ListenBrainz and the radio of YouTube Music. The queue can go on by itself.
- The page of an artist with photo or film, the logo of the artist, latest release, top songs, concerts and similar artists.

### 🎤 Lyrics & Covers
- Lyrics move line by line on springs, every word fills while it is sung, a second singer stands on the right and the choir below; the background is made of the cover and swells with the bass.
- **Moving covers** of Apple Music where an album has one, and small covers made sharp by a neural network on the phone. Both can be switched off.

### 🎨 Material 3 Expressive & Liquid Glass Design
- **Material You Dynamic Theming**: Monet color palette dynamically generated from the user's wallpaper.
- **Apple Liquid Glass & Frosted Blur**: Hardware-accelerated real-time blur (`RenderEffect` / `Haze`) with customizable intensity.
- **Expressive Motion**: Organic shape morphing for playback controls, squiggly animated wave seekbar, and fluid swipe navigation.
- **Customizable Search Placement**: Quick toggle between top bar or bottom navigation bar search.

### 🎭 Dynamic App Icon Switcher & Splash Animations
- Choose between multiple launcher icons directly in settings (**Hook**, **Night**, **Flat**, **Vinyl**, **Snow**, **Sunset**, **Mint**, **Glass**), all drawn by `tools/icons/make.py`.
- A splash screen which grows out of the picture Android shows first.

### 🏷️ Built-in Tag Editor & TagFix
- Edit song title, artist, album name, and custom cover art directly within the app.
- **TagFix**: Automatic filename cleanup, audio artifact removal, and metadata recovery.

### 🔄 In-App Auto-Updater
- Direct update checks and releases notifications from GitHub.
- Floating update card with native background blur and built-in APK installer.

---

## 🏗️ Architecture & Tech Stack

AkeHook follows modern Android architectural recommendations and unidirectional data flow (MVI / StateFlow):

- **UI Layer**: [Jetpack Compose](https://developer.android.com/jetpack/compose) with [Material 3 Expressive](https://m3.material.io).
- **Audio Engine**: [AndroidX Media3 ExoPlayer](https://developer.android.com/media/media3) + HLS playback running inside a foreground `MediaSessionService` with lockscreen controls.
- **Own player**: a sound bus and a player written in Swift and translated to Java during the build ([details](buildSrc/README.md)); Media3 takes over what it cannot read. The switch is in the sound settings.
- **Void Linux inside** (`void`): a container started with proot, without root rights, through which the app goes into the network. If it does not start, the app goes by itself.
- **WebKit in the browser**: on Android 12 and later with 64 bits the pages are drawn by WebKit, the engine of Safari. Sign-ins stay with the web view of the phone.
- **iOS-свифтер**: a switch in the settings which turns the whole interface into an iOS one, written in Swift, without Material 3: library, search, player, lyrics, equalizer, sleep timer. The same switch leads back.
- **AkeHook for the desktop**: a player for Windows and Linux of its own, written in Rust and C++, with AutoMix and Радио Акежана ([pc/](pc/README.md)). The folder `Desktop` is the older one of LorMusic.
- **Networking**: OkHttp 4, native JSON parsing, YouTube Music API client, and SoundCloud streaming engine.
- **Storage & State**: DataStore Preferences and MediaStore content resolvers.
- **Image Loading**: [Coil 3](https://coil-kt.github.io/coil/) with crossfade transitions and custom decoders.
- **Internationalization**: Full localization for English (`en`), Russian (`ru`), and Ukrainian (`uk`).

---

## 🛠️ Building & Developing

### Requirements:
- Android Studio Ladybug (2024.2.1+) or newer
- JDK 17
- Android SDK 35 / compileSdk 35
- Min SDK 26 (Android 8.0 Oreo+)

### Build from Command Line:
```bash
# Clone the repository
git clone https://github.com/AkezhanWithMotorola/Akezhan-iOS.git
cd Akezhan-iOS

# Build Release APK
./gradlew assembleRelease

# Output APK path:
# app/build/outputs/apk/release/app-release.apk
```

---

## 🇷🇺 Русская версия (Описание на русском)

**AkeHook** — современный музыкальный плеер для Android с эстетикой Material 3 Expressive, поддержкой стриминговых сервисов, общими плейлистами и глубокой кастомизацией.

### Ключевые возможности:
- **3 источника медиа**:
  - **Локальная музыка**: быстрое сканирование, папочный вид, генератор обложек, редактирование тегов.
  - **YouTube Music**: персональные подборки, «Моя волна», чарты, скачивание песен с тегами и обложками, вход через Google.
  - **SoundCloud**: поиск треков, жанровые чарты, Daily Drops, профиль пользователя, скачивание треков и экспорт ссылок.
- **Общие плейлисты и избранное**: объединяйте локальные треки, YouTube Music и SoundCloud в единые плейлисты с бесшовным переключением.
- **Радио Акежана**: эфир из твоей музыки, который ведёт Лоррейн. Ведущие называют каждую песню, название станции поётся в тональности и ритме трека, до десяти тизеров показывают, что будет дальше, а «Стол заказов» находит песню по твоим словам, пока играет текущая.
- **Дизайн Material 3 Expressive и Liquid Glass**: адаптивные цвета Material You под обои рабочего стола, эффекты матового стекла и размытия (Blur), анимированный волнистый слайдер.
- **Смена иконок приложения**: Стандартная, Минимализм и Классика (Old) с уникальными анимациями запуска.
- **Встроенный TagFix**: интеллектуальное авто-исправление тегов и очистка названий файлов.
- **Автоапдейтер**: проверка и установка обновлений прямо из приложения с карточкой на фоне размытия.
- **Полная локализация**: русский, украинский и английский языки.

---

## 📄 License
This project is licensed under the [GNU General Public License v3.0 (GPL-3.0)](LICENSE).
