# Choose one way to expose a missed case

**Rules interact.** Start with an allowed example. Flip one condition at a time while holding the others valid. Combine denials only when their precedence changes the result. At a numeric or time limit, test just below, exactly at and just above it using the system's precision. If equality is unspecified, surface the decision.

**Operations overlap.** Hold the first response, start a second operation, then release the first before and after the second settles. Repeat with a stale error and identical input. Check the active result, error and pending state separately. A string comparison cannot distinguish two attempts with the same input.

**A transition can be interrupted.** State one property that must hold after every event. For example, no cancelled upload can publish a file. Inject cancellation on either side of the commit. Specify whether cancellation or completion wins at each point. Observe the stored file and the caller's status independently.
