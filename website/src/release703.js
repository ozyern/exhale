/*
 * Exhale 1.0.703 — Centralized Release Data, Media Config & Complete 601 -> 703 Changelog.
 *
 * ZERO third-party product/OS/brand names anywhere in public copy, badges, headlines,
 * alt text, or changelog entries.
 *
 * Synced 1:1 with `.tmp/promo_703/changes_since_601.md` and the v3 promo scripts.
 */

export const VERSION_703 = '1.0.703'
export const CODE_703 = '703'
export const RELEASE_DATE_703 = 'December 2026'

export const REPO_URL = 'https://github.com/ozyern/exhale'
export const RELEASES_URL = `${REPO_URL}/releases`
export const RELEASE_TAG_703_URL = `${REPO_URL}/releases/tag/v${VERSION_703}`
export const APK_703_URL = `${REPO_URL}/releases/download/v${VERSION_703}/Exhale-${VERSION_703}.apk`
export const WIN_703_URL = `${REPO_URL}/releases/download/v${VERSION_703}/Exhale-Setup-${VERSION_703}.exe`

export const RELEASE_ASSETS_703 = {
  android: {
    label: 'Download for Android',
    meta: `Universal APK · v${VERSION_703}`,
    href: APK_703_URL,
  },
  windows: {
    label: 'Download for Windows',
    meta: `64-bit Installer · v${VERSION_703}`,
    href: WIN_703_URL,
  },
}

/**
 * Centralized hero & promo media configuration.
 * Never references local absolute paths — strictly web-served public assets.
 */
export const MEDIA_703 = {
  heroBg: '/hero/hero_703_bg.webp',
  heroBgSm: '/hero/hero_703_bg-1280.webp',
  logo: '/logo-703-256.webp',
  logoLg: '/logo-703.webp',
  ribbonsBg: '/promo703/cycles_ribbons.webp',
  hallBg: '/promo703/cycles_hall.webp',
  amberBg: '/promo703/cycles_amber.webp',
  emblemBg: '/promo703/cycles_emblem.webp',
  shatterBg: '/promo703/cycles_shatter.webp',
  filmManifest: '/promo703/manifest.json',
  filmTargetSrc: '/media/promo_703.mp4',
  filmPoster: '/hero/hero_703_bg.webp',
}

/**
 * Verified native captures from Exhale 703 (spotless 07:03 status bar, Man's Best Friend only).
 * Mobile captures: 1440x3216 (9 / 20.1) + 720w responsive WebP.
 * Desktop captures: 1920x1200 (16 / 10) + 1080w responsive WebP.
 */
export const SHOTS_703 = {
  phoneSetup: {
    id: 'mobile_setup_emerald',
    src: '/shots/703/mobile_setup_emerald.webp',
    srcSm: '/shots/703/mobile_setup_emerald-720.webp',
    width: 1440,
    height: 3216,
    label: 'Theme picker',
    caption: 'Candlelit gold and a green cloak, live behind every screen.',
    alt: 'Exhale 703 Theme picker showing the dark emerald and candlelit gold option selected with pure black toggle and live dock preview.',
    kind: 'mobile',
  },
  phoneAlbum: {
    id: 'mobile_album_emerald',
    src: '/shots/703/mobile_album_emerald.webp',
    srcSm: '/shots/703/mobile_album_emerald-720.webp',
    width: 1440,
    height: 3216,
    label: 'Album view',
    caption: 'Full-bleed artwork flowing straight into the lossless tracklist and glass dock.',
    alt: 'Exhale 703 album view for Man’s Best Friend by Sabrina Carpenter with Lossless badge and floating dock.',
    kind: 'mobile',
  },
  phonePlayer: {
    id: 'mobile_now_playing',
    src: '/shots/703/mobile_now_playing.webp',
    srcSm: '/shots/703/mobile_now_playing-720.webp',
    width: 1440,
    height: 3216,
    label: 'Now Playing',
    caption: 'One shared seek bar tinted by the cover, Hi-Res Lossless at a glance.',
    alt: 'Exhale 703 Now Playing screen for Manchild by Sabrina Carpenter showing Hi-Res Lossless playback and artwork-tinted controls.',
    kind: 'mobile',
  },
  phoneMenu: {
    id: 'mobile_glass_popups',
    src: '/shots/703/mobile_glass_popups.webp',
    srcSm: '/shots/703/mobile_glass_popups-720.webp',
    width: 1440,
    height: 3216,
    label: 'More Options',
    caption: 'Live menus that refract what sits directly behind them.',
    alt: 'Exhale 703 More Options popup floating over blurred Manchild playback controls.',
    kind: 'mobile',
  },
  phoneOutput: {
    id: 'mobile_sound_output',
    src: '/shots/703/mobile_sound_output.webp',
    srcSm: '/shots/703/mobile_sound_output-720.webp',
    width: 1440,
    height: 3216,
    label: 'Phone output',
    caption: 'Switch speakers, headsets, or direct routes without leaving the song.',
    alt: 'Exhale 703 Sound Output sheet floating cleanly over blurred Manchild controls.',
    kind: 'mobile',
  },
  phoneLyrics: {
    id: 'mobile_synced_lyrics',
    src: '/shots/703/mobile_synced_lyrics.webp',
    srcSm: '/shots/703/mobile_synced_lyrics-720.webp',
    width: 1440,
    height: 3216,
    label: 'Word-synced lyrics',
    caption: 'Reversible 420 ms morph from cover to word-by-word lyrics.',
    alt: 'Exhale 703 word-synced lyrics view for Manchild with clean header controls and Hi-Res Lossless status.',
    kind: 'mobile',
  },
  phoneChem: {
    id: 'mobile_sound_chem',
    src: '/shots/703/mobile_sound_chem.webp',
    srcSm: '/shots/703/mobile_sound_chem-720.webp',
    width: 1440,
    height: 3216,
    label: 'Sound Chem',
    caption: 'Your listening minutes, synced across phone and PC with no double counts.',
    alt: 'Exhale 703 Library screen showing Your Music Chem card for December and emerald-tinted navigation icons.',
    kind: 'mobile',
  },
  phoneSettings: {
    id: 'mobile_settings_unified',
    src: '/shots/703/mobile_settings_unified.webp',
    srcSm: '/shots/703/mobile_settings_unified-720.webp',
    width: 1440,
    height: 3216,
    label: 'Settings',
    caption: 'Every pane restyled with redrawn icons tinted to your active theme.',
    alt: 'Exhale 703 redesigned Settings screen in dark emerald and gold with crisp themed icons.',
    kind: 'mobile',
  },
  phoneUpdateSettings: {
    id: 'mobile_update_settings',
    src: '/shots/703/mobile_update_settings.webp',
    srcSm: '/shots/703/mobile_update_settings-720.webp',
    width: 1440,
    height: 3216,
    label: 'Update settings',
    caption: 'Version 1.0.703 with crisp switches and clean inline changelog access.',
    alt: 'Exhale 703 Update Settings showing version 1.0.703 and emerald toggles.',
    kind: 'mobile',
  },
  phoneUpdate: {
    id: 'mobile_software_update',
    src: '/shots/703/mobile_software_update.webp',
    srcSm: '/shots/703/mobile_software_update-720.webp',
    width: 1440,
    height: 3216,
    label: 'Software update',
    caption: 'Luminous emerald update card with highlights and offline release notes.',
    alt: 'Exhale 703 Software update screen featuring the forged emerald emblem and version 1.0.703.',
    kind: 'mobile',
  },
  deskAlbum: {
    id: 'desktop_album_emerald',
    src: '/shots/703/desktop_album_emerald.webp',
    srcSm: '/shots/703/desktop_album_emerald-1080.webp',
    width: 1920,
    height: 1200,
    label: 'Album view',
    caption: 'Candlelit gold and dark emerald mist behind your entire library.',
    alt: 'Exhale 703 desktop album page for Man’s Best Friend over the candlelit gold and emerald theme.',
    kind: 'desktop',
  },
  deskFull: {
    id: 'desktop_player_full',
    src: '/shots/703/desktop_player_full.webp',
    srcSm: '/shots/703/desktop_player_full-1080.webp',
    width: 1920,
    height: 1200,
    label: 'Full-bleed player',
    caption: 'Edge-to-edge cover art, translucent controls, and progress in the cover’s own colours.',
    alt: 'Exhale 703 desktop full-bleed player showing Manchild by Sabrina Carpenter with Hi-Res Lossless badge.',
    kind: 'desktop',
  },
  deskSplit: {
    id: 'desktop_player_split',
    src: '/shots/703/desktop_player_split.webp',
    srcSm: '/shots/703/desktop_player_split-1080.webp',
    width: 1920,
    height: 1200,
    label: 'Split-view lyrics',
    caption: 'Artwork and lyrics side by side, flowing word by word in step with the track.',
    alt: 'Exhale 703 desktop split-view player with Manchild artwork on the left and word-synced lyrics on the right.',
    kind: 'desktop',
  },
  deskOutput: {
    id: 'desktop_sound_output',
    src: '/shots/703/desktop_sound_output.webp',
    srcSm: '/shots/703/desktop_sound_output-1080.webp',
    width: 1920,
    height: 1200,
    label: 'Desktop output',
    caption: 'Reworked Sound Output popup floating right over the live player.',
    alt: 'Exhale 703 desktop Sound Output popup floating above the full-bleed Manchild player.',
    kind: 'desktop',
  },
  deskVideo: {
    id: 'desktop_floating_video',
    src: '/shots/703/desktop_floating_video.webp',
    srcSm: '/shots/703/desktop_floating_video-1080.webp',
    width: 1920,
    height: 1200,
    label: 'Cinema video player',
    caption: 'Floating glass controls, live captions, ambient colour glow, and a compact detached window.',
    alt: 'Exhale 703 desktop cinema video player with floating glass controls and captions.',
    kind: 'desktop',
  },
  deskLyrics: {
    id: 'desktop_immersive_lyrics',
    src: '/shots/703/desktop_immersive_lyrics.webp',
    srcSm: '/shots/703/desktop_immersive_lyrics-1080.webp',
    width: 1920,
    height: 1200,
    label: 'Immersive Lyrics',
    caption: 'Words fly forward as sung with edge beams, subtle clock, and optional emerald light.',
    alt: 'Exhale 703 desktop Immersive Lyrics stage mid-chorus with luminous edge beams and clock.',
    kind: 'desktop',
  },
  deskSettings: {
    id: 'desktop_settings_unified',
    src: '/shots/703/desktop_settings_unified.webp',
    srcSm: '/shots/703/desktop_settings_unified-1080.webp',
    width: 1920,
    height: 1200,
    label: 'Unified desktop settings',
    caption: 'Visual layout pickers, theme-tinted controls, and one intensity slider driving every surface.',
    alt: 'Exhale 703 desktop Settings pane showing Lyrics and Immersive options with emerald toggles.',
    kind: 'desktop',
  },
}

export const THEME_PREVIEW_SCREENS = [
  { id: 'album', label: 'Album', shot: SHOTS_703.phoneAlbum },
  { id: 'player', label: 'Player', shot: SHOTS_703.phonePlayer },
  { id: 'menu', label: 'Menu', shot: SHOTS_703.phoneMenu },
  { id: 'lyrics', label: 'Lyrics', shot: SHOTS_703.phoneLyrics },
  { id: 'settings', label: 'Settings', shot: SHOTS_703.phoneSettings },
]

export const AUDIO_POINTS_703 = [
  {
    title: 'Direct USB driver & exclusive mode',
    body: 'Hands raw samples straight to your DAC and bypasses the system mixer completely.',
  },
  {
    title: 'Native lossless playback',
    body: 'Zero forced resampling, cleaner stereo depth, and honest Hi-Res Lossless reporting.',
  },
  {
    title: 'Reworked Sound Output on both apps',
    body: 'A single clear output sheet over the live song makes switching speakers and routes effortless.',
  },
  {
    title: 'Shared lyrics & seek pipeline',
    body: 'One seek bar tinted by your artwork and first lyrics arriving in about two seconds.',
  },
]

export const DESKTOP_MODES_703 = [
  { id: 'full', label: 'Full-bleed', shot: SHOTS_703.deskFull },
  { id: 'split', label: 'Split view', shot: SHOTS_703.deskSplit },
  { id: 'album', label: 'Album hall', shot: SHOTS_703.deskAlbum },
]

/**
 * Exact 8 upgrades from the launch promo's spinning orbital ring.
 */
export const EIGHT_UPGRADES_703 = [
  {
    id: 'search',
    label: 'Smarter search',
    headline: 'Every source, at once.',
    body: 'Search asks every source in parallel, ranks matches itself, forgives typos and other scripts, and plays each song’s own mix again.',
    tag: 'Mobile · Desktop',
    shot: SHOTS_703.phoneAlbum,
    accent: '#41d98a',
  },
  {
    id: 'mixing',
    label: 'Beat-matched mixing',
    headline: 'Transitions on the beat.',
    body: 'Smooth tempo-matched mixing bridges consecutive tracks on desktop so playlists move like a single continuous set.',
    tag: 'Desktop',
    shot: SHOTS_703.deskFull,
    accent: '#f08a4b',
  },
  {
    id: 'cards',
    label: 'Lyric cards and videos',
    headline: 'Share the exact verse.',
    body: 'Export your favourite lines as a clean card, story image, or word-synced clip inside a quiet share sheet.',
    tag: 'Mobile',
    shot: SHOTS_703.phoneLyrics,
    accent: '#e8a26a',
  },
  {
    id: 'mini',
    label: 'A mini player on top',
    headline: 'Always within reach.',
    body: 'Pin a compact floating mini player above every window, paired with a tray panel and quick playback controls.',
    tag: 'Desktop',
    shot: SHOTS_703.deskVideo,
    accent: '#63b8e8',
  },
  {
    id: 'shortcuts',
    label: 'Shortcuts you can change',
    headline: 'Rebind every key.',
    body: 'Press Ctrl+K for quick search, open the shortcut guide anytime, and customize bindings right inside unified Settings.',
    tag: 'Desktop',
    shot: SHOTS_703.deskSettings,
    accent: '#3ed27e',
  },
  {
    id: 'downloads',
    label: 'Downloads that resume',
    headline: 'Never start over.',
    body: 'Dropped connections pick up where they stopped across both apps, plus local playlists upload cleanly from phone to PC.',
    tag: 'Mobile · Desktop',
    shot: SHOTS_703.phonePlayer,
    accent: '#f2c166',
  },
  {
    id: 'faster',
    label: 'Faster starts',
    headline: 'Ready before you blink.',
    body: 'A persistent shader cache, idle rendering pause when minimized, and faster menu composition cut waiting across the board.',
    tag: 'Mobile · Desktop',
    shot: SHOTS_703.phoneMenu,
    accent: '#7ce8a8',
  },
  {
    id: 'sync',
    label: 'Sound Chem & Settings',
    headline: 'One ledger, everywhere.',
    body: 'Cloud sync, portable export and import, no double counting across phone and PC, restyled Settings, and a luminous update screen.',
    tag: 'Mobile · Desktop',
    shot: SHOTS_703.phoneChem,
    alternates: [
      { id: 'chem', label: 'Sound Chem', shot: SHOTS_703.phoneChem },
      { id: 'settings', label: 'Settings', shot: SHOTS_703.phoneSettings },
      { id: 'update', label: 'Update', shot: SHOTS_703.phoneUpdate },
    ],
    accent: '#d9a441',
  },
]

export const MEASURED_NUMBERS_703 = [
  { metric: '~0.5 s', before: 'from ~2.3 s', label: 'Something on screen after launch' },
  { metric: '~2.2 s', before: 'from ~4.1 s', label: 'Home ready' },
  { metric: '~15 ms', before: 'from ~150–200 ms', label: 'Popup drawn after a press' },
]

/**
 * Complete filterable 601 -> 703 changelog mapped directly from `.tmp/promo_703/changes_since_601.md`.
 * Zero third-party names.
 */
export const CHANGELOG_703 = [
  {
    id: 'design',
    category: 'mobile',
    group: 'Theme, surface & navigation',
    summary: 'Dark emerald and candlelit gold theme, refined Liquid Glass material, and redesigned Settings.',
    items: [
      { tag: 'NEW', cat: 'mobile', title: 'Dark emerald & gold theme', body: 'Candlelit gold and a green cloak behind every page, paired with emerald accents for active controls.' },
      { tag: 'NEW', cat: 'desktop', title: 'Two-page setup with live theme picker', body: 'Pick your surface and watch the whole backdrop respond immediately; updates pre-fill your name and show once.' },
      { tag: 'NEW', cat: 'desktop', title: 'Matching 1.5 s animated splash', body: 'The same opening animation launches both the mobile and desktop apps.' },
      { tag: 'IMPROVED', cat: 'mobile', title: 'Shared Liquid Glass material', body: 'Refined refraction, top-lit rim highlights, and a 4.5:1 contrast floor across dock, menus, popups, and sheets.' },
      { tag: 'IMPROVED', cat: 'desktop', title: 'Single live glass intensity slider', body: 'Glass menus, popups, and sheets draw over the live page from one control on desktop.' },
      { tag: 'IMPROVED', cat: 'mobile', title: 'Dock physics & gesture polish', body: 'Spring travel, subtle squash, and finger-tracking across the navigation dock.' },
      { tag: 'IMPROVED', cat: 'mobile', title: 'Restyled Settings & sub-pages', body: 'Redrawn vector icons tinted to your active theme across both mobile and desktop panes.' },
      { tag: 'IMPROVED', cat: 'desktop', title: 'Redesigned About & Software Update', body: 'Luminous update screen with highlights and bundled offline notes on both apps.' },
    ],
  },
  {
    id: 'player',
    category: 'desktop',
    group: 'Player, lyrics & video',
    summary: 'Reborn full-bleed desktop player, Immersive Lyrics stage, floating cinema video, and reversible mobile transitions.',
    items: [
      { tag: 'NEW', cat: 'desktop', title: 'Full-bleed desktop player & split view', body: 'Cover flight from the dock, full-bleed stage, word-synced split view, and artist info cards.' },
      { tag: 'NEW', cat: 'desktop', title: 'Immersive Lyrics stage', body: 'Words fly forward as sung with edge beams, clock overlay, word icons, and optional emerald lighting.' },
      { tag: 'NEW', cat: 'desktop', title: 'Floating glass cinema video player', body: 'Colour glow, live captions, and a compact detached window that stays smooth as you move.' },
      { tag: 'NEW', cat: 'mobile', title: 'Share lyrics as card, story, or video', body: 'Export selected lines as a proportioned card, story frame, or word-synced video clip.' },
      { tag: 'NEW', cat: 'desktop', title: 'Progress bars in the cover’s colours', body: 'Seek and progress bars adapt to whatever album artwork is playing.' },
      { tag: 'IMPROVED', cat: 'mobile', title: 'Reversible 420 ms Now Playing ↔ lyrics', body: 'Cover docks cleanly from lyrics and queue in one continuous movement.' },
      { tag: 'IMPROVED', cat: 'mobile', title: 'Lyric cleanup & re-sync control', body: 'Credits stripped from the top of lyrics with a one-tap re-sync button.' },
      { tag: 'IMPROVED', cat: 'mobile', title: 'Video quality & pinch fill or fit', body: 'Pick playback quality and pinch to fill or fit directly on mobile.' },
    ],
  },
  {
    id: 'audio',
    category: 'audio',
    group: 'Audio & playback pipeline',
    summary: 'Bit-perfect output, reworked Sound Output sheets, and tempo-matched desktop transitions.',
    items: [
      { tag: 'NEW', cat: 'audio', title: 'Bit-perfect output', body: 'Direct USB driver, exclusive mode, and mixer bypass keep audio untouched from source to output.' },
      { tag: 'NEW', cat: 'audio', title: 'Beat-matched mixing between songs', body: 'Desktop transitions lock tracks smoothly on tempo between sequential songs.' },
      { tag: 'IMPROVED', cat: 'audio', title: 'Reworked Sound Output', body: 'Cleaner clear-dark output popup on desktop and sheet on mobile for instant route switching.' },
      { tag: 'IMPROVED', cat: 'audio', title: 'One seek bar coloured by artwork', body: 'Shared across player and lyrics for continuous visual feedback.' },
      { tag: 'FIXED', cat: 'audio', title: 'Equalizer black screen crash', body: 'Resolved the black screen issue when opening the equalizer alongside menu and theme stability fixes.' },
    ],
  },
  {
    id: 'search-sync',
    category: 'desktop',
    group: 'Search, library & cross-device',
    summary: 'Parallel typo-tolerant search, editable shortcuts, always-on-top mini player, and Sound Chem cloud sync.',
    items: [
      { tag: 'NEW', cat: 'desktop', title: 'Parallel search across every source', body: 'Ranks results itself, forgives typos and other scripts, and plays a searched song’s own mix again.' },
      { tag: 'NEW', cat: 'desktop', title: 'Ctrl+K quick search & editable shortcuts', body: 'Jump anywhere immediately, inspect the shortcut sheet, and rebind keys to fit your workflow.' },
      { tag: 'NEW', cat: 'desktop', title: 'Always-on-top mini player & tray panel', body: 'Keep compact playback floating above other work without leaving the app open full screen.' },
      { tag: 'NEW', cat: 'desktop', title: 'Home moods, Listen Again & reorderable sections', body: 'Shape the desktop Home view around what you listen to most.' },
      { tag: 'NEW', cat: 'mobile', title: 'Upload local playlists to desktop', body: 'Send playlists created on your phone straight up so they arrive on your PC.' },
      { tag: 'NEW', cat: 'mobile', title: 'Sound Chem cloud sync & portable export', body: 'Listening minutes counted across phone and PC with export, import, and zero double counting.' },
    ],
  },
  {
    id: 'hood',
    category: 'engine',
    group: 'Under the hood',
    summary: 'Shared lyrics engine, persistent shader cache, resumable downloads, and mobile gesture stability.',
    items: [
      { tag: 'NEW', cat: 'engine', title: 'One lyrics engine for both apps', body: 'Shared parallel lookup brings first lyrics in around two seconds with instant cached repeats.' },
      { tag: 'NEW', cat: 'engine', title: 'Persistent shader cache', body: 'Compiled shaders persist across runs so desktop popups open in ~15 ms (~23–30 ms first open).' },
      { tag: 'NEW', cat: 'engine', title: 'Idle painting pause & memory reclaim', body: 'Nothing draws while minimized and unused memory is handed back cleanly.' },
      { tag: 'IMPROVED', cat: 'engine', title: 'Faster starts & resumable downloads', body: 'Interrupted downloads resume cleanly; measured desktop first frame improved from ~2.3 s to ~0.5 s.' },
      { tag: 'FIXED', cat: 'mobile', title: 'Back gesture continuity', body: 'Eliminated jumps on quick second swipes or cancelled back gestures.' },
      { tag: 'FIXED', cat: 'mobile', title: 'More Options & Theme crash fixes', body: 'Fixed stability issues when opening the More Options menu and Theme settings.' },
    ],
  },
]
