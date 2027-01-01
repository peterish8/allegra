# Allegra

<p align="center">
  <img src="docs/assets/allegra-social.png" alt="Allegra: good music, ready when you are. The Allegra Home page in a browser beside the LuvLyrics lyrics view on an Android phone." width="100%">
</p>

Good music, ready when you are. Search a song, press play and read along as every line lights up
in time. **Allegra** is the player on the web and on Windows, and **LuvLyrics** is Allegra on
Android. All three ship from this repository.

[![CI](https://github.com/peterish8/allegra/actions/workflows/ci.yml/badge.svg)](https://github.com/peterish8/allegra/actions/workflows/ci.yml)
[![LuvLyrics for Android](https://github.com/peterish8/allegra/actions/workflows/luvlyrics-android.yml/badge.svg)](https://github.com/peterish8/allegra/actions/workflows/luvlyrics-android.yml)
[![Licence: GPL-3.0](https://img.shields.io/badge/licence-GPL--3.0-informational)](./LICENSE)

## Get it

| App | Download | Updates |
| --- | --- | --- |
| **Allegra on the web** | [allegramusic.vercel.app](https://allegramusic.vercel.app) | Every deploy, for everyone |
| **Allegra for Windows** | [`allegra.exe`](https://github.com/peterish8/allegra/releases/download/desktop-latest/allegra.exe) from the [`desktop-latest` release](https://github.com/peterish8/allegra/releases/tag/desktop-latest) | The site inside updates with every deploy; the window updates itself at its next launch |
| **LuvLyrics for Android** | [`LuvLyrics.apk`](https://github.com/peterish8/allegra/releases/download/apk-latest/LuvLyrics.apk) from the [`apk-latest` release](https://github.com/peterish8/allegra/releases/tag/apk-latest) | In the app, **About → Updates** shows the version and installs new builds |

The APK installs outside the Play Store, so Android asks once to allow installs from your browser
or file manager. Allegra for Windows needs the WebView2 runtime, which Windows 11 and most
Windows 10 PCs already have.

`desktop-latest` is rebuilt from `main` once its checks pass. LuvLyrics releases are started by hand, and each
one also gets its own `v<version>` tag.

## What it does

**Lyrics**

- Time-synced lyrics from LRCLIB, with Lyrica and BetterLyrics as fallbacks.
- When a song has only plain lyrics, the lines are spread across its length, so they still scroll
  with the music.
- Lyric translation, and karaoke on the web that turns the vocals down on your own device.

**Listening**

- A live catalog with search, artists, albums and moods, plus voice search on Android.
- Native Android playback (Kotlin and Media3), with a mini player you can swipe and scrub.
- A tablet layout on Android: the player stands beside the page, and artists and search use the whole width.
- Downloads and offline playlists on Android, so music keeps playing without a connection.
- Luvs: a swipeable feed of songs for finding something new.

**Your library**

- Liked songs, playlists, recent plays and Quick Picks, kept in sync between phone and web once
  you sign in with Google.
- Import from a Spotify export or a CSV.
- Listening Stats: top songs and artists, what's on repeat, your listening hours and tempo.
- A home screen widget with four pinned playlists.

**Together**

- Share a song or playlist as a link or as a scannable LuvLyrics code.
- Connect: control playback on another of your devices, or move the music to it.
- Play on both: your Android phone and tablet play the same song in step (both need LuvLyrics 2.2.0).
- Friends: see what your friends are listening to on Android.
- LuvLink: listen along with friends in a shared room.
- Blends: one playlist made from two people's taste.

**Windows**

- Taskbar controls and progress, a jump list of recent playlists, global shortcuts and an
  always-on-top mini player. See the [desktop README](apps/desktop/README.md).

## Repository layout

```
apps/web          Allegra on the web: Next.js 16 App Router, React 19, Tailwind v4, Motion
apps/api          Node 22, Express and TypeScript, deployed as one Vercel Function with the site
apps/luvlyrics-android  LuvLyrics for Android: Kotlin, Jetpack Compose, Media3
apps/mobile       the React Native LuvLyrics before 2.0.0, retired and kept for reference
apps/desktop      Allegra for Windows: Rust, tao and wry, a WebView2 window around the live site
workers/faces     Cloudflare Worker for profile pictures (not deployed yet)
packages/shared   types and pure rules shared by the web, API and phone
packages/connect  playback routing, sessions and queue rules for Connect
convex/           Google sign-in, listener data, Connect, LuvLink, Blends and retention
docs/             codebase map, architecture, contracts and workflows
tests/            contract, infra, Convex, browser end-to-end and performance tests
```

## Architecture

```
Browser (Next.js, React 19)            Android (Kotlin, Compose, Media3)
          |                                         |
          `--------------------+--------------------'
                               |
                 Vercel: /api -> Express (apps/api)
                   |-- JioSaavn, then Gaana          catalog and audio, server-side
                   |-- iTunes Search                 artwork
                   |-- LRCLIB, Lyrica, BetterLyrics  time-synced lyrics
                   `-- Convex                        sign-in, library, Connect, LuvLink, Blends
```

- **On the web, every provider call is server-side.** These providers expect a mobile client, which
  has no origin and no CORS preflight. A browser has both, so the API makes the calls. The Android
  app also asks YouTube Music and a small song service directly.
- **Seeking depends on byte ranges.** Clients follow a 302 from /api/stream/:id and request ranges
  directly. The browser fallback forwards Range and preserves the upstream 206.
- **Each device plays its own audio.** Connect and LuvLink send player state and commands through
  Convex; no audio passes through the API. A phone takes commands while LuvLyrics is open or
  playing in the background.
- **The phone works offline.** Its library lives in SQLite, and an outbox retries sync when the
  connection comes back.

More: [architecture](docs/architecture.md) · [API contract](docs/api-contract.md) ·
[Connect contract](docs/connect-contract.md) · [LuvLink contract](docs/luvlink-contract.md)

## Run it locally

Node 22 is what CI uses.

```bash
git clone https://github.com/peterish8/allegra && cd allegra
npm install                                # npm workspaces: one install at the root

cp apps/api/.env.example apps/api/.env     # works as is; no keys needed
npm run dev                                # web on :5173, API on :8080
```

Open http://localhost:5173. Search, playback, lyrics, translation, public recommendations and
karaoke work with no keys. Google sign-in, library sync and Connect need Convex; see
[Google sign-in setup](docs/auth-convex-google.md). Without it, guest data stays in memory.

Keyboard on the web: `Space` play or pause, `←` `→` seek 5 seconds, `Ctrl K` or `⌘ K` search,
`Esc` closes the player.

### The Android app

`apps/luvlyrics-android` needs JDK 17 and the Android SDK. A build of your own installs beside the real
LuvLyrics and cannot reach its data.

```bash
cd apps/luvlyrics-android && ./gradlew :app:installDebug
```

Its rules are in [`apps/luvlyrics-android/CLAUDE.md`](apps/luvlyrics-android/CLAUDE.md), and its
[code map](.planning/luvlyrics-android/CODEMAP.md) says where each feature lives.

### Allegra for Windows

On Windows with Rust (stable, MSVC) and the WebView2 runtime:

```bash
cd apps/desktop && cargo build --release
```

## Checks

```bash
npm run typecheck && npm run lint && npm test   # web, API, shared packages and Convex
cd apps/luvlyrics-android && ./gradlew :app:testDebugUnitTest :app:lintDebug   # the Android app
```

Pull requests run these checks for the apps they touch, plus CodeQL. The Android app's release build is
also opened on an emulator. On `main`, the Windows build runs when a change touches it and publishes its
release. [Workflows](docs/workflows.md) explains each trigger and what each gate
proves.

## Docs

- [Codebase map](docs/current-codebase.md): where each feature lives and what changed recently.
- [Docs index](docs/README.md): architecture, contracts, workflows and setup.
- [Web design system](DESIGN.md) and [LuvLyrics style guide](.planning/luvlyrics-android/DESIGN.md).
- [Audit reference](audit/CODEBASE-KNOWLEDGE.md) and [fix backlog](audit/FIX-BACKLOG.md).

## Providers and licence

Allegra and LuvLyrics are a personal project. They use unofficial community API wrappers and play
audio outside a licensed player, so this is not a licensed commercial music service and isn't
offered as one. The `UnifiedSong` boundary is where a licensed provider would plug in without
changing the interface.

The source code is under [GPL-3.0](./LICENSE); [CREDITS.md](./CREDITS.md) lists adapted code and
upstream terms. The code licence grants no rights to recordings, lyrics, artwork or third-party
fonts, and the project is not affiliated with the providers it reads from.

Policy drafts live at `/privacy`, `/terms` and `/copyright` on the site. Before publishing them,
fill the operator's details in `packages/shared/legal.ts`. After deploying Convex, run
`npx convex run account:backfillLastActive` once so the retention job covers older profiles. These
engineering controls are not a legal review or a compliance certification.
