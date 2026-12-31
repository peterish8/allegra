# Writing the script

The viewer is not a developer. They should be able to repeat the product's workflow after one watch.

## Shape that works (60 s)

| Time | Part | What it does |
|---|---|---|
| 0–11.5 s | Their problem, 4 sentences | Their own week, in their words. One picture per sentence. |
| 11.5–16.5 s | Name it | "X does this, in four steps." All four steps on one screen. |
| 16.5–50 s | Steps 1–4 | Same window. Say the number: "One.", "Two." |
| 50–54 s | Before and now | Three lines each side. |
| 54–56.5 s | One extra | The secondary audience or feature, one sentence. |
| 56.5–60 s | Close | Name, a short promise, the link. Hold it. |

## Rules

- Speak to one person: "you post", "you check". Short sentences, everyday words.
- The first two seconds must show a situation they recognise, not the product or a logo.
- Around 105 words for 60 s. A line must be shorter than its shot by at least half a second.
- Three or four steps, never a feature list. Anything that is not a step goes in the extra, or is cut.
- Pick one buyer. A second audience gets one sentence near the end.

## Same product, two scripts

Feature list (rejected, "jumbled and not clear"):
> Start from the job. Send each candidate a private link. Their own phone watches the desk. Same rubric. Every score
> comes with their own words. Compare them side by side.

Story and workflow (accepted direction):
> You post one job. Hundreds apply. You spend days reading CVs. You can only call a few. And you're still guessing.
> Interview AI Studio runs your first round, in four steps. One. Add your job, and approve the questions. Two. Send
> every applicant a private link. Three. Candidates answer out loud, and the AI asks follow-ups. Their phone watches the
> desk. Anything odd is flagged for you. Four. You get one ranked list, with proof behind every score.

## film.json

- `shots[]`: `id`, `scene` (neighbouring shots with the same scene play as one continuous scene), `from`, `to`, `vo`,
  and optionally `say`: `[[first word, last word, seconds into the shot], ...]` to place phrases against the picture.
- `music`: `drop` (product appears), `build`, `pause` `[from, to]` (before/now), `close`.
- `sfx`: cues, see [sound.md](sound.md).
- Put cuts and the drop on `k × 0.6 s` or on the drop's own grid; the score snaps the other marks.

## Facts

Read the product's README or code before claiming what it does. If the user describes a feature you cannot find, ask.
Check wording against what exists: a feature behind a flag that is off is "coming", not "here".
