/*
 * The 1.0.601 announcement.
 *
 * Drawn by `pages/Release601.jsx` (`layout: 'connect'`), in the key visual's language that
 * 1.0.506 introduced — the black stage, the light ribbons, poster-size lines — around this
 * release's own story: one library playing across a phone, a PC and a watch.
 *
 * Every claim is a commit on the way to 1.0.601. `heroImage` is the backdrop behind the hero's
 * devices; swap it here to restyle the hero without touching the page.
 */

export const RELEASE_601 = {
  version: '1.0.601',
  code: 601,
  date: 'November 2026',
  dateISO: '2026-11-30',
  kicker: 'Release',
  read: '5 min read',

  /** Draw this release with the Connect page. */
  layout: 'connect',

  /** The light behind the hero's devices. */
  heroImage: '/hero/banner-bg-601.png',

  title: 'Exhale 1.0.601',
  tagline: ['One library.', 'Every screen you own.'],
  dek: 'Your phone, your PC and now your watch play as one: start a song on one, see it live on the others with its lyrics in step, and send it wherever you are. A new Exhale, rebuilt from the ground up, that keeps everything you had.',

  eyebrow: 'Now on Wear OS',

  facts: [
    { label: 'Version', value: '1.0.601' },
    { label: 'Android', value: '8.0 or later, universal' },
    { label: 'Windows', value: '10 and 11, 64-bit' },
    { label: 'Wear OS', value: 'Installed from the phone app' },
    { label: 'License', value: 'GPL-3.0' },
  ],

  chapters: [
    { id: 'film', label: 'Watch' },
    { id: 'connect', label: 'Connect' },
    { id: 'watch', label: 'Watch app' },
    { id: 'player', label: 'Player' },
    { id: 'sound', label: 'Sound & lyrics' },
    { id: 'update', label: 'Update' },
    { id: 'get', label: 'Get 1.0.601' },
  ],

  connect: {
    eyebrow: 'Exhale Connect',
    intro: 'Phone. PC. Watch.',
    line: 'Start it anywhere. Hear it where you are.',
    lede: 'Pair your phone with Exhale for Windows once, on the same Wi-Fi, and the two find each other by themselves from then on. Whatever plays on one shows on the other, live, with its progress and lyrics in step — and either one is a remote for the other.',
    beats: [
      { k: 'Live', t: 'The other device’s song, in your player.', b: 'When your PC is playing, your phone’s own player shows it: the cover, the progress, the lyrics, and “On your PC” under the artist. The same the other way round.' },
      { k: 'Remote', t: 'Every control reaches the device that plays.', b: 'Play, pause, skip and seek from the phone and the PC answers; from the PC and the phone does. Pick a new song on either and it plays on the device that is playing.' },
      { k: 'Continue', t: 'Send it on, mid-song.', b: '“Continue on PC”, “Continue on phone” and “Continue on watch” carry the queue across at the second it was at.' },
      { k: 'Everywhere', t: 'Your notification follows it too.', b: 'The lock screen, the notification and quick settings show the real progress of the song on the PC or the watch, and their buttons drive it.' },
      { k: 'Library', t: 'Likes and history, on both.', b: 'A song you like on one is liked on the other, and your listening history is one history.' },
      { k: 'Steady', t: 'A link that keeps up.', b: 'A dropped Wi-Fi link is noticed in seconds and joined again by itself, and Settings has a Reconnect for when you want it now.' },
    ],
  },

  watch: {
    eyebrow: 'Exhale for Wear OS',
    line: 'On your wrist. Or out of it.',
    beats: [
      { k: 'Now Playing', t: 'Your music, at a glance.', b: 'The song from your phone or your PC, its cover washed across the watch face, play, skip and the crown for volume.' },
      { k: 'Speaker', t: 'Play on the watch itself.', b: 'Hand the queue to the watch and it plays through its own speaker or your earbuds, streamed through the phone, then hand it back at the same second.' },
      { k: 'Lyrics', t: 'The words, live.', b: 'The line being sung, lit, following the song wherever it plays.' },
      { k: 'Volume', t: 'A volume control you can see.', b: 'A ring with its level and large plus and minus buttons, for watches whose crown keeps to itself.' },
      { k: 'Installed for you', t: 'Comes with the phone app.', b: 'The watch app ships inside the Android app and updates with it.' },
    ],
  },

  player: {
    eyebrow: 'The player',
    line: 'Rebuilt around the cover.',
    beats: [
      { k: 'Hero', t: 'The player in the cover’s own colours.', b: 'The artwork fills the top of the screen and washes into the controls, with live cover art where the song has it.' },
      { k: 'Lyrics', t: 'From cover to lyrics in one move.', b: 'The cover shrinks into the lyrics header and the title rides with it, the way it should.' },
      { k: 'Dock', t: 'A dock that morphs.', b: 'The bar folds, stretches and refracts under your finger, and pages grow out of the tile that opens them.' },
      { k: 'Glass', t: 'Lighter glass.', b: 'Menus and the output sheet are lighter frosted glass, centred where you expect them.' },
      { k: 'Refresh', t: 'Pull to refresh, the iOS way.', b: 'Eight spokes fill in as you pull and spin while it loads.' },
    ],
  },

  sound: {
    eyebrow: 'Sound',
    line: 'Lossless, and it shows.',
    tiles: [
      { stat: 'Hi-Res', t: 'Told apart from Lossless.', b: 'The quality badge names Hi-Res Lossless separately, with its light sweep, and names the source.' },
      { stat: '4×', t: 'Lossless that keeps up.', b: 'Lossless files are read over four ranges at once, so they start fast and stay lossless.' },
      { stat: '8D', t: 'The whole stage, turning.', b: '8D audio is back, beside smart automix that blends one song into the next.' },
    ],
  },

  lyrics: {
    eyebrow: 'Lyrics',
    line: ['Still', 'I', 'choose', 'to', 'be', 'in', 'love', 'with', 'you'],
    beats: [
      { k: 'Every source', t: 'Asked the way Exhale for Windows asks.', b: 'More songs find timed lyrics, and the right ones.' },
      { k: 'Romanized', t: 'Read along in any script.', b: 'Lyrics in other scripts come romanized by default.' },
      { k: 'Duets', t: 'Who sings what.', b: 'Duet lines sit left and right, with the singer marked.' },
    ],
  },

  update: {
    eyebrow: 'Updating',
    line: 'A new Exhale. Everything you had.',
    beats: [
      { k: 'Seamless', t: 'An ordinary update.', b: 'Install 1.0.601 over 1.0.506 like any update. Your library, playlists, likes, history, lyrics and downloads come across on first launch, and so do your settings and your YouTube sign-in.' },
      { k: 'Safe', t: 'A copy is kept first.', b: 'Before your library is brought into the new app, an untouched copy is put aside, so an update that is interrupted can never cost you it.' },
      { k: 'Setup', t: 'A new first run.', b: 'A fresh install opens on a setup in ColorOS 17’s look: glass, light and a floating bar at your thumb.' },
    ],
  },

  /** The 1.0.601 page's own content: the song it plays, and every screen on it (real captures). */
  page: {
    track: { title: 'Taste', artist: 'Sabrina Carpenter', seconds: 157 },
    trio: {
      pc: { src: '/shots/601-pc-home.jpg', alt: 'Exhale for Windows: Home with Top Picks for You, Recently Played and the player capsule along the bottom.' },
      phone: { src: '/shots/601-phone-home.jpg', alt: 'Exhale on Android: Home with Top Picks for You and the mini player above the tab bar.' },
      watch: { src: '/shots/601-watch-now.png', alt: 'Exhale on Wear OS: Taste by Sabrina Carpenter playing, its cover washed across the face.' },
    },
    relay: {
      line: 'Start it anywhere. Hear it where you are.',
      lede: 'Pair your phone with Exhale for Windows once, on the same Wi-Fi. From then on they find each other, and whatever plays on one shows on the other, live.',
      stations: [
        { stop: 'On your phone', kind: 'phone', title: 'Start a song on your phone.', body: 'Pick anything. If your PC is the one playing, the song goes there, and your phone shows it with “On your PC” under the artist.', src: '/shots/601-phone-home.jpg', alt: 'Exhale on Android, Home.' },
        { stop: 'On your PC', kind: 'pc', title: 'Your PC picks it up.', body: 'Its progress and lyrics stay in step on both screens, and either one is a remote for the other: play, pause, skip, seek.', src: '/shots/601-pc-home.jpg', alt: 'Exhale for Windows, Home, the song in the player capsule.' },
        { stop: 'On your watch', kind: 'watch', title: 'Your wrist has it too.', body: 'The watch shows what is playing on the phone or the PC, with its cover, and drives it. Continue on watch moves the song there, at the same second.', src: '/shots/601-watch-now.png', alt: 'Exhale on Wear OS, Now Playing.' },
      ],
      more: [
        { t: 'Your notification follows it.', b: 'The lock screen and quick settings show the real progress of the song on the PC or the watch, and their buttons drive it.' },
        { t: 'One library.', b: 'Like a song on one and it is liked on the other; your listening history is one history.' },
        { t: 'A link that keeps up.', b: 'A dropped Wi-Fi link is noticed in seconds and joined again by itself. Settings has Reconnect for when you want it now.' },
      ],
    },
    watch: {
      line: 'Exhale for Wear OS.',
      lede: 'The first release of the watch app. It ships inside the Android app and updates with it.',
      faces: [
        { caption: 'Now Playing.', body: 'The song from your phone or your PC, its cover across the face.', src: '/shots/601-watch-now.png', alt: 'Now Playing on the watch: Taste by Sabrina Carpenter, progress, play, skip.' },
        { caption: 'Lyrics, live.', body: 'The line being sung, lit, wherever the song is playing.', src: '/shots/601-watch-lyrics.png', alt: 'Lyrics on the watch: the line being sung in white, the lines around it dimmed.' },
        { caption: 'Volume you can see.', body: 'A ring with large plus and minus, for watches whose crown keeps to itself.', src: '/shots/601-watch-volume.png', alt: 'Volume on the watch: a ring at 17 percent with minus and plus buttons.' },
      ],
    },
    player: {
      line: 'A player rebuilt around the cover.',
      points: [
        { t: 'The cover’s own colours.', b: 'The artwork fills the top of the screen and washes into the controls, with live cover art where the song has it.' },
        { t: 'Cover to lyrics in one move.', b: 'The cover shrinks into the lyrics header and the title rides with it.' },
        { t: 'A dock that morphs.', b: 'It folds, stretches and refracts under your finger, and pages grow out of the tile that opens them.' },
        { t: 'Pull to refresh, the iOS way.', b: 'Eight spokes fill in as you pull and spin while it loads.' },
      ],
      shots: [
        { src: '/shots/601-phone-player.jpg', alt: 'The player: the cover across the top, its colours washing into the controls.' },
        { src: '/shots/601-phone-lyrics.jpg', alt: 'Lyrics: the cover shrunk into the header, the sung line lit.' },
      ],
    },
    sound: {
      line: 'Lossless, and it shows.',
      tiles: [
        { stat: 'Hi-Res', t: 'Told apart from Lossless.', b: 'The quality badge names Hi-Res Lossless separately, and names the source.' },
        { stat: '4×', t: 'Lossless that keeps up.', b: 'Files are read over four ranges at once, so they start fast.' },
        { stat: '8D', t: 'The whole stage, turning.', b: '8D audio is back, beside smart automix.' },
      ],
      lyrics: [
        { t: 'Lyrics from every source.', b: 'Asked the way Exhale for Windows asks, so more songs find timed lyrics, and the right ones.' },
        { t: 'Read along in any script.', b: 'Lyrics in other scripts come romanized by default, and duet lines sit left and right.' },
      ],
    },
    update: {
      line: ['A new Exhale.', 'Everything you had.'],
      carried: ['Your library', 'Playlists', 'Likes', 'Listening history', 'Lyrics', 'Downloads', 'Settings', 'YouTube sign-in'],
      before: { version: '1.0.506', src: '/shots/506-about-card.jpg', alt: 'About in 1.0.506: the gold card, saying Exhale is up to date.' },
      after: { version: '1.0.601', src: '/shots/601-phone-about.jpg', alt: 'About in 1.0.601: the card over the GTA VI artwork, saying Exhale is up to date.' },
      points: [
        { t: 'An ordinary update.', b: 'Install 1.0.601 over 1.0.506 like any update. Everything comes across on first launch.' },
        { t: 'A copy is kept first.', b: 'An untouched copy of your library is put aside before the move, so an interrupted update can never cost you it.' },
        { t: 'Dressed for the icon you pick.', b: 'With the GTA VI icon, the About card and Software Update wear its artwork too, and the changelog sits on the same glass.' },
      ],
      shots: [
        { src: '/shots/601-phone-about.jpg', alt: 'About: the Exhale 1.0.601 card over the GTA VI artwork.' },
        { src: '/shots/601-phone-update.jpg', alt: 'Software Update over the GTA VI artwork: Exhale 1.0.601 is up to date.' },
      ],
    },
  },

  everything: [
    {
      group: 'Exhale Connect',
      items: [
        'Pair once; the phone and PC reconnect by themselves on the same Wi-Fi',
        'The other device’s song, progress and lyrics live in your own player',
        'Every control and every new song goes to the device that is playing',
        'Continue on PC, phone or watch, at the same second',
        'System media controls follow the PC and the watch',
        'Likes and history synced both ways',
        'Fast dead-link detection and a Reconnect button',
      ],
    },
    {
      group: 'Wear OS — first release',
      items: [
        'Now Playing for the phone and the PC',
        'The watch as the speaker, streamed through the phone',
        'Live lyrics',
        'On-screen volume and the crown',
        'Bundled with, and updated by, the phone app',
      ],
    },
    {
      group: 'Player & design',
      items: [
        'Hero player in the cover’s colours, with live cover art',
        'Cover-to-lyrics morph with the title riding along',
        'Morphing dock; pages grow out of their tiles',
        'Lighter menu glass; centred output sheet',
        'iOS-style pull-to-refresh',
        'Setup in ColorOS 17’s look',
      ],
    },
    {
      group: 'Sound & lyrics',
      items: [
        'Hi-Res told apart from Lossless, with the source named',
        'Lossless read over four ranges at once',
        '8D audio and smart automix',
        'Lyrics asked of every source; romanized by default; duet alignment',
      ],
    },
    {
      group: 'Updating from 1.0.506',
      items: [
        'Library, playlists, likes, history, lyrics and downloads kept',
        'Settings and YouTube sign-in kept',
        'An untouched copy of the library kept before the upgrade',
      ],
    },
  ],
}
