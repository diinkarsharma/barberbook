#!/usr/bin/env python3
"""Reads load/results/run-*.json (k6 --summary-export) and prints the steady-scenario numbers for RESULTS.md.

    python3 load/summarize.py              # all runs found, plus the median of them
    python3 load/summarize.py run-2.json   # one file

Only the "steady" scenario is used: warm-up and setup (logins) are excluded.
req/s is count / 120 s (the steady duration). k6's own "rate" for a tagged counter divides by the WHOLE test
duration, including warm-up, so it would understate throughput.
"""
import json
import pathlib
import statistics
import sys

STEADY_SECONDS = 120
RESULTS = pathlib.Path(__file__).resolve().parent / "results"


def metric(metrics, name):
    if name not in metrics:
        raise SystemExit(f"metric {name!r} not found; was this run made with load/booking-mix.js?")
    return metrics[name]


def summarize(path):
    metrics = json.loads(path.read_text())["metrics"]
    all_req = metric(metrics, "http_req_duration{scenario:steady}")
    reqs = metric(metrics, "http_reqs{scenario:steady}")
    failed = metric(metrics, "http_req_failed{scenario:steady}")
    row = {
        "run": path.stem,
        "p50_ms": all_req["med"],
        "p95_ms": all_req["p(95)"],
        "p99_ms": all_req["p(99)"],
        "req_per_s": reqs["count"] / STEADY_SECONDS,
        "requests": reqs["count"],
        "failed_pct": failed.get("value", failed.get("rate", 0)) * 100,
    }
    for name in ("slots", "hold", "confirm"):
        m = metric(metrics, f"http_req_duration{{scenario:steady,name:{name}}}")
        row[f"{name}_p95_ms"] = m["p(95)"]
    return row


def main():
    files = [RESULTS / a if "/" not in a else pathlib.Path(a) for a in sys.argv[1:]] or sorted(RESULTS.glob("run-*.json"))
    if not files:
        raise SystemExit(f"no run-*.json files in {RESULTS}")
    rows = [summarize(f) for f in files]

    header = ("run", "p50 ms", "p95 ms", "p99 ms", "req/s", "requests", "failed %", "slots p95", "hold p95", "confirm p95")
    print("| " + " | ".join(header) + " |")
    print("|" + "---|" * len(header))
    for r in rows:
        print(f"| {r['run']} | {r['p50_ms']:.2f} | {r['p95_ms']:.2f} | {r['p99_ms']:.2f} | {r['req_per_s']:.1f} | "
              f"{r['requests']} | {r['failed_pct']:.2f} | {r['slots_p95_ms']:.2f} | {r['hold_p95_ms']:.2f} | "
              f"{r['confirm_p95_ms']:.2f} |")
    if len(rows) >= 2:
        med = lambda key: statistics.median(r[key] for r in rows)
        print(f"| **median of {len(rows)}** | {med('p50_ms'):.2f} | {med('p95_ms'):.2f} | {med('p99_ms'):.2f} | "
              f"{med('req_per_s'):.1f} | {int(med('requests'))} | {med('failed_pct'):.2f} | {med('slots_p95_ms'):.2f} | "
              f"{med('hold_p95_ms'):.2f} | {med('confirm_p95_ms'):.2f} |")


if __name__ == "__main__":
    main()
