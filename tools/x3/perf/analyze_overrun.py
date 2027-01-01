#!/usr/bin/env python3
"""Compare p95 frame overrun of five runs with a mix playing against five silent runs.

Each input is the CSV printed by: trace_processor_shell -q frame_overrun.sql run.pftrace
Exit code: 0 within budget, 1 over budget, 2 runs not comparable.
"""
import argparse
import csv
import math
import statistics
import sys

RUNS = 5
MIN_FRAMES = 100
BUDGET_MS = 0.5


def percentile(ordered, pct):
    return ordered[max(0, math.ceil(pct * len(ordered) / 100) - 1)]


def summarise(path):
    with open(path, newline="", encoding="utf-8") as source:
        rows = list(csv.DictReader(source))
    values = sorted(float(row["overrun_ms"]) for row in rows)
    if not values:
        return {"frames": 0, "p95": math.nan, "p99": math.nan, "jank": math.nan}
    janky = sum(row["jank_type"] != "None" for row in rows)
    return {"frames": len(values), "p95": percentile(values, 95), "p99": percentile(values, 99),
            "jank": janky / len(values)}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", nargs="+", required=True)
    parser.add_argument("--playing", nargs="+", required=True)
    args = parser.parse_args(argv)

    groups = {}
    for label, paths in (("baseline", args.baseline), ("playing", args.playing)):
        runs = [summarise(path) for path in paths]
        for path, run in zip(paths, runs):
            print("%-8s frames=%5d p95=%8.3f p99=%8.3f jank=%6.2f%%  %s"
                  % (label, run["frames"], run["p95"], run["p99"], run["jank"] * 100, path))
        if len(runs) != RUNS or any(run["frames"] < MIN_FRAMES for run in runs):
            print("NOT COMPARABLE: need %d runs of at least %d frames per side" % (RUNS, MIN_FRAMES))
            return 2
        groups[label] = {key: statistics.median(run[key] for run in runs) for key in ("p95", "p99", "jank")}

    delta = groups["playing"]["p95"] - groups["baseline"]["p95"]
    for key in ("p95", "p99", "jank"):
        print("median %-4s baseline=%.3f playing=%.3f" % (key, groups["baseline"][key], groups["playing"][key]))
    verdict = "PASS" if delta <= BUDGET_MS else "FAIL"
    print("%s: p95 overrun delta %+.3f ms (budget +%.1f ms)" % (verdict, delta, BUDGET_MS))
    return 0 if verdict == "PASS" else 1


if __name__ == "__main__":
    sys.exit(main())
