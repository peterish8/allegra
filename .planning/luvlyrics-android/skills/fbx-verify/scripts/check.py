"""Compare an FBX report to a separate set of required observations. Offline only."""

import argparse
import json
import re
import sys
from pathlib import Path


def unique(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"duplicate key: {key!r}")
        result[key] = value
    return result


def load(path):
    data = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique)
    if not isinstance(data, dict) or not data:
        raise ValueError(f"{path}: expected a nonempty JSON object")
    return data


def fields(record, keys, label):
    if not isinstance(record, dict) or set(record) != set(keys):
        raise ValueError(f"{label}: expected {', '.join(keys)}")


def require_text(value, label):
    if not isinstance(value, str) or not value.strip():
        raise ValueError(f"{label}: expected nonempty text")


def check(required, report, revision):
    require_text(revision, "target revision")
    fields(report, ("revision", "results"), "report")
    require_text(report["revision"], "report revision")
    results = report["results"]
    if not isinstance(results, dict):
        raise ValueError("results must be an object")
    extra = results.keys() - required.keys()
    if extra:
        raise ValueError(f"unexpected result IDs: {sorted(extra)}")
    for key, rule in required.items():
        if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]*", key):
            raise ValueError(f"invalid ID: {key!r}")
        fields(rule, ("expect", "via"), key)
        for value in rule.values():
            require_text(value, key)
        if key in results:
            result = results[key]
            fields(result, ("status", "via", "evidence"), key)
            for value in result.values():
                require_text(value, key)
            if result["status"] not in ("pass", "fail", "unverified"):
                raise ValueError(f"{key}: unknown status")

    if report["revision"] != revision:
        print("UNVERIFIED: report revision differs from target")
        return 1
    gaps = 0
    for key, rule in required.items():
        result = results.get(key)
        if result is None:
            message = "missing evidence"
        elif result["status"] != "pass":
            message = result["status"]
        elif result["via"] != rule["via"]:
            message = f"unverified: expected {rule['via']!r}, got {result['via']!r}"
        else:
            continue
        gaps += 1
        print(f"{key}: {message}")
    print(f"{len(required) - gaps}/{len(required)} reported checks match")
    return int(gaps > 0)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("requirements", type=Path)
    parser.add_argument("report", type=Path)
    parser.add_argument("--revision", required=True)
    args = parser.parse_args()
    try:
        return check(load(args.requirements), load(args.report), args.revision)
    except (OSError, ValueError, RecursionError) as error:
        print(f"Invalid input: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
