# Test the apparent win

- Match inputs, environment, build flags and concurrency. Alternate baseline and candidate order. Separate warm and cold runs.
- Count attempts, timeouts, errors and completed results. Keep the same start and finish events. Returning a job ID sooner says nothing about completion.
- Check outputs outside timed sections. Use isolated fixtures for side effects. Avoid replaying production writes or generating external load without permission.
- Report units, median and spread. Measure tail latency from end-to-end samples. If run-to-run noise masks the gain, report it as inconclusive.
- Check who pays for the improvement. A smaller image may require longer builds. Lower token usage may increase corrections. Faster queries may increase write cost.
