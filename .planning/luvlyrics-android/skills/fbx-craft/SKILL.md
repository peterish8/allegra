---
name: fbx-craft
description: "Design, audit or implement information-rich workspaces such as review queues, consoles, editors and monitoring panels. Use when hierarchy, density or navigation affects repeated work."
---

# Design for repeated work

Start with a task someone repeats, such as triaging failed runs while other runs stream updates. For an audit, report findings without editing. For a plan, describe the proposed flow and checks. Implement only within the requested scope.

1. **Feature.** Walk the current path or its nearest precedent. Name the decision, the information needed together and the next action. Inventory capabilities and permission boundaries to preserve. Inspect shared components, tokens and layout conventions before choosing a pattern.
2. **Behavior.** Trace selection, navigation, pending actions and failure recovery. Decide what stays anchored when data changes. For example, keep the selected run by ID through a resort. If it disappears, make that explicit before allowing another action. For live data or keyboard workflows, use [interaction guidance](references/interaction-design.md).
3. **Experience.** Put the evidence for the frequent decision where people scan. Keep common actions reachable and group occasional ones contextually. Use [density guidance](references/information-density.md) for competing fields and [workspace layouts](references/workspace-layouts.md) when navigation or panels compete for space.

Reuse the product's visual language. Establish hierarchy with alignment, spacing and type first. Remove redundant labels, containers and decoration one at a time. Restore anything whose removal obscures state, scope or how to act. Preserve legibility, contrast and usable targets.

## Prove the workflow

Use browser tooling and safe fixtures to [exercise the rendered interface](references/visual-verification.md). Repeat the task across several items with keyboard and pointer. Inspect captures and observe focus, scroll and feedback during updates. Fix the largest observed obstacle within scope, then replay the same workload and check a neighboring flow.

Report the observed difference, evidence and remaining tradeoff. If rendering is blocked, identify the missing check and mark usability unverified. A screenshot alone cannot establish interaction quality.
