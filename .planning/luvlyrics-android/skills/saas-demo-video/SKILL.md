---
name: saas-demo-video
description: Make a 60-second SaaS demo, teaser, launch or pitch video (voice, music, sound effects) and matching future-scope or thank-you slides, from a ready Remotion starter with this house style - soft word-by-word text landing, spring cards, ice blue on near-black, landscape photos, one white window that walks through the workflow. Use whenever the user asks for a product video, demo video, explainer, B2B or investor teaser, "a video like the interview one", "same animations", "that soft text landing", or a pitch PPT in the same look, even if they do not say Remotion.
---

# SaaS demo video

A working starter lives in `template/`. A new video means rewriting three files: `src/film.json` (script and timing),
`src/story.tsx` (pictures) and `src/deck.json` (slides). The motion, cards, sound and render code already work; keep them.

The worked example this came from, if it is still on the machine: `(on the owner's computer)`.

## Start a project

Copy the template into the user's project folder, then install (this downloads packages, so say so first):

```powershell
Copy-Item -Recurse "$env:USERPROFILE\.claude\skills\saas-demo-video\template" .\video
```

```powershell
cd video; npm install
```

Needs: Node, ffmpeg, Python with `numpy scipy python-pptx openai-whisper`. Remotion is free for individuals and teams of
up to three; larger companies need a licence.

## The order of work

1. **Ask only what changes the video:** who watches it, the one problem they have, the product's real steps, length, link.
2. **Write the script first** → [references/story.md](references/story.md). Show it to the user before building. This is
   where the last film failed: it listed features and the audience could not follow.
3. **Put it in `src/film.json`:** one shot per sentence, times on the 0.6 s beat grid, music marks and effect cues.
4. **Build the pictures in `src/story.tsx`** → [references/motion.md](references/motion.md).
5. **Look before rendering:** `node scripts/stills.mjs 1 4 7 10 14 19 25 33 44 48 52 55 59`, then open `out/peek.jpg`.
6. **Voice** (paid, ask first): put `CARTESIA_API_KEY` and `CARTESIA_VOICE_ID` in `.env`, run `node scripts/narrate.mjs`.
   Never print the key. Without a key, skip it: the sound script works with music and effects alone.
7. **Sound** → [references/sound.md](references/sound.md): `python scripts/score.py`, then
   `python scripts/check.py audio/master.wav`.
8. **Render** (about 8 minutes at full size): `node scripts/render.mjs`, in the background → `out/film.mp4`.
9. **Check the file:** 60.000 s, 3600 frames, then a one-frame-per-second contact sheet. You cannot hear it, so tell the
   user what speech-to-text confirmed and ask them to play it once.
10. **Slides, if wanted** → [references/slides.md](references/slides.md): `npm run deck` → `out/deck/slides.pptx`.

## Taste the user has asked for

These came from corrections, so treat them as the default and change them only when the user says to.

- **One thing on screen at a time**, and few words. "Cluttered" was the most common complaint; when in doubt remove.
- **Keep the animation style they liked:** words that land softly, cards that rise with one small overshoot, shots that
  leave forward and out of focus. Do not swap in a new motion language between versions.
- **One window, many steps.** Walk the workflow inside a window that stays put, with a four-step tracker, so the viewer
  always knows where they are. A new screen per feature reads as a jumble.
- **Dark textured cards on a white window; frost only on the window's rim.** No glassmorphism elsewhere.
- **Ice blue on near-black**, dot-matrix backgrounds for the problem, a real landscape photo behind the product.
- **Draw product screens in code**, so type stays crisp when large. Pixel-faithful screens: use the `reanimate` skill.
- **Slides are simple and follow the reference images they send**, with our photos and colours.
- **Slides: texture, not glow.** Hard-edged textured cards over the night landscape; no soft components. For a
  feature slide use the `stack` layout.
- **Show only their content.** When showing renders, say if one is the sample (Relay Desk): the user took a sample sheet
  for their own deck and thought their features had been replaced.

## Honesty and privacy

- No invented statistics. Label projections, and write planned features as "will".
- Fictional names and "sample data" on every product screen. Before reusing a real screenshot, blur or replace emails,
  names, handles, QR codes and anything that identifies a person.
- Keys stay in `.env` (ignored by git). Do not commit or publish unless asked.

## More depth

General motion principles and timing tables are in the `motion-video-studio` skill; this one is the house style and the
working code.
