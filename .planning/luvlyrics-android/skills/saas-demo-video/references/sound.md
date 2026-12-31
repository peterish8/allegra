# Sound

`scripts/score.py` makes everything: an original 100 BPM score, the effects, voice placement and the master. Nothing is
sampled or downloaded, so there is no music licence to check.

## How the score follows the film

Minor pads and slow plucks under the problem, a swell into `drop`, then a kick on every beat with the pad pumping, claps
from `build`, a bar of space at `pause`, one settled chord at `close`. Music sits 13 dB under the voice; the master is
about −15 LUFS with peaks under −1.5 dBFS.

## Cues (`sfx` in film.json)

| Cue | Arguments | Use for |
|---|---|---|
| `whoosh` | time, gain (0.2), length | a shot or step change |
| `pops` | [times], pitch, gain | cards landing |
| `run` | start, count, gap | many small things appearing |
| `bell` | time, midi note, gain | a tick, an approval |
| `swell` | end time, length, gain | into a reveal |
| `boom` | time, gain | the reveal, the close |

Put a cue on the frame the thing moves (an element with delay `d` in a shot that starts at `from` moves at `from + d`).

## Voice

- Cartesia `sonic-3` with word timestamps, one take per shot. Takes are reused while the words are unchanged.
- Split a take with `say` only where it really pauses. Cutting between two words that run together damaged "Four" into
  "Fork".
- Short words ("One.", "Four.", "Hire") are easily masked: keep effects off them or move the cue.
- A synthetic voice can slur a phrase. If the raw take transcribes wrongly too, the music is not the cause: change the
  punctuation or wording and re-voice that line.

## Checking by ear you do not have

`check.py` transcribes the mix and diffs it against the script. A missing word may be a decoding artefact, so re-check
that moment with `--window <start> <seconds>`, and transcribe the raw take to separate voice problems from mix problems.
Homophones ("hire" → "higher") are fine. Always tell the user to listen once.
