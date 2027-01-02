# Petanda

App-first timetable companion for **UiTM students** — combining MyStudent matric auto-fetch, an iCRESS course browser, a **clash-free timetable generator**, a **1080×2400 lock-screen wallpaper studio**, home-screen widget, and class reminders, powered by a shared Rust core running both on-device (Android JNI) and on the Petanda API server.

## Links
- **Android APK Download & API Host:** https://petanda-1064249297376.asia-southeast1.run.app
- **Direct APK Download:** https://petanda-1064249297376.asia-southeast1.run.app/download/petanda.apk
- **API Health:** https://petanda-1064249297376.asia-southeast1.run.app/api/health

## Architecture
- **Shared Rust Core (`src/`)**:
  - `src/uitm.rs` — UiTM MyStudent JSON parser (supports date-keyed objects and arrays, merging non-null rooms/lecturers across dates, with retries) and iCRESS ColdFusion HTML parser (cached landing page, `id -> name` hidden field mapping, `course` search, Shah Alam `HEP`/`APB`/`CITU` fallback, and clean lecturer/program parsing).
  - `src/schedule.rs` — Clash-free backtracking timetable generator (`balanced`, `compact`, `no_early`, `minimal_gaps`), conflict detection (respecting odd/even weeks and date ranges), live Now/Next resolution (`Asia/Kuala_Lumpur`), and non-destructive merge preserving locked/custom classes.
  - `src/export.rs` — RFC 5545 `.ics` calendar exporter and HTML helper.
- **API & Download Server (`src/main.rs`, `static/index.html`)**: Axum 0.8 + pure-Rust TLS binary serving `/api/health`, `/api/uitm/{health,campuses,faculties,subjects,groups,matric,generate}`, `/download/petanda.apk`, and a minimal APK download & status landing page.
- **Android JNI Bridge (`petanda-android-jni/`)**: Exposes the shared Rust core as `libpetanda_jni.so` (`arm64-v8a` & `armeabi-v7a`).
- **Native Android App (`android/`)**: Kotlin + Jetpack Compose + Material 3 app (`v1.2.0`) with a floating pill dock, 1-tap quick theme switcher, **10 curated themes** (including `Pure OLED`, `Cyber OLED`, `Emerald OLED`, `Midnight Ink`, `Alabaster Studio`, `Sunset Shah Alam`, `Matcha Latte`, `Kopi Susu`, `Sakura Blush`, and `Auto System`), and 4 tabs:
  - **Schedule** — Animated live hero card with ambient glow & breathing pulse, weekly insights bento tiles, interactive day-strip with colored dots, vertical timeline with automatic free-gap cards, weekly visual grid, and upgraded quick-add/edit sheet.
  - **Generator** — Live server/iCRESS status strip, MyStudent matric auto-fetch, UiTM iCRESS + custom course pool, clash-free generator with 4 ranking strategies, option switcher, and mini weekly grid preview.
  - **Studio** — Native `1080×2400` lock-screen wallpaper renderer with 8 themes (including `Pure OLED Black` & `Sakura Blush`), live phone preview, gallery save (`Pictures/Petanda`), PNG share, `.ics` export, and JSON backup/restore.
  - **Settings** — 10-theme visual gallery, ambient glow toggle, **live 2×2 home-screen widget preview** & 1-tap Pin button (auto-updating at exact class start/end transitions with class name, time, location & lecturer), week preset, class reminders, dual-path connection mode (`Auto` / `Server First` / `On-Device`) with server test, saved matric control, and optional Google Sign-In cloud sync (`petanda-db`).

## Building from Source

### Server & Unit Tests
```bash
cargo test
cargo build --release
cp target/release/petanda ./server
./server
```

### Android JNI + APK
Requires Android SDK (API 35), NDK `29.0.14206865`, Gradle 8.8+, and Rust Android targets:
```bash
rustup target add aarch64-linux-android armv7-linux-androideabi
# Build libpetanda_jni.so into android/app/src/main/jniLibs/{arm64-v8a,armeabi-v7a}/
# Then build the APK:
gradle --project-dir android testDebugUnitTest assembleRelease
```

### Optional Google Sign-In
To enable native Google Sign-In cloud sync for a release-signed APK, add your keystore's **SHA-1** fingerprint to the Android app (`com.petanda.app`) in Firebase Console → Project Settings. All offline timetable features, MyStudent/iCRESS importing, clash-free generation, wallpaper studio, widgets, reminders, and JSON/.ics exports work without sign-in.

## Security Rules
Firestore rules live in `firestore.rules` (owner-only settings and slots, full schema/size validation).
