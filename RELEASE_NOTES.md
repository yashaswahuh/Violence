# Violence v0.9.9

Violence is an unofficial, privately maintained, modified fork of BitChord, licensed under GPL-3.0. Features an Apple Music-inspired UI with live synchronized lyrics, party listening, native system controls, and multiplatform support.

---

### What's New in v0.9.9

#### 📱 Android
- **Pixelfall by default & Beat-Reactive Glow**: Pixelfall with True Art Color built in is now the default look and pulses live with your music's energy and beat onsets.
- **Best Part & 15s Preview**: Fuses SponsorBlock (`poi_highlight` / `music_offtopic`), YouTube Most Replayed heatmaps, and synced-lyrics chorus detection with a soft scrubber highlight, centered jump control, and 15-second preview from any song menu.
- **Opt-in Sing Mode**: Added a manual **Sing** toggle and live vocal-ducking slider in the Lyrics view (always off until tapped).
- **Per-Output Audio Profiles**: Save AutoEQ, Crossfeed, and Wi-Fi quality per headset or USB DAC inside the Audio Pipeline dialog and auto-apply on connect.
- **Smart On-Device Playlists & Cross-Device Handoff**: Added local **On Repeat**, **Forgotten Favorites**, and **Deep Cuts** mixes in Library, plus one-tap handoff in Listen Together.
- **Enhanced Onboarding**: Replaced the ocean video with a live reactive backdrop (Pixelfall / Floating Glows / Minimal), live style & audio previews, and a re-run option under Settings > About.
- **Appearance & Polish**: Renamed Floating Glows, moved Pixelfall to the top of Appearance, gated Enhanced Liquid Glass under Liquid Glass, moved Reflective Share Card and UI Effects into Appearance, enabled the redesigned Library by default, and fixed Replay share card ocean stills.

#### 🖥️ Desktop (Windows, macOS, Linux)
- **Pixelfall & Beat-Reactive Glow**: Updated artwork accent extraction to OKLCH (`AccentMath`) with deduplicated swatches, moved Pixelfall to the top of Appearance, renamed **Violence Style** to **Floating Glows**, gated Enhanced Liquid Glass under Liquid Glass, and wired live audio RMS/beat energy into Pixelfall.
- **Best Part & 15s Preview**: Added Best Part scrubber highlight + jump control (`BestPart` SponsorBlock + synced-lyrics chorus detection) and 15-second preview in the song menu.
- **Opt-in Sing Mode**: Added a manual **Sing** toggle and live vocal-ducking slider in the Lyrics view (always off until tapped).
- **Per-Output Audio Profiles & Smart Playlists**: Added per-output device AutoEQ/Crossfeed profiles in the Audio Pipeline dialog, local **On Repeat**, **Forgotten Favorites**, and **Deep Cuts** mixes in Library, and one-tap handoff in Listen Together.
- **Cross-Platform Production & macOS Fixes**: Fixed HiDPI/Retina window sizing, Apple Silicon ARM64 `objc_msgSend` JNA bindings and AppKit main-thread dispatch, macOS Firefox/Chromium profile discovery and Keychain PBKDF2-1003 cookie decryption, Linux/macOS external link fallback (`xdg-open`/`open`), OS-idiomatic data/cache directories, and Linux/macOS packaging and native-pruning fixes.

#### 🌐 Web Player & Extension
- **Pixelfall by default & Beat-Reactive Glow**: Enabled Pixelfall with True Art Color by default, renamed **Violence Style** to **Floating Glows**, moved Pixelfall to the top of Appearance, and wired Web Audio `AnalyserNode` energy/onset into the Pixelfall canvas.
- **OKLCH Accent Engine**: Aligned artwork accent extraction and Pixelfall palette computation with the shared OKLCH color math.
- **Best Part, 15s Preview & Opt-in Sing Mode**: Added Best Part scrubber highlight + jump control, 15-second preview in track menus, and an opt-in **Sing** toggle with a Web Audio vocal-ducking slider in Lyrics.
- **Smart Playlists & Listen Together Handoff**: Added local **On Repeat**, **Forgotten Favorites**, and **Deep Cuts** playlists in Library and one-tap handoff in Listen Together, alongside v0.9.9 metadata and config updates.

---

### Earlier: v0.9.7

#### 📱 Android
- **Enhanced Liquid Glass** (Settings > Appearance): every button, switch, menu, dialog and toast drawn as a lens of glass. Menus and the Cast picker opened over the player now frost the player's own picture, not the Home page under it.
- **Pixelfall** (Settings > Appearance, beside Enhanced Liquid Glass): curved glow, falling colour streaks and stippled grain driven by the song's colours. Top Picks cards get lift and a sheen under it.
- **Whole-cover album and playlist pages**: the full cover across the top, never cropped, with a blurred copy of it behind the title and buttons. On by default, with a switch in Settings > Appearance.
- **Welcome and Replay**: a looping sunlit-ocean video behind the first-run pages, the Home sign-in banner and the Replay card; the Replay poster you share is painted on a still from the same video. The name page now reads "Deep dive into Violence".
- **A more accurate accent**: the colour taken from a cover is chosen and tidied in OKLCH. A muted cover keeps its own colour instead of being pushed to neon, a near-white or grey cover gets the neutral look, and the glow only re-fades for a change you could actually see.
- **Reflective share card**: a tilt-responsive song card with foil patterns, shown above the song share options.
- **Native audio DSP**: equalizer, AutoEQ, crossfeed, loudness, spatial audio, the transition filter, resampling and version alignment moved from Kotlin into a small Rust library; APKs are smaller.
- **Search**: with Enhanced Liquid Glass on, the duplicate source row under the page is gone and the placeholder no longer slides over the cursor.
- **UI effects** (Settings > Advanced & experimental options): Pixel Card, Pixel Transition, Dither, Spotlight Card, Blur / Split / Shiny / Decrypted text, Animated List, Number Ticker and Pixel Blast. The Noise overlay and Gooey Nav were removed.

#### 🖥️ Desktop
- Enhanced Liquid Glass on the desktop app, a reworked tray flyout and song menu, and slimmer packages.

---

### Earlier: v0.9.5

#### What was new in v0.9.5


#### 🖥️ Desktop (Windows, macOS, Linux)
- **Apple Music-Style Mini Player**: Compact floating miniplayer with real-time synchronized animated lyrics, playback controls, and artwork visualization.
- **Liquid Frosted Glass UI**: Modern translucent, acrylic blurred styling across surfaces with reactive glowing accents based on artwork palette.
- **Windows System Media Transport Controls (SMTC)**: Native Windows integration with proper application identification, media buttons, live timeline seeking, and high-resolution album artwork.
- **Full Context Menus & Playlist Management**: Complete queue interaction (Play Next, Add to Queue, Remove, Reorder), track actions, and full context menu options.
- **Installer & Portable Distributions**:
  - Windows: Modern custom dark-themed Inno Setup installer (`.exe`), WiX MSI (`.msi`), portable archive (`.zip`), and standalone binary.
  - Linux: Standalone AppImage (`.AppImage`), Debian package (`.deb`), and Red Hat package (`.rpm`).
  - macOS: Apple Disk Image (`.dmg`), installer package (`.pkg`), and zipped application bundle (`.zip`).

#### 🌐 Web Player & Extension
- **Listen Together Fast-Path**: Direct endpoint dispatch eliminates artificial loading delays when joining or creating parties.
- **Cloud Server Wake Resilience**: Automated wake-up detection for free-tier cloud Jam servers with backoff polling and strict timeout protections.
- **Direct Code & Invite Link Joining**: Seamless 6-character code input or invite link pasting with server query preservation (`?server=...`).
- **Enforced Canonical HTTPS Origin**: Automatic protocol upgrade to prevent CORS header omissions and WebSocket handshake failures on production domains.
- **Enhanced Error Handling**: Informative feedback when a party has ended or cannot be found, with one-click return to Listen Together settings.

#### 📱 Android & Android TV
- **Production Release APKs**: Optimized release binaries for both phone and TV form factors across all major ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`) and universal APKs.
- **Dual V1 + V2 Signing**: Explicit APK signature schemes enabled for seamless sideloading across all Android versions without package parsing issues.
- **In-App Over-The-Air (OTA) Updates**: Background update checks via `update.json` with cryptographic SHA-256 verification and automatic CPU architecture targeting.
- **Listen Together Jam**: Synchronized playback engine with client-side server clock drift compensation.
- **Last.fm Integration**: Background track scrobbling and playback tracking.

---

### Package Downloads

| Platform | File | Type |
|---|---|---|
| **Android Phone** | `violence-v0.9.9-android-universal.apk` | Universal APK (All Devices) |
| **Android Phone** | `violence-v0.9.9-android-arm64-v8a.apk` | 64-bit ARM |
| **Android Phone** | `violence-v0.9.9-android-armeabi-v7a.apk` | 32-bit ARM |
| **Android Phone** | `violence-v0.9.9-android-x86_64.apk` | 64-bit x86 |
| **Android TV** | `violence-v0.9.9-tv-universal.apk` | Universal TV APK |
| **Android TV** | `violence-v0.9.9-tv-arm64-v8a.apk` | 64-bit ARM TV |
| **Android TV** | `violence-v0.9.9-tv-armeabi-v7a.apk` | 32-bit ARM TV |
| **Android TV** | `violence-v0.9.9-tv-x86_64.apk` | 64-bit x86 TV |
| **Windows** | `violence-v0.9.9-windows-x64-setup.exe` | Setup Installer (Recommended) |
| **Windows** | `violence-v0.9.9-windows-x64-installer.msi` | Windows Installer |
| **Windows** | `violence-v0.9.9-windows-x64-portable.zip` | Portable ZIP |
| **Windows** | `violence-v0.9.9-windows-x64.exe` | Standalone Executable |
| **macOS** | `violence-v0.9.9-macos.dmg` | Disk Image (Drag & Drop) |
| **macOS** | `violence-v0.9.9-macos.pkg` | Installer Package |
| **macOS** | `violence-v0.9.9-macos.zip` | Application Bundle Archive |
| **Linux** | `violence-v0.9.9-linux-x86_64.AppImage` | AppImage |
| **Linux** | `violence-v0.9.9-linux-amd64.deb` | Debian / Ubuntu Package |
| **Linux** | `violence-v0.9.9-linux-x86_64.rpm` | Fedora / RHEL Package |
| **Updates Metadata** | `update.json` | OTA Update Manifest |
