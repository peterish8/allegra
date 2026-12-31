---
name: fbx-investigate
description: "Diagnose unexplained runtime failures, flaky tests and regressions. Establish cause before changing code."
---

# Isolate a failure

For diagnosis only, use read-only checks or disposable fixtures. Protect sensitive data and avoid live effects.

1. Record the original input, environment, expected outcome and failure. Compare a nearby success. Reduce the reproduction one variable at a time. For races control event order. For intermittent failures keep trial counts.
2. Find the first divergent observation. For distributed failures consult [trace reconstruction](references/traces.md). Contrast the leading cause with one plausible alternative. Run the smallest check for which their predictions differ.
3. Report the reproduction, decisive observation and smallest correction. If blocked, state the hypothesis and next discriminating check. Stop unless a fix was requested.

When fixing, capture a failing test at the caller boundary, correct the cause, then rerun the reduced case, original scenario and control. Remove your temporary instrumentation.
