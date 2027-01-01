# Design and behaviour skills

Copies of the skills the owner uses, so an agent without their computer can read them. Each folder has a `SKILL.md` that says when to use it. Some
skills lose helper scripts or pictures here. Paths marked "private" or "on the owner's computer" cannot be opened; the text still stands on its own.
The authors keep their rights: `reanimate` is MIT (its LICENSE is included), `unslop-ui` is CC BY 4.0 by Damir Sokolovsky (@heydamir), and
`charles-ux-animation` credits its sources in its README. No licence file came with the others.

When a skill and `../DESIGN.md` disagree, DESIGN.md wins, because it holds what the owner chose.

## Read these for every screen

| Skill | Use it for |
|---|---|
| `ui-unified-app` | The main one. Pages that grow out of what was touched, one connected place, spring values (`references/motion-engine.md`), human checks (`references/experience-and-morphs.md`, `references/human-product-design.md`) |
| `fbx`, then `fbx-feel`, `fbx-behave`, `fbx-polish` | Feature, behaviour, experience. What the listener knows, how long they wait, what they can do next, how it recovers |
| `fbx-verify`, `fbx-parity`, `fbx-inspect`, `fbx-investigate` | Checking against the request, against the old app, looking for defects, finding a cause |
| `fbx-benchmark`, `fbx-optimize` | Launch time, frame times, network |
| `gfx-art-direction` | Three to five visible criteria before drawing. Thumbnail test |
| `gfx-lighting`, `gfx-materials`, `gfx-texturing`, `gfx-shaders`, `gfx-postprocessing` | Glow, rim light, melt, grain, the burning edge |
| `gfx-animation`, `gfx-optimization`, `gfx-audit` | Movement and its cost |
| `reanimate` | Matching a reference frame by frame. Its scripts are left out: they only drive a browser, and one writes files under names chosen by the page it opens. On Android record with `apps/luvlyrics-android/tools/emulator/tour.py` and compare frames |
| `motion-animate-ux-stack`, `charles-ux-animation` | Storyboard before code; timing; the 20 principles |
| `unslop-ui` | Remove clutter, fix spacing and copy. The owner wants glow and frosted glass kept, so skip its rules against glow and springs |
| `pinterest-video`, `saas-demo-video` | Studying a clip; filming the app calmly, one thing at a time |

## The rest of FBX

`fbx-define`, `fbx-architect`, `fbx-craft`, `fbx-refactor`, `fbx-research`, `fbx-orchestrate`, `fbx-eval`, `fbx-ship`: scope, ownership, dense pages, cleanup, finding libraries, splitting work, comparing agents, release stages.

## The rest of GFX

`gfx-architecture`, `gfx-atmosphere`, `gfx-automotive`, `gfx-character`, `gfx-cinematography`, `gfx-creatures`, `gfx-environment`, `gfx-geometry`,
`gfx-grooming`, `gfx-physics`, `gfx-rendering`, `gfx-space`, `gfx-stylization`, `gfx-vegetation`, `gfx-vfx`, `gfx-water`. Mostly for games and 3D.
`gfx-atmosphere`, `gfx-physics`, `gfx-vfx` and `gfx-geometry` help with light, springs, the ember edge and covers in perspective.

## Cleanup

`ponytail-session-allegra` is the project's cleanup at the end of a goal (`CLAUDE.md`), `ponytail-entirecodebase-allegra` the full audit. Neither knows the Kotlin app yet:
add its gates, `cd apps/luvlyrics-android && ./gradlew :app:testDebugUnitTest :app:lintDebug`, when you use them.
