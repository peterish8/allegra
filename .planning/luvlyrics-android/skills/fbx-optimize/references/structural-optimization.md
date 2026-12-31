# Find the operation to remove

Follow the dominant cost. Skip unrelated tactics.

- Repeated scans: index once or change the algorithm. Test duplicates, ordering, missing values and peak memory.
- Repeated calls: avoid, batch or deduplicate them. Check partial failures, retry semantics and tenant boundaries.
- Excess movement: read fewer fields, stream or reuse buffers. Check backpressure and cleanup on cancellation.
- Independent waits: bound concurrency by available resources. Measure queue time and tail latency under contention.
- Reusable results: define cache identity, invalidation and lifetime before caching. Include cold starts and stale reads.
- Token or infrastructure cost: remove unused context or idle time. Compare cost per accepted result, including retries and quality failures.

Only tune individual instructions once a profile shows they dominate.
