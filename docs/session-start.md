# Allegra session brief

Read this with [AGENTS.md](../AGENTS.md) and [CLAUDE.md](../CLAUDE.md). Start with the active checkout and its status. The [codebase map](current-codebase.md) is the primary guide to current ownership and source entry points. Verify it against live source and Git. Read archived handoffs when the task needs their history.

## Where to start

| Task | Read next |
|---|---|
| Find the owner or entry point | Matching row in the [codebase map](current-codebase.md), then the cited source |
| Web design, player or Windows shell | [Web design](../DESIGN.md), [playback rules](../CLAUDE.md#the-three-playback-invariants), or [Windows README](../apps/desktop/README.md) |
| LuvLyrics Android | [LuvLyrics rules](../apps/luvlyrics-android/CLAUDE.md), its [code map](../.planning/luvlyrics-android/CODEMAP.md) and [style guide](../.planning/luvlyrics-android/DESIGN.md) |
| API, auth, MCP or recommendations | [API contract](api-contract.md) and the relevant [MCP contract](mcp-contract.md) section |
| Convex | [Convex guidelines](../convex/_generated/ai/guidelines.md) before touching Convex code |
| Branch, verify, or release | [Branching and commits](workflows.md#branching-and-commits) and [shipping](workflows.md#shipping) |

## Mistakes worth remembering

- Keep the single browser audio element in the layout and route play and pause through the playback owner. Past remounts interrupted listening, and effects keyed on play state resumed audio after a deliberate pause. [Playback rules](../CLAUDE.md#the-three-playback-invariants)
- Preserve `206` and range headers through the stream endpoint. Playback can look healthy while seeking is broken. Keep Vercel's API rewrite ahead of the catch-all so rendered pages can reach the API. [Project rules](../CLAUDE.md)
- Track Android audio through its native engine. A passing test or Gradle build does not prove a real menu appears in the release app. Use the emulator path and screenshots when a UI change affects that path. [LuvLyrics rules](../apps/luvlyrics-android/CLAUDE.md) · [World Cup release check](https://github.com/peterish8/allegra/actions/runs/50199026566)
- Verify deployed web and published Android or Windows artifacts separately. A green preview and a green build can precede the actual release. [Shipping](workflows.md#shipping)

## Maintain this brief

Consult only the relevant entry in [decisions](decisions.md), the [learning log](../.planning/LEARNING-LOG.md), or the [fix backlog](../audit/FIX-BACKLOG.md). Record a durable change once in its owning document and use this brief to point people there. Remove stale guidance when the project changes. Keep the always-read brief under one page.

Before the final report, follow the [codebase-map closeout rule](../CLAUDE.md#end-of-every-session-goal).
