# Where the Kotlin LuvLyrics build stands

**2 January 2027: 2.2.0 is released** (PR 193, versionCode 1067001). Still open:

1. The owner tries Play on both on a real phone and tablet. Only tests have seen it so far.
2. Profile pictures go live: deploy `workers/faces`, set `FACES_URL` and `FACES_SECRET`, and say so on the
   privacy page. Each needs the owner's word.

Everything below was written on 30 and 31 December 2026, before 2.0.0, and is kept as history.

Continuing? Read `HANDOFF-2026-12-31-tablet-and-fixes.md` first: the newest state and the order of what is left. `HANDOFF-2026-12-30-pc.md` holds the background and the tools. `STARTER-PROMPT-tablet-and-fixes.md` starts an agent on the PC.

Saved 30 December 2026, last commit with code `e780354e`. Branch `feat/luvlyrics-android`, draft PR 185. The old app is untouched.

**Written:** 200 of the old app's 211 actions. 11 are left out, each with its reason in `FEATURE-LEDGER.md`. "Written" is not "tried": `EVIDENCE.md` says what was.
**Seen to pass:** unit tests, lint, the shrunk release build, walks, 527 pressed buttons and a rough check on emulators. **Never on a phone.**

**The owner's list of 31 December is built:** earlier pause, records button, soft light on Popular now, library in two or three columns, More, Luvs, Spotify, listening stats, the update from the logo, playlist cards and bubble, devices, settings, album picker, click wheel, voice, and scanning a cover. `EVIDENCE.md` says what was seen of each.

## Next, in this order

1. Install on a phone and use it. First: scan real covers in real light, and take a photo with the button (only chosen photos were tried).
2. The 11 defects in `DEFECTS.md`.
3. The 26 accessibility lines in the same file, then a journey with TalkBack only.
4. Walk, crawl and rough check again on the newest code.
5. Speed on a phone.
6. The three check cycles, each on one commit.
7. Photos of every page and a film with real music, every button pressed.
8. A signed test app. Then, only on the owner's word, the update of the real one (handoff, section 9).
9. Cleanup, then Convex tests.

## Known limits

- Scanning a cover: ornate or hand-drawn lettering is often misread (Rumours and Play were not found), and only Latin letters are read. Then it says so and offers to type the name.
- Official covers come from the server, and only for search. Nothing changes on phones until the server is deployed.
- The black Stream page behind Now Playing was mended from the code. Nobody has seen the fault again, or seen it gone on the phone that had it.

- Echo rooms send our song id, not a YouTube Music id, so the Echo Music app cannot play songs without one.
- Spotify sign-in returns only to `lyricflow://`, so it cannot finish in the side-by-side build.
- The updates page has no `luvlyrics-android-latest` release to read yet.
- Feedback goes to the old app's feedback server, a different Convex deployment from the one the app syncs with. Same as the old app.
- Artist releases have no Albums or Singles filter: the server joins both lists.
- After Android closes the app, pages and player come back, open sheets do not.

## Needs the owner

A phone, Google sign-in, a second person, the real signing key and the certificate in `apps/web/public/.well-known/assetlinks.json`, and the words merge, release and deploy.

The words on a cover are read on the phone with Google's ML Kit. The photo never leaves the phone, but ML Kit sends Google usage figures. The privacy page on the website has to say so before a release.

Friends is built and hidden until its server part is deployed. Then: two phones for Nearby, and a line about friends and Bluetooth on the privacy page. Lossless sound was dropped by the owner on 31 December; `NEXT-FEATURE-lossless.md` stays as a note.
