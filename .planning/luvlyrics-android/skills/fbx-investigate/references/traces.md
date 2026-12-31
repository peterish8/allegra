# Reconstruct runtime events

For distributed failures, correlate the request, logical operation and individual attempts. Follow one trace across queues, workers, persistence and the client. Record service, build, event, evidence location and any missing span. Distinguish producer timestamps from ingestion order. Prefer causal links over comparisons between unsynchronized clocks.

Find the last confirmed durable effect and the first inconsistent observation. Compare with a healthy trace. Sampling or a missing log cannot prove an operation never happened. Without access, identify the smallest sanitized trace or counter that could separate the competing causes.
