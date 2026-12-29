# Petanda

Lightweight timetable app unifying **UiTM schedules** (MyStudent matric fetch + iCRESS browser) and **custom user-built timetable websites** (`/site/{slug}`), powered by a shared Rust core across both Web (PWA) and native Android.

## Links
- **Live Web App (PWA):** https://petanda-1064249297376.asia-southeast1.run.app
- **Direct Android APK Download:** https://petanda-1064249297376.asia-southeast1.run.app/download/petanda.apk

## Architecture
- **Shared Rust Core (`src/`)**:
  - `src/uitm.rs` — UiTM MyStudent JSON & iCRESS ColdFusion HTML fetcher/parser with Malay/English day parsing, `14:00 PM` time normalization, TTL caching, and SSRF guards.
  - `src/schedule.rs` — Conflict detection (respecting odd/even weeks and date ranges), live Now/Next resolution (`Asia/Kuala_Lumpur`), and non-destructive merge preserving user locks/overrides.
  - `src/export.rs` — XSS-escaped standalone HTML generator and RFC 5545 `.ics` calendar exporter.
- **Web Server (`src/main.rs`, `static/`)**: Axum 0.8 + pure-Rust TLS binary serving the offline-first PWA, `/site/{slug}` public pages, and `/download/petanda.apk`.
- **Android JNI Bridge (`petanda-android-jni/`)**: Exposes the shared Rust core as `libpetanda_jni.so` (`arm64-v8a` & `armeabi-v7a`).
- **Native Android App (`android/`)**: Kotlin + Jetpack Compose + Material 3 app featuring:
  - Direct on-device UiTM importing (MyStudent matric auto-fetch & iCRESS course browser)
  - Offline-first storage + Firestore (`petanda-db`) & `/site/{slug}` sync
  - Home-screen widget showing live Current / Next class
  - Local class reminder notifications (`5 / 10 / 15 / 30` min before class, odd/even week aware)
  - In-app website builder, deep links for `/site/{slug}`, and offline HTML/`.ics` Share Sheet exports

## Building from Source

### Web Server & Unit Tests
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

### Firebase Android Sign-In
To enable native Google Sign-In cloud sync for a release-signed APK, add your keystore's **SHA-1** fingerprint to the Android app (`com.petanda.app`) in Firebase Console → Project Settings. Offline timetable management, UiTM importing, classmate `/site/{slug}` viewing/importing, widgets, reminders, and exports work out of the box without sign-in.

## Security Rules
Firestore rules are located in `firestore.rules` (enforcing strictly owner-only private settings and slots, public reads only on `isPublished == true` sites with matching `ownerId`, and full schema/size validation). Review before broad production sharing.
