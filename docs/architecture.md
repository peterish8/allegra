# Architecture — how Allegra actually works

The [current codebase map](current-codebase.md) points to the active source and recent changes.
This page explains the stable service boundaries and ownership rules.

```
                    ┌─────────────────────────────────────────────┐
  Browser           │  Vercel deployment                          │
  ───────           │                                             │
  Next.js shell ────┼──► apps/web  (Next.js App Router, static)   │
   • one <audio>    │                                             │
   • Web Audio mix  │    /api/*  ──► api/index.ts                 │
   • routes         │                └─ apps/api (Express)        │
                    └──────────┬──────────────────┬───────────────┘
                               │                  │
        ┌──────────────────────┘                  └──────────────┐
        ▼                                                        ▼
  Music providers                                         ┌─────────────┐
  (Saavn, Gaana, LRCLIB, …)                               │   Convex    │
  server-side only, never                                 │             │
  reachable from the browser                              │ • Google    │
                                                          │   sign-in   │
  Browser worker                                          │ • profiles  │
  • on-device Karaoke                                     │ • shares    │
  • optional local model cache                            └─────────────┘
```

## The three owners of state

| State | Owner | Why there |
|---|---|---|
| Identity (who you are) | **Convex Auth** | It holds the Google secret and signs session tokens. Our API never touches a credential. |
| Listener data (likes, playlists, recents, taste, play tally, shares) | **Convex** | Durable, and the API reaches it through one `UserStore` seam. |
| Cross-device library rows | **Convex** | Revisioned likes, playlist metadata/items, and tombstones use provider-qualified song refs; the phone's SQLite outbox retries offline writes. |
| Active playback session | **Convex Connect** | One authenticated device owns the player lease; other devices send acknowledged commands and can transfer a song, queue, and position. Audio always streams locally. |
| Song suggestions and radio | **Express catalog and relation lookup**, with per-instance cache | The active API derives suggestions from the catalog. Convex retains the older `songRelations` schema and secret-gated functions. |
| Profile pictures | **Cloudflare** (`workers/faces`), named in **Convex** (`convex/faces.ts`) | Built, not deployed: off until Convex has `FACES_URL` and `FACES_SECRET`. Only friends are sent a picture's address. |
| Karaoke output | **Browser memory / device storage** | The worker separates audio locally. A model may be cached locally; no stems or track audio are persisted by the API. |

Everything else — search results, lyrics, artwork, recommendations — is cache, and is allowed to be lost.

## Why the API and the web app ship together

`apps/web` is a Next.js app; `api/index.ts` is an Express app running as a Vercel Function. One
`vercel.json` builds both. The rewrite `/api/(.*) → /api` is ordered **before** Next's optional
catch-all route, which is the only reason Express still receives API requests at all.

That ordering is load-bearing and invisible when wrong: the site renders perfectly while every API
call 404s, so it reads as a frontend bug. `tests/infra/infra-files.test.mjs` asserts the rewrite
exists, and `vercel build` can be run locally to inspect the generated route table.

Express resolves the stream location and handles byte ranges when browsers need a same-origin fallback.

## Playback

One `<audio>` element lives in the App Router layout, so it survives every route change. Verified:
navigating `/discover → /library` keeps the *same* DOM node and playback continues uninterrupted.

Three invariants, each of which was a real bug:

1. **One funnel.** All play/pause goes through `requestPlayback(playing)`. Never `setIsPlaying(...)`
   *and* `audio.play()` from a component. The raw setter only syncs **from** the element's events.
2. **Load effects must not depend on `isPlaying`.** An effect listing it in deps that calls `.play()`
   re-fires on the user's own pause and instantly resumes — pause appears to do nothing.
3. **Seek pauses. Always resume.** Capture `wasPlaying`, set `currentTime`, resume if it was playing.

### Karaoke

Normal playback uses the original master. Karaoke keeps that element as the transport clock while a
browser worker produces an instrumental stream near the playhead. Seeking and synced lyrics stay on
the same clock. The worker returns both stems (instrumental, and vocals = mix − instrumental), so the
listener's Vocals / Bass & instruments faders mix two sample-aligned buffers; both at 100% is the
original. The mid-side fallback has no stems, so the faders are shown locked with a reason.
Listener preferences (theme, lyrics, karaoke mode and mix, analytics opt-out) live in
`localStorage['allegra-settings-v1']` on the device, never on the server. When the Mel-Band RoFormer model cannot load, cannot keep up, or the song exceeds
the device limit, the client falls back to local mid-side reduction or shows a capability message.

No API route starts a separation job, no track audio is uploaded, and no cloud GPU or per-song state
exists. The model may be cached in browser storage, but the derived audio remains local to the
listener's session.

## LuvLyrics for Android

`apps/luvlyrics-android` is one Kotlin module in Jetpack Compose. It replaced the React Native app
(`apps/mobile`, retired) from 2.0.0. The owners, with files in its
[code map](../.planning/luvlyrics-android/CODEMAP.md):

- **Sound and queue:** `play/Player.kt` over a Media3 service. It is the only queue owner.
- **Library:** `data/Library.kt` over a Room database, where every row carries its owner. An outbox table
  retries changes made offline (`data/LibrarySync.kt`).
- **Where the listener is:** `ui/Nav.kt`, one stack of pages per tab. A page left alone longer than its
  `Stay` is let go of; anything typed is kept.
- **Layout:** `Space` in `ui/Room.kt` decides everything from the window's size. From 840 dp wide there is a rail
  at the left; from 1000 dp wide, on its side, the player rests beside the page and grows into the full
  player from there. It is the same object as the mini player.
- **Songs:** YouTube Music and a small song service are asked directly, and answers are kept on the phone.

## Authentication

```
Browser ──► Convex Auth ──► Google ──► session JWT (RS256)
   │
   └──► Express API:  Authorization: Bearer <token>
                        ├─ guest token?   verify with JWT_SECRET (local, free)
                        └─ Convex token?  verify against Convex's published JWKS
```

Both kinds sit behind one `TokenVerifier` port, so routes never branch on which kind of caller they
have. Guest listening works with no Convex deployment at all.

Signing in calls `POST /api/auth/link` once, handing over the old guest token so likes and playlists
made before signing in follow the listener into their account. Guest likes and playlist rows merge through the library operation path. Taste counters and weights
use additive merging. Preserve acknowledgement handling and test retry behavior before changing this flow.

## Connect and library sync

`packages/connect` owns the playback-independent session rules. Web and mobile provide a player port
and a Convex transport; the transport listens to owned devices, player state, and command status. A
second device never receives audio bytes. It receives a `SongSnapshot` and playback commands, then
uses its own catalog, stream URL, or downloaded file. Transfer loads the current live position and
queue on the destination before it takes the active-player lease. The web adapter keeps the one
layout-owned `<audio>` element and sends play/pause through `requestPlayback`.

While another of the listener's devices plays, every pick and control made on a device goes to
that device (Spotify's rule): a song tapped in a list, voice, the phone's widget. A device makes
sound itself only when the listener chooses it, in the device list or by confirming "Play on this
phone" for a song only that phone has. A device that has not heard from the server since it
started listening (just opened, back from the background) waits up to 1.5 seconds before deciding,
because the state it holds may say it is the one playing. `decidePlaybackRoute` in
`packages/connect/src/routing.ts` is that rule on the web; `live/Connect.kt` is the phone's own version of it.

LuvLyrics for Android speaks the same protocol from its own Kotlin session (`live/Session.kt`), not from
`packages/connect`. From 2.2.0 it can also let several of the account's devices **sound at once**. One
device stays the owner: it reports the state and runs the commands. The others mirror its song and queue and
hold their sound to the position the stored state implies, by playing slightly faster or slower. They
measure the server's clock with `connect:clock`. This is for one listener's devices; LuvLink is for
several people. See [the contract](connect-contract.md#playing-on-several-devices-at-once).

A song's cover crosses devices as a link every device can load (`docs/connect-contract.md`), never
as one device's file, and a receiver looks a missing cover up by the song's ref.

The queue belongs to the session, not to a device: any controller can add a song (next, or at the
end), remove one, move one, or clear what is coming up, and the device that plays applies the
edit to its own queue and reports the result. Both players hand their queue over through the same
`queueStager` in `packages/connect`, so a song the device has not met is looked up while the songs
it already holds move at once.

Convex Presence owns online status. A heartbeat runs only while the app is visible or playing, and
the five-minute internal sweep removes expired commands and checks long-stale device registrations.
A device that leaves (sign-out, a closed tab, a backgrounded idle app) says so, and is offline at
once; one that dies without saying so is offline when its heartbeats run out, 150 seconds later.
Playback can be taken from an owner that is offline, at the position its song would have reached;
an owner that is online must confirm its pause first (`docs/connect-contract.md`).
The command mutation checks account ownership for both source and target and enforces the shared
rate cap. A recipient acknowledges only after its player adapter applies the command; the sender
subscribes to the final status and rolls back an unacknowledged optimistic control.

Likes and playlist items use `saavn:<id>` or `gaana:<id>` refs plus small song snapshots. The API
change feed keeps tombstones and revisions so offline writes cannot resurrect an item deleted on
another device. The web hydrates Saavn refs by catalog id; it displays Gaana snapshots directly and
only plays them after an exact Saavn title/lead-artist match. Mobile keeps downloads separate from
likes, applies local edits immediately, and retries its SQLite outbox after reconnecting. Quick Picks
read the same account taste and recent-play signals, so listening on one signed-in device informs
recommendations on the others.

## Seams worth knowing

| Port | Implementations |
|---|---|
| `UserStore` | `ConvexUserStore`, `MemoryUserStore` (tests, and local dev without Convex) |
| `TokenVerifier` | `GuestTokenVerifier`, `ConvexTokenVerifier`, `FirstMatchVerifier` |
| `CacheStore` | `MemoryCacheStore` |
| `TasteTally` | `ConvexTasteTally`, `MemoryTasteTally` (tests, and local dev without Convex) |

Each has a fake used by tests, which is why the suite runs with no network and no cloud account.

## Recommendations (Quick Picks)

`GET /api/recommendations` (`services/recommendations.ts`, no model) ranks the catalog for one
listener. `services/recommendationContext.ts` builds its input from the account:

- **Seeds:** now playing, the two latest plays and the two latest likes; the first four are used.
- **Taste profile** (`user/taste.ts`): up to 60 artists and 12 languages, nudged by every play,
  like and skip and fading a little with each new signal. The top three artists are used.
- **Language setting:** a hard filter.

The shelf blends three sources:

1. The catalog's suggestions for each seed. Earlier seeds weigh more, and a song suggested by
   several seeds ranks higher.
2. The top songs of the favourite artists, weighted by affinity.
3. Popular songs in the listener's languages, when the first two come up short.

Liked and recently played songs are left out, and no artist gets more than two slots. The ranked
pool is cached for 30 minutes per seed set.

The website mixes these picks with recent plays, likes and trending songs on Home. A signed-in phone
reads the same endpoint for its Stream screen.

The phone's Stream page is built by `data/Discover.kt` in `apps/luvlyrics-android`, and its mood lists mostly
from the listener's own songs (`taste/MoodMix.kt`).

The **most-played tally** is separate. It lives in `convex/taste.ts`, behind `TasteTally`, and keeps
200 songs per listener with weights that halve every 45 days. Blend and the account export read it;
Quick Picks do not.

The Convex `songRelations` table and secret-gated `relations.getMany`/`put` functions remain for
compatibility. The current Express service wiring has no relation-store caller. The `playStats`
profile field remains in schema and validators. Don't build
on them; removing them needs a Convex migration.

## Search and song radio

Search answers every keystroke: `packages/shared/typeahead.ts` shows the longest prefix already
answered, narrowed, while `GET /api/search/suggest` (edge-cached) or, on the phone, the catalog
directly fetches the live answer. Results keep the provider's relevance order.

A search hit plays a **song radio**, never the rest of the results (Spotify's rule). The radio is
`packages/shared/radio.ts`, pure and shared by web and phone: candidates come from the catalog's
suggestions, `GET /api/radio/:songId` (seed artist, the listener's artists) on web and YouTube
Music's automix on the phone, and are ranked by closeness to the seed, long-term taste and what
happened in this session. `packages/shared/listenSignal.ts` decides what a listen meant: heard
out or left in the last 15 s is liked, left inside 30 s is disliked. Every ending re-ranks the
songs after the listener's own queued ones, and the same verdict teaches the server's taste
profile. Songs queued with Play next stay ahead of any radio.

## Rules that are not negotiable

1. **`docs/api-contract.md` is the contract.** Propose → update the doc → announce → adapt both sides.
2. **No provider URLs, tokens or secrets in the frontend.** `NEXT_PUBLIC_*` is inlined into public
   JavaScript. Everything provider-side is server-side.
3. **Duration is always seconds.**
4. **`{ success, data, error? }` on every API response.** `error` is user-facing copy, never a raw
   provider error.
5. **Animate `transform` and `opacity` only**, from a token in `src/motion/index.ts`.
6. **`prefers-reduced-motion` collapses to opacity.** It never disables a feature.
7. **TypeScript strict, no `any`.** Provider responses get narrow interfaces covering consumed fields.
8. **Every outbound call** gets an `AbortController` timeout and its own try/catch returning empty —
   that is what keeps the provider cascade alive.
9. **The byte-range rule.** Clients follow the 302 and seek at the destination. For hosts that block
   browser reads, the API forwards Range and preserves 206, Content-Range and Accept-Ranges.
