---
name: fbx-behave
description: "Specify state transitions, failure paths, races and recovery for an agreed outcome. Return scenarios before implementation."
---

# Walk the transitions

Inspect callers, guards, storage and side effects. Distinguish existing rules from proposed behavior.

1. Trace success from initial state and event through the authoritative writer to the visible result. State one forbidden effect and how to detect it independently.
2. Move failure just before and after each irreversible effect. Track what survives, who can resume and which operation key persists across attempts. Persist identity before dispatch. Keep ambiguous outcomes explicit. Block unsafe replay until reconciled.
3. For interacting rules or races, select one technique from [scenario design](references/scenarios.md). Keep only cases that expose distinct failure modes. Use controlled clocks or barriers. For retries, count downstream effects after restart, including competing workers.
4. Follow each failure to recovery or an explicit decision. Return distinct given/when/then scenarios with outcome ID, forbidden effect and observation boundary. Flag unresolved precedence rules. Stop before editing unless tests were requested.
