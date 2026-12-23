<div align="center">

<br/>
<br/>

<img src="Logo.png" alt="Violence app icon: a glowing blue V inside a glass orb" width="200" />

# Violence

### Open-Source Music Streaming Client

Made by **Yashaswa Chhatbar** & **Namra Kapadia**

<br/>

[**Download**](#download) · [**About This Fork**](#about-this-fork) · [**Screenshots**](#screenshots) · [**Features**](#features) · [**Disclaimer**](#disclaimer) · [**License**](#license)

<br/>
<br/>

<a href="https://rookieenough.github.io/Orion-Data/app/?id=violence-music">
  <img src="https://raw.githubusercontent.com/RookieEnough/Orion-Store/main/assets/orion-badge.png" alt="Get it on Orion Store" height="48" />
</a>
&nbsp;&nbsp;
<a href="https://github.com/yashaswahuh/Violence/releases/latest">
  <img src="https://img.shields.io/badge/GitHub_Releases-v1.0.0-181717?style=for-the-badge&logo=github&logoColor=white" alt="Download from GitHub Releases" height="42" />
</a>
&nbsp;&nbsp;
<a href="https://yashaswahuh.is-a.dev/Violence/">
  <img src="https://img.shields.io/badge/Web_Player-Launch-0A84FF?style=for-the-badge&logo=googlechrome&logoColor=white" alt="Launch Web Player" height="42" />
</a>
&nbsp;&nbsp;
<a href="https://discord.gg/jngUbkBnxw">
  <img src="https://img.shields.io/badge/Join_Discord-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Join Discord" height="42" />
</a>

</div>

## Download

- **Android & Android TV:** Install via **[Orion Store](https://rookieenough.github.io/Orion-Data/app/?id=violence-music)** or grab the latest APK from **[GitHub Releases](https://github.com/yashaswahuh/Violence/releases/latest)**.
- **Web Player:** Use directly in your browser at **[yashaswahuh.is-a.dev/Violence](https://yashaswahuh.is-a.dev/Violence/)** (with the companion browser extension).
- **Desktop (Windows, macOS & Linux):** Work in progress — builds are being polished and will arrive soon.

## About this fork

**Violence Music** is created and maintained by **Yashaswa Chhatbar** and **Namra Kapadia**, built as a fork of BitChord's open-source foundation with its own design, audio engine, and features.

- **License:** Licensed under the GNU General Public License v3.0 (GPL-3.0).
- **Modifications:** Actively developed and modified starting October 30, 2026.
- **Credit:** Built on BitChord's open-source foundation; maintained independently and not endorsed by YouTube, Google, Spotify, Last.fm, or Apple.

### What's Different in Violence
- **Pixelfall & Floating Glows:** **Pixelfall** (curved glow, falling colour streaks, and beat-reactive lighting driven by cover art) is now the default look, alongside **Floating Glows** and **Enhanced Liquid Glass** in Settings > Appearance.
- **OKLCH True Art Color:** Cover accents are extracted and balanced in OKLCH so muted covers keep their real character instead of turning neon, and neutral covers stay clean.
- **Native Rust Audio DSP:** Equalizer, AutoEQ, crossfeed, loudness, spatial audio, transition filter, resampling, and version alignment run in a native Rust library (`native/rust/violence_rust`) for smoother playback and smaller APKs.
- **Best Part, Sing Mode & Smart Playlists:** Multi-signal chorus detection with a 15-second track preview, opt-in vocal attenuation in Lyrics, per-device AutoEQ/Crossfeed profiles, and local On Repeat, Forgotten Favorites, and Deep Cuts mixes.
- **Automatic In-App Updates:** Checks our own `update.json` (with GitHub Releases fallback), pops up when a new release is out, downloads the matching APK in-app, verifies SHA-256, and hands it straight to the installer.
- **Zero Upstream Telemetry:** All upstream telemetry, presence pings, and update servers are stripped. Nothing phones home.
- **Sharing & Identity:** Tilt-reactive Reflective song share card, Replay posters, local profiles, and NFC tap-to-share (`violence://`).

### Third-Party Disclaimer
Violence is not affiliated with or endorsed by YouTube, Google, Spotify, Last.fm, or Apple. All trademarks, service marks, trade names, and logos belong to their respective owners. Users are solely responsible for complying with the terms of service of any third-party platforms they access through this software. The user interface of Violence is inspired by Apple Music.

---

<div align="center">

<img src="Banner.svg" alt="Violence: the next generation music experience" width="100%" />

<br/>

<h1><a id="screenshots"></a>Screenshots</h1>

<p align="center">
  <img src="screenshots/home.png" alt="Home: Top Picks for You and Recents" width="170" />
  &nbsp;
  <img src="screenshots/now-playing.png" alt="Now Playing with full-bleed album art" width="170" />
  &nbsp;
  <img src="screenshots/library-replay.png" alt="Library with the Replay 2026 card" width="170" />
  &nbsp;
  <img src="screenshots/headphone-calibration.png" alt="Headphone calibration" width="170" />
  &nbsp;
  <img src="screenshots/nfc-sharing.png" alt="NFC sharing and Quick Receive" width="170" />
</p>

<br/>

<h1><a id="features"></a>Features</h1>

<table>
  <tr>
    <td width="50%" valign="top">

#### Playback
- **Search, browse and play** anything available on YouTube Music, plus a dedicated **Radio** tab.
- **Hi-Res lossless audio** — FLAC/ALAC from a configured module source, with YouTube Music as fallback.
- **Gapless playback with true crossfade**, adjustable 0–12s.
- **Automix [Beta]** — DJ-style transitions with beat-matching, tempo-stretching, and cover-art blends.
- **Best Part & 15s Preview** — detects the chorus via SponsorBlock, YouTube heatmaps, and synced lyrics, with a subtle scrubber highlight and 15-second preview from any song menu.
- **Opt-in Sing Mode** — toggle real-time Mid/Side vocal attenuation directly inside Lyrics.
- **Smart On-Device Playlists** — local **On Repeat**, **Forgotten Favorites**, and **Deep Cuts** mixes in Library.
- **Offline downloads** — save tracks with embedded metadata, plus local music library integration.
- **Apple-like lyrics animation** — credit to [binimum](https://github.com/binimum/am-lyrics).

#### Connectivity & Accounts
- **Sign in with your Google account** for personalized content.
- **Spotify integration** — connect your account to play your playlists and Liked Songs.
- **Discord Rich Presence** — in-app login, live track/artist/album and progress.
- **Scrobbling** to Last.fm and ListenBrainz.
- **Pluggable sources** — add, edit, test and health-check module sources.
- **Jam (Listen Together) & Handoff** — sync listening with up to 15 members on Android, wake-up notice, profile identities, link sharing, and one-tap cross-device handoff. Joining or leaving a Jam keeps your own queue.
- **In-app profiles & friends** — 24 avatars, custom accent color, local friends list, and link sharing without requiring a Google sign-in.
- **Universal link sharing & NFC** — `violence://` links, QR codes, Reflective share cards, and tap-to-share over NFC.
- **Playlist import** — bring in playlists from Spotify or Apple Music links.

    </td>
    <td width="50%" valign="top">

#### Experience
- **Pixelfall (default)** — curved glow, falling colour streaks, stippled grain, and beat-reactive lighting with True Art Color built in.
- **Floating Glows & Enhanced Liquid Glass** — luminous glass skin and real lens glass controls in Settings > Appearance.
- **Animated album canvas** — motion artwork on the now-playing screen.
- **Word-synced lyrics** — word/syllable-level highlighting from [lrc.red](https://lrc.red), [BiniLyrics](https://github.com/binimum), [BetterLyrics](https://github.com/better-lyrics/better-lyrics), [PaxSenix](https://lyrics.paxsenix.org), [LyricsPlus](https://github.com/ibratabian17/YouLyPlus), [SimpMusic](https://github.com/maxrave-dev/SimpMusic), [Unison](https://unison.boidu.dev), [Megalobiz](https://www.megalobiz.com), [KuGou](https://www.kugou.com), [LRCLIB](https://lrclib.net), [Musixmatch](https://www.musixmatch.com), and [Genius](https://genius.com).
- **Whole-cover album and playlist pages** — full cover across the top with a blurred backdrop behind the title and buttons.
- **Replay** — your listening stats and personality, shareable as a poster.
- **Alternate app icons** — choose your launcher icon in Settings; default is the blue V orb.

#### Controls & Tweaks
- **Per-output audio profiles** — save and auto-apply AutoEQ, Crossfeed, and Wi-Fi quality per headset or USB DAC.
- **Per-network audio quality** — separate quality ceilings for Wi-Fi and mobile data.
- **AutoEQ headphone correction** — pick your headphone model from the built-in database or load a custom curve.
- **Headphone crossfeed (bs2b)** — Subtle, Natural, and Jan Meier presets.
- **Bit-perfect USB exclusive output** — sends lossless tracks to a USB DAC unchanged. Thanks to [Mornye](https://github.com/mornyeapp/Mornye) for the reference.
- **Playback speed, skip silence, sleep timer & system equalizer**.
- **Stats for nerds** — codec, bit depth, sample rate, and audio pipeline details.
- **UI effects** — optional visual effects in Settings > Appearance (Pixel Card, Pixel Transition, Dither, Spotlight Card, animated text, Number Ticker, Pixel Blast).
- **Multi-platform** — Android phone, Android TV, Wear OS remote, installable Web PWA, and Desktop (Windows, macOS & Linux — work in progress, arriving soon).

    </td>
  </tr>
</table>

</div>

---

<div align="center">

<h1><a id="disclaimer"></a>Disclaimer & Legal Notice</h1>

Violence is an independent, open-source third-party audio player and client. It is **not** associated with Google LLC, YouTube Music, Deezer, Telegram, or any of their parent companies.

* **No Media Hosting:** Violence does not host, upload, or store copyrighted music files. It operates strictly as an interface to scan local device storage or stream media directly from public, public-facing, or user-authenticated APIs.
* **Fair Use & API Usage:** This software is created solely for personal research, educational, and fair-use purposes. The user is entirely responsible for ensuring their usage aligns with their local copyright laws and YouTube Terms of Service.
* **No Ad-Blocking Guarantee:** While Violence focuses on providing a clean listening environment, it does not guarantee permanent bypasses or modifications to commercial third-party platform conditions.
* **Copyleft:** Violence is free software under the GPLv3. Any distribution must come with the Corresponding Source under the same license.

</div>

---

<div align="center">

<h1><a id="license"></a>License</h1>

This project is licensed under the **GNU General Public License v3.0 (GPLv3)**. See the [LICENSE](LICENSE) file for details.

Fonts used by the visual skins (Inter, Bodoni Moda, Cormorant Garamond, Anton) are under the SIL Open Font License 1.1; see [NOTICE](NOTICE).

</div>
