# Worked examples

Use these to choose observations. Treat the decisions as examples, never as project defaults.

## API worker recovery

**F** Resume interrupted work from a durable checkpoint without a second external effect. The client keeps the same operation ID. A new dashboard is outside scope.

**B** Simulate a worker disappearing just after a provider commits but before the worker stores the receipt. Start two replacement workers. Only the current owner may checkpoint. Reconcile by the original operation key before any replay. With inconclusive provider status, retain an unknown outcome and surface the recovery path. Deliver a late response from the old owner and check that it cannot regress committed state.

**X** A caller can distinguish pending recovery from a terminal failure and knows whether retrying is safe. An operator can follow one correlation ID without seeing customer payloads. Time the interval from confirmed loss to useful progress separately from replacement allocation.

**Evidence** Use a controlled provider that records effects independently of attempts. Assert the effect count, durable checkpoint and caller-visible state after restart. A single successful worker log proves none of those. Record live-provider behavior as unverified if only the fake was exercised.

## Microphone permissions

**F** Dictate into the active draft. Sending still requires the user's existing action.

**B** Begin a permission request in A, switch to B and then grant access. Under a cancel-on-switch policy, discard the stale stream, stop every track and keep both drafts unchanged. Confirm the product's policy before treating this as required.

**X** While permission is pending, show a waiting state. A recording indicator requires capture. On denial, keep typing possible and explain how to recover. Test keyboard activation and focus. Measure input-to-first-feedback separately from stop-to-final-text.

**Evidence** Drive the delayed grant with a test stream, then inspect actual device behavior in an authorized browser session. DOM text alone cannot prove device release.

## Internal rename

**F** Rename a private helper. **B** Keep its output and callers unchanged. **X** No consumer impact if the name is neither exported nor observed. Check reflective lookups, diagnostics and the targeted tests. Stop there.
