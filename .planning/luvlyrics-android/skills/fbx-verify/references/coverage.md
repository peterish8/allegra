# Optional automated coverage check

For handoffs with many checks, use [the report checker](../scripts/check.py) with Python 3.10+ and local JSON files. Ordinary reviews need no files. Freeze the requirements before building, use the same revision identifier as the tested snapshot, and keep one observation per ID. Use distinct IDs if multiple environments are required.

Example requirements:

```json
{
  "F1": {"expect": "The job resumes", "via": "integration"},
  "B1": {"expect": "No duplicate writes", "via": "integration"},
  "X1": {"expect": "Caller sees retry status", "via": "client"}
}
```

Example report with a deliberate gap:

```json
{
  "revision": "abc123",
  "results": {
    "F1": {"status": "pass", "via": "integration", "evidence": "restart test resumed job 7"},
    "B1": {"status": "fail", "via": "integration", "evidence": "race test recorded two writes for job 7"}
  }
}
```

Run `python3 <installed-skill-dir>/scripts/check.py requirements.json report.json --revision abc123`. Set the revision from the actual target, independently of the report. Expect B1 to fail and X1 to be missing in this example. Exit 0 means complete reported coverage, 1 means gaps or failures, 2 means invalid input. The script checks bookkeeping only. Inspect the underlying evidence before declaring a pass.
