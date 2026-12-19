# Exhale for Android: overhaul report

Branch `feat/exhale-drizl-bitchord-doomsday`. The work was done in gated commits and squashed into one before pushing; the hashes below are the originals.

| Phase | Commit |
|---|---|
| 1 Glass engine, dock, More Options | `0bb65479` |
| 2 Search | `9559b04a` |
| 6 Doomsday, sound output, player sheet, Home | `ac82e102` |
| 3 Polish, motion, docking | `f8b14ca1`, `4646b5d9` |
| 4 Bit-perfect output and BitChord features | `c00793d8`, `4072b427` |
| 5 About and Software Update | `4903d096` |
| 7 Setup, theme picker, Doomsday scene | in the final squash |

## Phase 1: glass
- The More Options popup is `V2OptionsMenuRows` (`V2PlayerMenus.kt`), shown by `ExhaleGlassMoreMenu` as a sibling inside the same window. Its backdrop is captured around the whole player in `AppRootContent.kt`, so the glass bends the live page.
- **Why the controls behind it had vanished:** the shader did it. The edge lens sampled inward, the highlight darkened every pixel, a 0.56 charcoal film lay on top and the blur flattened what was left. The green wire edge was the Doomsday rim shade `1FBF61`.
- Final tokens (`ExhaleGlassTokens.MoreMenu`): corner 40 dp squircle, width 216–264 dp, row 42 dp, blur 15 dp (minimum 6), saturation 1.3, lens 14/28 dp, dispersion 0.06, black shade 0.16, legibility 0.34, rim 0.8 dp at 0.42, shadow 0.28 at 24 dp.
- The Liquid Glass intensity slider drives this shared material everywhere, setup included.
- Dock: press 300/0.5, position 1000/1.0, velocity 250/0.65. The droplet swells **1.39×**, not the 1.08–1.12 asked for: DrizL measures about 1.4× on this phone, and matching it was the goal.
- Popup: opens 300/0.68, closes 700/0.92.

## Phase 2: search
- Exact title 1000; title with artist 1050; partial 620 × coverage² + 230 × title coverage; source rank 120/(1 + 0.18 × rank); plays 45 per tenfold above 1K; artist audience 100 per tenfold; official 70; video or album −90; covers, karaoke and slowed copies −420.
- Results below 0.45 of the best score are dropped. Copies within 4 s of each other are merged.

## Phase 4: BitChord v1.10–v1.11.1 upgrades ported
| Upgrade | In Exhale |
|---|---|
| Bit-perfect output | Direct USB driver, AAudio exclusive, Android 14 mixer. Routes: `playback/audio/bitperfect` |
| Faster starts | Sources race, with a 900 ms head start for the preferred one |
| Safer downloads | Partial files resume; warning when storage is low |
| Expired links | Dropped 15 minutes before they run out |
| Crossfade | Headroom of 1/√(sum of gains), so overlaps peak at 1.19 and not 1.41. This is a trim, not a limiter |
| Lyrics | Enhanced LRC: syllables, singers, background vocals |
| Library search | Ignores accents and width |
| Swipe to queue | On by default |
| Better Bluetooth codec | "Switch to LDAC" row. Codecs are never downgraded |
| Vocal slider (ONNX) | **Plan only, not built** |

## Phase 5: About and Software Update
- Cards, emblem, checking, available, downloading, paused, ready and "What's new" states follow ColorOS 17.
- ColorOS itself slides from About to Update. The hero expansion was asked for, so that is what was built.
- To see every state in a preview build, hold the version number on the Software Update page.

## Phase 6: Doomsday, sound output, Home
- DrizL's Sound Output popup, BitChord's player-to-dock motion, lyrics and queue transitions, Top Picks, and progress and volume bars coloured from the cover.
- Pure Black measured RGB(0,0,0). Christmas content was removed.
- The "Bring your YouTube Music library" card is gone from Home. Sign-in is under the account button.

### The Doomsday scene
The first version, green stained glass, did not look like the film and was replaced. The new one follows the poster supplied: a candlelit gold tapestry, light from above and one green cloak. It is **original art generated for Exhale**, not the poster, so it can ship in a public repository.

| Layer | Values |
|---|---|
| Picture | `doomsday_hall.webp`, 864×1920, 124 KB, decoded once and shared |
| Dimming behind lists | black 0.42 top, 0.55 at 16 %, 0.58 at 72 %, 0.22 at the foot |
| Strength per place | lists 1.0, setup welcome 0.45, theme card 0.2 |
| Candle haze (AGSL) | drawn at 1/8 size; `#2A1708` → `#B0732B`, core `#FFD68A`; alpha (0.04 + 0.20 body + 0.10 core) × light mask; time × 0.045 |
| Dust | 18 motes at 1/3 size, 80 % gold `#E9BE6B`, 20 % emerald `#22D36B`, alpha 0.22–0.56 |
| Pure Black on | black 0.52 → 0.78 at 16 % → solid `#000000` from 30 % down |
| Canvas | `#080502` → `#06140C` |
| Movement | 30 ms steps, drifts 20 s, then rests; stops when covered or in the background |

It shows behind Home, Radio, Library, Explore, Search, Settings and setup, and in Now Playing only when a song has no cover.

## Phase 7: setup, matched to DrizL
- Two pages: a welcome with a name field, then one page for theme, glass, accent and language, sources, quality, permissions and extras. Every control writes its real setting at once.
- **Default and Doomsday** are two live glass cards side by side. Picking one pours the new scene out from the touch point. The same two cards are in Settings → Appearance → Theme.
- Replay it from Help & About, or with
  `adb shell am start -n com.ozyern.exhale.preview/com.ozyern.exhale.WelcomeActivity --activity-clear-task --ez FORCE_SHOW true`.

## Found and fixed on the way
- **Crash:** opening Google sign-in and pressing Back killed the app every time. The page's back button lensed a capture that contained it. It now has its own backdrop; three out of three tries pass.

## Frame times
Measured with `dumpsys gfxinfo` on the OnePlus 9 Pro (1440p, 120 Hz), optimised preview build, Doomsday on:

| Action | Median | 90th | Janky | GPU median |
|---|---|---|---|---|
| Home scroll | 34–36 ms | 48 ms | 70–83 % | 11 ms |
| Library scroll | 40 ms | 53 ms | 78 % | 8 ms |
| Switching tabs | 40 ms | 57 ms | 77 % | 9 ms |
| Switching theme in setup | 44 ms | 65 ms | 91 % | 10 ms |

**The 120 Hz target is not met.** A 120 Hz frame has 8.3 ms. DrizL measured 18/26 ms (median/90th) on its dock and 7/15 ms in its player. Home scrolled at 36/46 ms before the Doomsday scene was added, so the scene did not make it slower.

App unit tests: 565 run, 0 failed, 1 skipped.

## Not verified
- Bit-perfect output has not been tried with a USB DAC, and the LDAC row not with headphones.
- The YouTube client race, syllable lyrics and Chinese library search pass their tests but were not watched on the phone.
- About and Update were not checked in light mode or offline.
- Haptics fire; how they feel cannot be judged from here.
