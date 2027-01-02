# Decisions

Choices that are easy to undo by accident. Each says what was decided, why, and what would change
it. Newest first. Mistakes that led to some of these are in `.planning/LEARNING-LOG.md`.

## 2027-01-02

- Keep saved LuvLink rooms separate from live sessions. A room can outlive a listening session, and the app uses existing queue, playback, and presence logic when someone enters. The shelf reads presence only while browsed.

### One device stays in charge when several play at once
**Decided:** `connectOwnership.together` lists the devices; only the active one reports and runs commands, the others follow the stored position with small speed changes.
**Why:** one writer needs no agreement between devices, and older apps keep working unread.
**Changes if:** devices on one Wi-Fi need to be closer than the server's clock allows.

### Profile pictures live on Cloudflare and stay off until it is set up
**Decided:** `workers/faces` holds the bytes, Convex holds only the name; the phone offers a picture only when `FACES_URL` and `FACES_SECRET` are set.
**Why:** an app release must not wait for the store, or offer what cannot work.
**Changes if:** pictures are served from somewhere else.

### On a wide tablet the player rests beside the page
**Decided:** from 1000 dp wide on its side, `PlayerSheet` rests as a side pane and grows from there; it can be put away.
**Why:** it is the same object as the mini player, so there is one owner of the cover, the drag and the keys.
**Changes if:** listeners mostly put it away.

### A tab lets go of a page after as long as that kind of page is worth keeping
**Decided:** `Stay` in `ui/Nav.kt` gives every page a time: the camera none, a setting 20 seconds, stats 2 minutes, music 5, a game 30, anything typed for ever.
**Why:** the owner wanted Settings gone when Library is opened again, without losing an album or half-written lyrics.
**Changes if:** listeners miss a page they expected to find.

### Tapping the open tab goes to the top, then back
**Decided:** `Nav.tap` scrolls the page to its top, and the next tap goes one page back. `Nav.open` still clears a tab, for links and voice.
**Why:** the owner asked for it; the two callers want different things.
**Changes if:** the bar gains a back button.

## 2027-01-01

### The phone shows the account's Recently played, and keeps the last copy
**Decided:** signed in, the phone shows `GET /api/me/recently-played` in its order, cached on the phone. Songs the account cannot hold (YouTube Music, files) keep their place from local history. Removing one hides it on that phone only.
**Why:** every device writes to that list, so reading it is what makes the six match. The server has no delete route.
**Changes if:** the server gains a delete route or holds YouTube Music songs.

### The Kotlin app replaces LuvLyrics on `apk-latest`, released by hand
**Decided:** from 2.0.0 (versionCode 1065001) `luvlyrics-android-release.yml` publishes `apk-latest`,
`luvlyrics-android-latest` and `v<version>`; `mobile-apk.yml` runs only by hand.
**Why:** both write the same `apk-latest` file, so an automatic old build would undo the replacement.
**Changes if:** the React Native app is meant to ship again.

### The Liked light is a GLSL shader drawn off screen into a bitmap
**Decided:** `res/raw/liked.frag` is drawn with OpenGL ES 2 by `ui/LightShader.kt`; the Liked tile
and page show that bitmap.
**Why:** `RuntimeShader` needs Android 13; a bitmap also clips, rounds and travels between pages.
**Changes if:** the minimum Android version reaches 13.

### LuvLyrics keeps source answers on the phone
**Decided:** stream addresses 6 hours (never used stale), searches 12 hours, song, album and artist
pages 2 days (`data/AnswerCache.kt`, `data/Extension.kt`).
**Why:** the song service is a free Cloudflare Worker with a daily request limit.
**Changes if:** the service moves to a plan without that limit, or stream addresses start to expire.

### Mood lists are made mostly from the listener's own songs
**Decided:** `taste/MoodMix.kt` builds 30 songs with about 15% new ones; under 10 own songs, all are
used and related songs in their languages fill the rest.
**Why:** plain mood searches returned the same famous Hindi songs to everyone.
**Changes if:** the owner wants moods to be for discovery.

## 2026-12-31 — Direct playback and shared catalog responses

Sending every byte through the API exhausted the hosting allowance. Resolve the file on the server,
probe one byte and redirect clients to the host. Keep range streaming for browsers when the host
blocks cross-origin reads. Public catalog reads omit the listener token so the edge can reuse
responses. Keep account data and personal lyrics private.

## 2026-11-13

### Web and mobile color transitions
**Decided:** web hover and press feedback may transition `color`, `background-color`, and `border-color` over 100–160 ms. Never transition `box-shadow` or `filter`. Mobile does not animate color.
**Why:** short, explicit color feedback is allowed on web while mobile keeps its immediate color changes.
**Changes if:** the owner changes this motion policy.

## 2026-10-11

### Big features run the full local e2e suite before merge; every fix ships its test
**Decided:** before a feature PR merges, `npm run typecheck`, `npm run lint`, `npm test` and the
Playwright journeys in `tests/e2e` all pass locally, and the journeys cover the buttons the change adds
or touches (click them, then check the state they leave). Every bug fix comes with a test written to
fail on the old code, kept next to the code it guards, so the same bug is caught by CI if it returns.
**Why:** the owner found a regression by hand: liking the playing song on Now Playing showed liked,
then flipped back to unliked about a second later. Unit tests were green; nothing clicked the button.
**Changes if:** never relaxed for features; a docs- or copy-only change may skip e2e.

## 2026-10-09

### The DJ is a glass orb that nods along
**Decided (updated 2026-10-10):** the mascot (`components/dj/DjMascot.tsx`) is a clear-glass orb with
the playing song's colours turning inside it (never the artwork), soft pill eyes, a small smile that
changes only with mood, and a faint blush. It drifts on a figure-of-eight, nods on detected beats,
looks at the pointer, blinks, hops for joy, shakes its head on errors and sleeps after a long quiet
spell. The record, the hopping across the stage and the drifting song notes are gone. With nothing
playing it uses the session tone's darkened colours; colour changes cross-fade between two slots by
opacity. The song's colour lives in the mascot, one light pool behind it and the now-playing row;
panels stay neutral clear glass.
**Why:** the owner asked for a mascot that is distinctive, alive and tinted by the music, without
bright glows; an outside audit (2026-10-10) found the notes and strong glows decorative.
**Rules it adds:** every transform sits on its own layer (roam > dance > kick); motion is written to
custom properties from one rAF loop (`useDjMascot`), never to React state; a consequential reaction
(joy, error) briefly outranks the beat; reduced motion keeps the mascot still and centred and turns
beats into glow opacity.
**Changes if:** the DJ gets a second visual form (plan 01-06 reuses this component at 44 px) or the
mascot starts to cost frames on a phone.

## 2026-10-05

### Recording identity stays stricter than cross-catalog matching
**Decided:** `packages/shared/identity.ts` keys a recording by its normalised title and complete
credited artist names. Credit order may change; word order inside a name, different credited
people, and live/remix/acoustic versions remain meaningful. Unicode combining marks are retained.
`importMatch.ts` may use overlapping credits and duration evidence to find the same recording
across catalogs; that rule does not replace canonical identity.
**Why:** a lead-only identity change failed existing deduplication checks. Sorting complete names
restored those expectations without conflating distinct artists or recording versions.
**Changes if:** provider-independent recording identifiers become available, with an explicit
migration for existing tally and library identities.

### Spotify transfer uses PKCE and no client secret
**Decided:** OAuth Authorization Code with PKCE; only the public `SPOTIFY_CLIENT_ID` is configured.
The client secret is never stored anywhere.
**Why:** PKCE replaces the secret with a one-time proof per sign-in, so there is no long-lived
credential to leak. Refresh tokens work the same.
**Changes if:** Spotify stops issuing refresh tokens to PKCE clients.

### Spotify sync adds exact matches only; daily runs are bounded and resumable
**Decided:** a sync step reads 50 rows, adds exact catalog matches, records a receipt per Spotify
track and checkpoints after the library write is acknowledged. The daily job (Convex cron → API)
works until a 45 s budget, answers `{ more }`, and Convex calls again up to 40 times. A playlist whose
`snapshot_id` has not changed since its last finished scan is skipped. A receipt belongs to the library it
was written for. When the listener deletes the playlist, the next manual transfer goes into a new
library (`spotify-<id>-2`, `-3`, …) with no receipts, so every song comes back in Spotify's order (a
deleted library keeps its rows, so its id is never reused); the daily job leaves a deleted playlist deleted.
**Why:** receipts make retries and overlapping runs safe; the budget keeps each call well inside the
function limit; the snapshot check makes an idle daily run nearly free. Receipts that outlived the
playlist made a re-import skip every song already receipted and leave the new playlist short.
**Changes if:** a review screen for "close" matches is added to sync.

### "Exact" means same title, a shared artist and a matching length
**Decided:** same normalised title, an artist credited on both sides, length within 5 s, the same
release kind (live, remix…) and albums that agree (equal, or one name contained in the other).
The same lead artist alone also counts when no length is known.
**Why:** Spotify credits composers first, Saavn often only the singer; requiring the same lead
dropped most Indian film songs. Length is what tells two recordings apart.
**Rule:** any change to scoring bumps the cache key in `importMatch.ts` (now `import-match-v3`).

### Import review starts with only exact matches ticked
**Decided:** "close" matches start unticked; a "Tick all" button covers bulk acceptance.
**Why:** a pre-ticked close match imports a different recording unless someone notices.

### Surfaces are clear frosted glass
**Decided:** cards on Home, Import, Spotify and Blend are clear glass: a 16% white hairline, a lit
top edge, `backdrop-filter: blur(22–26px) saturate(150%)`, and at most a faint white sheen. No dark
veil, no grey fill. Floating sheets (dialogs) keep a solid veil so text over anything stays readable.
Exception (owner, 2026-10-10): the "Get the app" QR card is clear glass too, and its full-screen mode
is only the code over the page faded and blurred: no card, no text. The code itself stays on white so
phones can read it.
**Why:** the owner wants the moving background glow visible through the surface.

### Home opens with a greeting, a top pick and a shortcut grid
**Decided:** a short greeting (no marketing headline or paragraph), one large "Top pick for you"
card beside a 2×4 grid of cover tiles. The cover under the pointer faintly tints the glow behind
(`HOVER_GLOW_OPACITY` in `HomePage.tsx`, 0.14).
**Why:** Spotify's shortcut grid and Apple Music's top-pick card are what listeners recognise; the
old hero repeated the featured song and filled the space with copy.

### Blend is drawn as overlapping lights
**Decided:** one glowing orb per member, overlapping more the higher the match (`BlendStage.tsx`),
the match number inside the overlap; a dashed empty orb while waiting for a friend; songs carry a
stripe in the colour of whose taste they came from; a sliding lens filters by member.
**Why:** it shows what a Blend is (two tastes meeting) instead of a standard header and list.
Orbs move by transform only and stand still under reduced motion.

### Members get distinct, bright colours inside a Blend
**Decided:** six bright tokens (`--wave`, `--tone-sky`, `--tone-coral`, `--tone-lilac`,
`--tone-mint`, `--tone-amber`). A member keeps the colour their id hashes to unless someone who joined
earlier has it (`lib/blendTones.ts`), shared through `BlendTones` context so discs, orbs and stripes agree.
**Why:** the old set included near-black tokens under dark initials, and two members could match.

### Icon-only controls where the action is obvious
**Decided:** the Spotify panel's Sync and Refresh, and Blend's Play / Invite / Leave, are round icon
buttons. The words stay in `aria-label` (and `title` on web).

### Every phone build gets a new version number
**Decided:** anything reaching `main` that rebuilds the APK bumps `expo.version` in
`apps/mobile/app.json` in the same change. See `CLAUDE.md` → Commits.
