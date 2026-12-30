# Where the Kotlin LuvLyrics build stands

Continuing? Read `HANDOFF-2026-12-30-pc.md` first. It holds the state, what was seen, the commands and the order of what is left. `STARTER-PROMPT-pc.md` starts an agent on the PC.

Saved 30 December 2026, last commit with code `e780354e`. Branch `feat/luvlyrics-android`, draft PR 185. The old app is untouched.

**Written:** 200 of the old app's 211 actions. 11 are left out, each with its reason in `FEATURE-LEDGER.md`. "Written" is not "tried": `EVIDENCE.md` says what was.
**Seen to pass:** unit tests, lint, the shrunk release build, walks, 527 pressed buttons and a rough check on emulators. **Never on a phone.**

## Next, in this order

1. Install on a phone and use it.
2. The 11 defects in `DEFECTS.md`.
3. The 26 accessibility lines in the same file, then a journey with TalkBack only.
4. Walk, crawl and rough check again on the newest code.
5. Speed on a phone.
6. The three check cycles, each on one commit.
7. Photos of every page and a film with real music, every button pressed.
8. A signed test app. Then, only on the owner's word, the update of the real one (handoff, section 9).
9. Cleanup, then Convex tests.

## Known limits

- Echo rooms send our song id, not a YouTube Music id, so the Echo Music app cannot play songs without one.
- Spotify sign-in returns only to `lyricflow://`, so it cannot finish in the side-by-side build.
- The updates page has no `luvlyrics-android-latest` release to read yet.
- Feedback goes to the old app's feedback server, a different Convex deployment from the one the app syncs with. Same as the old app.
- Artist releases have no Albums or Singles filter: the server joins both lists.
- After Android closes the app, pages and player come back, open sheets do not.

## Needs the owner

A phone, Google sign-in, a second person, the real signing key and the certificate in `apps/web/public/.well-known/assetlinks.json`, and the words merge, release and deploy.
