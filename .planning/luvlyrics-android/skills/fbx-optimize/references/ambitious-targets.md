# Bound the gain

For sequential work, if fraction f of elapsed time can improve by factor s, the end-to-end speedup is 1 / ((1 − f) + f / s). With overlapping work, trace the critical path instead of adding spans.

Example: a 500 ms request spends 400 ms waiting for a provider. Eliminating all local work leaves 400 ms, a 1.25x ceiling. A 100x speedup would require 5 ms total. Investigate whether the call can be avoided, shared or overlapped without changing freshness or isolation. If it must remain, report that constraint.

Keep the measured local gain distinct from a projected whole-system gain. Stop before changing product guarantees.
