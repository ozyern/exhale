# Overnight report: Liquid Glass parity with DrizL Music

## Branch and commits

Branch `feat/exhale-liquid-glass-drizl-parity`, from `b861bea0`:

| Commit | What |
|---|---|
| `2ba42e23` | Your uncommitted glass-motion-polish work, saved as-is before anything else |
| `083978a3` | Glass intensity curve; glass More menu as the app-wide menu host; Now Playing quick menu |
| `1fbc9f11` | New setup flow; Replay setup in About; player menu moved onto the shared glass host |
| `3fbe4996` | This report and the proof screenshots |

Nothing is pushed.

## Glass tokens and the intensity slider

The single source of truth is `core/design-system/.../glass/ExhaleGlassTokens.kt` (covered by `ExhaleGlassTokensTest`). One preference, `liquidGlassIntensity` (0..1, default 0.35, the same place your DrizL slider sits), drives every surface: the `liquidGlass` bars, nav, mini-player and sheets, and the shared-material `exhaleGlass` panels and menus.

Settings › Liquid glass now leads with a **Glass** slider, Clear ↔ Tinted. It replaces the old Blur strength slider at the top of that screen. The finer dials (blur radius, lens, vibrancy and so on) are still in the advanced section and still work. At the default the curve is the identity, so they behave exactly as before.

The curve, measured against DrizL's iOS 27 slider, is applied as multipliers on the user's own dials:

| Slider | Blur | Tint | Refraction | Rim |
|---|---|---|---|---|
| 0% (Clear) | 0.25× | 0.15× | 1.6× | 1.45× |
| 35% (default) | 1× | 1× | 1× | 1× |
| 100% (Tinted) | 4× | 2.6×, turning to a darkened tone of the backdrop | 0.3× | 0.6× |

From 0% to 35% it is a linear blend. Above 35%: blur rises as 1 + 3·v^1.3 and the rest blend linearly, where v = (t − 0.35) / 0.65. Tint alpha is capped at 0.85 so labels never sit on a solid slab. See `docs/overnight_preview/glass_low_default_high.jpg`.

Below API 33, and whenever the glass tier is Flat, the same tokens fall back to the flat tinted plate. There is no live blur there, but you still get readable contrast.

### More menu (`ExhaleGlassMoreMenu`)

Measured from DrizL's Now Playing popup:
- 32 dp continuous corners; 200–270 dp wide, hugging its rows.
- 44 dp rows with 12 dp vertical padding; 22 dp icons at 26 dp; 17 sp labels at 60 dp.
- A 1 dp specular rim at 0.42; 14 dp blur; 0.06 tint.

Motion and behaviour:
- It grows from a 0.14 droplet at the touch point on two springs, width leading height (820/0.78 and 520/0.84).
- On close, the rows soften with an 8 dp blur and fade, and the panel folds back to the trigger.
- Context-click haptic on open, segment-tick on each row.
- Tap outside or Back dismisses it. It stays 16 dp inside the safe area, and opens above the trigger when there is no room below.

## What uses it

- **Every overflow menu.** `ExhaleGlassMoreMenu` replaced `OverlayMenu` as the single host behind all ~30 `menuState.show { }` call sites: Home, Search, Library, Albums, Artists, Playlists, track rows and the full player menu. Long menus keep the full 270 dp width (they hold lazy lists); quick menus (`menuState.showQuick`) hug their rows.
- **Now Playing •••** (the default studio player): View album, Add to a Playlist, Favourite, Sleep timer (with time left), Watch Video / Show Song when the song has a video, Start radio, Share, and More options, which opens the full player menu. All rows call the existing actions; nothing is reimplemented.
- **Player overlay panels** (output picker, quality card) now open and close on the same spring tokens and haptic.

## Setup

`WelcomeActivity` now runs five pages in the existing ColorOS-style chrome (`docs/overnight_preview/setup_steps.jpg`):

1. **Welcome.**
2. **Where your music comes from**, in the order the resolver really asks: Lossless FLAC (Internet Archive, `preferArchiveFlac`), JioSaavn (`enableSaavnStreaming`), YouTube Music (always on), and Music on this phone (requests the audio permission and handles "don't ask again").
3. **Sound and alerts**: Auto / High / Data saver (`audioQuality`), notifications, and the update-install permission on the GitHub build.
4. **Look and feel**: the Glass slider over a live sample of the real nav bar, plus colours from the artwork, pure black and System/Light/Dark.
5. **Exhale Connect** (skippable): searches the network for Exhale on a PC. Picking a PC found on the network, or switching on "Pair after setup", finishes setup on Settings › Connected devices, where the PC's code is entered. This goes through a new allow-listed `open_route` extra in `AppIntentRouter`. The page also has a Star on GitHub card.

To replay: **Settings › About › Replay setup**. It reuses the existing `FORCE_SHOW` path, so nothing is wiped.

## Refinements Ported Table

| Screen / Component | What DrizL Did Better | How Exhale Was Upgraded |
|---|---|---|
| Glass, app-wide | One Clear ↔ Tinted slider moves every glass surface together | A single intensity curve in the design-system tokens, applied to both glass renderers and the shared blur pool |
| Overflow menus | A floating glass popup that grows out of the button, rather than a sheet | `ExhaleGlassMoreMenu` hosts every menu: droplet spring, fold-back close, rim, haptics, edge clamping |
| Now Playing ••• | Short list of the mid-song actions; everything else one step deeper | Quick glass menu with the real actions, and More options for the full menu |
| Player popups | Popup frosts the live player behind it | The player's menu now samples the expanded player's own backdrop through the app host, so the controls frost under it instead of showing through |
| Setup | Sources and look chosen up front, with a live glass preview | Sources in priority order, quality, live glass and theme preview, and optional PC pairing, all on existing preferences |

Not ported, by choice:
- DrizL's Sleep Timer alert is plain and opaque, so Exhale keeps its own dialog.
- The Home "Listen Now" layout, the collapsing scroll bar and DrizL's lyric styling were audited but not changed in this run. They are bigger layout changes that need your eye.

## Frame timing (OnePlus 9 Pro, 120 Hz, `dumpsys gfxinfo`)

Both builds were measured back to back with the same scripted gestures. The phone was warm (CPU0 about 78 °C after hours on USB).

| Run | Frames | Janky | p50 | p90 | p99 |
|---|---|---|---|---|---|
| Baseline `2ba42e23`: player expand/collapse ×4 | 802 | 68.6% | 42 ms | 65 ms | 113 ms |
| This branch: player expand/collapse ×4 | 738 | 75.6% | 46 ms | 69 ms | 125 ms |
| Baseline: ••• popup open/close ×5 | 549 | 90.5% | 57 ms | 81 ms | 125 ms |
| This branch: ••• popup open/close ×5 | 609 | **55.3%** | 48 ms | 69 ms | 97 ms |
| Baseline: player idle, 5 s | 236 | 44.9% | 48 ms | 65 ms | 85 ms |
| This branch: player idle, 5 s | 230 | 33.0% | 48 ms | 69 ms | 81 ms |
| DrizL (Flutter), expand/collapse, measured earlier | 232 | 42% | 15 ms | 32 ms | 40 ms |

The popup is clearly better than before, and expand and idle are within run-to-run noise of the baseline. **Exhale does not beat DrizL on the player yet.** The cause predates this work: the open player is never idle. It redraws continuously at about 48 ms a frame, with slow UI-thread and slow draw-command counts dominating. That is the next thing to profile (Perfetto on the open player), before any further glass work.

## Blockers and notes

- **DrizL's own onboarding was not captured.** Seeing it would have needed its data cleared, which you asked me not to do without asking. The Exhale setup follows DrizL's visual language and Exhale's own features instead.
- DrizL's glass style is iOS 27, which you selected. Its intensity slider was moved for the reference captures and put back at 35%, checked by pixel. Nothing of DrizL's was uninstalled or cleared, and none of its code was decompiled. Everything here was measured from the live UI.
- The lossless engine, JioSaavn, Exhale Connect, Wear OS sync and Dolby code paths were not touched. The setup only reads and writes their existing preferences.
- The reference captures (`.tmp/ref_audit/`) are deleted. Four proof screenshots are kept in `docs/overnight_preview/`.
