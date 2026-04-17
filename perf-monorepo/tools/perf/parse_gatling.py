#!/usr/bin/env python3
"""
Parse Gatling simulation.log and extract performance metrics.
Format: REQUEST\t<user>\t<start>\t<end>\t<status>\t<message>
"""
import argparse
import sys
import statistics
from pathlib import Path


def parse_simulation_log(log_path: str) -> dict:
    response_times = []
    ok = 0
    ko = 0

    with open(log_path) as f:
        for line in f:
            parts = line.strip().split("\t")
            if len(parts) < 5 or parts[0] != "REQUEST":
                continue
            try:
                start = int(parts[2])
                end = int(parts[3])
                status = parts[4]
                elapsed_ms = end - start
                response_times.append(elapsed_ms)
                if status == "OK":
                    ok += 1
                else:
                    ko += 1
            except (ValueError, IndexError):
                continue

    if not response_times:
        return {"p50": 0, "p75": 0, "p95": 0, "p99": 0, "success_pct": 0, "count": 0}

    response_times.sort()
    total = ok + ko

    def percentile(pct: float) -> int:
        idx = int(len(response_times) * pct / 100)
        return response_times[min(idx, len(response_times) - 1)]

    return {
        "p50": percentile(50),
        "p75": percentile(75),
        "p95": percentile(95),
        "p99": percentile(99),
        "p999": percentile(99.9),
        "min": response_times[0],
        "max": response_times[-1],
        "mean": int(statistics.mean(response_times)),
        "success_pct": round(ok / total * 100, 2) if total > 0 else 0.0,
        "count": total,
        "ok": ok,
        "ko": ko,
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--log", required=True)
    parser.add_argument("--metric", default="p95",
                        choices=["p50","p75","p95","p99","p999","min","max","mean","success_pct","count"])
    parser.add_argument("--format", default="value", choices=["value","json","summary"])
    args = parser.parse_args()

    metrics = parse_simulation_log(args.log)

    if args.format == "json":
        import json
        print(json.dumps(metrics, indent=2))
    elif args.format == "summary":
        print(f"Count:      {metrics['count']:,}")
        print(f"OK/KO:      {metrics['ok']:,} / {metrics['ko']:,}")
        print(f"Success:    {metrics['success_pct']}%")
        print(f"P50:        {metrics['p50']}ms")
        print(f"P75:        {metrics['p75']}ms")
        print(f"P95:        {metrics['p95']}ms")
        print(f"P99:        {metrics['p99']}ms")
        print(f"Min/Max:    {metrics['min']}ms / {metrics['max']}ms")
        print(f"Mean:       {metrics['mean']}ms")
    else:
        print(metrics[args.metric])


if __name__ == "__main__":
    main()
