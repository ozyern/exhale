<p align="center">
  <img src="assets/img.png" width="150" alt="Exhale Logo">
</p>

<h1 align="center">Exhale</h1>

<p align="center">
  <em>A fast, open-source music player for Android and Windows that doesn't suck.</em>
</p>

<p align="center">
  <a href="https://github.com/ozyern/exhale/releases/latest"><img src="https://img.shields.io/github/v/release/ozyern/exhale?label=release&style=for-the-badge&labelColor=0d1117&color=F5B700" alt="Latest release"></a>
  <a href="https://github.com/ozyern/exhale/releases"><img src="https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fozyern%2Fexhale%2Fmaster%2Fassets%2Fdownloads.json&style=for-the-badge&labelColor=0d1117" alt="Total downloads (GitHub and SourceForge)"></a>
  <a href="https://github.com/ozyern/exhale/releases/latest"><img src="https://img.shields.io/badge/platform-Android%208.0%2B%20%C2%B7%20Windows%2010%2F11-F5B700?style=for-the-badge&labelColor=0d1117" alt="Android 8.0+ and Windows 10/11"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-F5B700?style=for-the-badge&labelColor=0d1117" alt="License: GPL-3.0"></a>
</p>

---

## What is this?

Welcome to **Exhale**. Honestly, I just got tired of music apps that look clunky and run poorly, so I built this.

The goal was simple: combine the slick, glassy look of Apple Music with the straightforward layout of Spotify. I added what I'm calling a "Brina Glass" effect — the background is a slow, moving gradient that blurs behind frosted glass panels. It looks great while music is playing.

I also spent way too much time on the animations. Scrolling feels bouncy, buttons actually react when you press them, and the whole thing recolors itself to match your album art. It's the little things.

And since 1.0.506 there's **Exhale for Windows** too — the same library, lyrics and sound on your PC, in a desktop app built the way Apple Music is on the Mac.

## Screenshots

### Android

<p align="center">
  <img src="assets/screenshots/home.jpg" width="19%" alt="Home" />
  <img src="assets/screenshots/player.jpg" width="19%" alt="Now playing" />
  <img src="assets/screenshots/lyrics.jpg" width="19%" alt="Synced lyrics" />
  <img src="assets/screenshots/immersive-lyrics.jpg" width="19%" alt="Immersive lyrics" />
  <img src="assets/screenshots/software-update.jpg" width="19%" alt="Software update" />
</p>

### Windows

<p align="center">
  <img src="assets/screenshots/desktop-home.jpg" width="98%" alt="Exhale for Windows: Home" />
</p>
<p align="center">
  <img src="assets/screenshots/desktop-player.jpg" width="49%" alt="Exhale for Windows: Now playing" />
  <img src="assets/screenshots/desktop-lyrics.jpg" width="49%" alt="Exhale for Windows: Synced lyrics" />
</p>
<p align="center">
  <img src="assets/screenshots/desktop-immersive-lyrics.jpg" width="49%" alt="Exhale for Windows: Immersive lyrics" />
  <img src="assets/screenshots/desktop-about.jpg" width="49%" alt="Exhale for Windows: Settings, Software Update" />
</p>

## Features

**Look and feel**

- **Brina Glass UI** — live, dynamic backdrop blurs. (Shoutout to [Haze](https://github.com/chrisbanes/haze) for making this possible.)
- **Dynamic theming** — the app's colors adapt to whatever album art is on screen, and you can build your own themes from scratch.
- **Always-on display** — a nice now-playing screen when your phone's idle.

**Listening**

- **Lossless and Hi-Res Lossless** — FLAC for many songs, new and mainstream releases included, whenever a lossless copy is available. A badge shows what you are hearing.
- **USB DAC support** — bit-perfect output at the track's own rate, through Android 14's mixer or Exhale's own USB driver on any supported Android version, with volume set on the DAC. [How it works](https://exhale.ozyern.me/lossless/)
- **Stream & offline** — play directly or download tracks for when you've got no signal.
- **Synced lyrics** — real-time, line-by-line lyrics that follow the track.
- **Built-in equalizer** — tweak the sound to taste.
- **Android Auto** — take it on the road.

**Everything else**

- **Scrobbling** — Last.fm and ListenBrainz support so your listening history stays yours.
- **Discord Rich Presence** — show off what you're playing.
- **Music Together** — listen in sync with friends.
- **Backup & restore** — your library and settings, portable.

**On Windows**

- **Apple Music's layout** — a glass sidebar (Library, Pins, the FLAC Store, your playlists) and a floating player bar.
- **Music videos up to 2160p** — with the lyrics laid over the picture, and the video keeps playing in the player bar when you close the full player.
- **Serious audio** — Dolby passthrough to your receiver or soundbar, WASAPI exclusive mode, a high-quality resampler, and lossless copies from your own folders played in place of the stream.
- **At home on the desktop** — media keys, the Windows media panel, the tray, Discord and Last.fm.
- **Updates itself** — it finds new releases on GitHub, checks them against their checksum and installs them.

Built in Kotlin with Jetpack Compose throughout — no legacy Views anywhere. The Windows app is Compose Multiplatform, playing through libmpv.

## Want to try it?

Grab the latest `.apk` from the [Releases](https://github.com/ozyern/Exhale/releases) page and sideload it.
F-Droid is coming soon.

**Requirements:** Android 8.0 (API 26) or newer.

On **Windows 10 or 11 (64-bit)**, download `Exhale-Setup-<version>.exe` from the same release — every
release carries both the APK and the Windows setup. It installs for your user only, with no admin
rights, updates itself from then on, and *Uninstall Exhale* in Installed apps removes it again.

## Building from source

You'll need **JDK 21** and **SDK Platform 37**.

```bash
git clone https://github.com/ozyern/Exhale.git
cd Exhale
./gradlew assembleUniversalDebug
```

The APK lands in `app/build/outputs/apk/universal/debug/`.

There are five ABI flavors, so plain `assembleDebug` builds all of them — use `assembleUniversalDebug`
for one APK that runs anywhere, or `assembleArm64Debug` if you're only testing on a modern phone.

For the **Windows app** you'll need the JetBrains Runtime 21 (JBR) and libmpv:

```powershell
powershell -ExecutionPolicy Bypass -File desktop\scripts\fetch-libmpv.ps1   # libmpv-2.dll, once
.\gradlew.bat :desktop:run                                                # run it
powershell -ExecutionPolicy Bypass -File desktop\scripts\build-installer.ps1 -Unsigned   # Exhale-Setup-<version>.exe
```

The setup lands in `desktop/build/installer/`. More in the [Contributing Guidelines](CONTRIBUTING.md).

## Credits

A massive thanks to the original developer of **OpenTune**. Exhale is built directly on top of their
work — without it, this project wouldn't exist. Check out the OG repo:
[OpenTune by Arturo254](https://github.com/Arturo254/OpenTune).

This branch is built on **[Convx](https://github.com/cosmictaserdev-creator/Convx)** by CosmicTaser and its contributors.

Also adapted from:

- **[BitChord](https://github.com/kushagrasinghx/BitChord)** by kushagrasinghx (GPL-3.0): the lyrics share card and its sheet.
- **[liquid_glass_easy](https://pub.dev/packages/liquid_glass_easy)** by Ahmed Gamil (MIT, © 2025): the tab bar capsule's motion.

## Contributing

Pull requests are always welcome — a bug fix, a UI tweak, even a typo. Check out the
[Contributing Guidelines](CONTRIBUTING.md) if you want to dive in.

## Privacy

Exhale has no account of its own, no ads and no analytics. It connects only to the services that play
and describe your music, and the optional ones (Last.fm, ListenBrainz, Discord) stay off until you turn
them on. The full list is in the [privacy policy](PRIVACY.md), and the Windows installer shows it before
anything is installed.

## Code signing policy

Free code signing provided by [SignPath.io](https://about.signpath.io/), certificate by
[SignPath Foundation](https://signpath.org/).

Windows releases are built from this repository by GitHub Actions
([release workflow](.github/workflows/release.yml)) and signed only after a manual approval for each
release.

- Committers and reviewers: [ozyern](https://github.com/ozyern)
- Approvers: [ozyern](https://github.com/ozyern)

Privacy: see the [privacy policy](PRIVACY.md). This program does not send any information to the
developer, and only connects to the services listed there.

## License

Exhale is released under the [GNU GPL v3](LICENSE).

---

<p align="center">
  Built for the Android and Windows community.
</p>
