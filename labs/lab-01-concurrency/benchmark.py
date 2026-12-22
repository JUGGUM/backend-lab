"""Compare issuance strategies against the isolated Lab 01 Compose database."""

import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from http.client import HTTPConnection, HTTPException
import json
import math
from pathlib import Path
import subprocess
from threading import Barrier
from time import perf_counter


LAB_DIR = Path(__file__).resolve().parent
STRATEGIES = [("UNLOCKED", 0), ("PESSIMISTIC", 0), ("OPTIMISTIC", 0), ("OPTIMISTIC", 3)]


def sql(statement):
    result = subprocess.run(
        ["docker", "compose", "exec", "-T", "db", "psql", "-U", "lab", "-d", "vouchers",
         "-Atq", "-v", "ON_ERROR_STOP=1"],
        cwd=LAB_DIR, input=statement, text=True, capture_output=True,
    )
    if result.returncode:
        raise RuntimeError(result.stderr.strip())
    return result.stdout.strip()


def send_batch(worker_requests, start, strategy, retries):
    path = f"/vouchers/issue?strategy={strategy}&retries={retries}"
    connection = HTTPConnection("127.0.0.1", 8088, timeout=15)
    samples = []
    try:
        start.wait(timeout=15)
        for _ in range(worker_requests):
            began = perf_counter()
            try:
                connection.request("POST", path)
                response = connection.getresponse()
                body = response.read()
                if response.status in (201, 409):
                    payload = json.loads(body)
                    outcome = payload["outcome"]
                    if (response.status, outcome) in {
                        (201, "ISSUED"), (409, "SOLD_OUT"), (409, "CONFLICT")
                    }:
                        samples.append((outcome, payload["attempts"], perf_counter() - began))
                        continue
            except (OSError, HTTPException, ValueError, KeyError):
                connection.close()
            samples.append(("ERROR", 0, perf_counter() - began))
        return samples
    finally:
        connection.close()


def run(args, strategy, retries):
    sql(f"""
        BEGIN;
        DELETE FROM voucher_issue;
        UPDATE voucher_stock SET remaining = {args.stock}, version = 0 WHERE id = 1;
        COMMIT;
    """)
    start = Barrier(args.workers + 1)
    batch_size, remainder = divmod(args.requests, args.workers)
    with ThreadPoolExecutor(max_workers=args.workers) as pool:
        futures = [
            pool.submit(send_batch, batch_size + (worker < remainder), start, strategy, retries)
            for worker in range(args.workers)
        ]
        began = perf_counter()
        start.wait(timeout=15)
        samples = [sample for future in futures for sample in future.result()]
        elapsed = perf_counter() - began

    outcomes = Counter(outcome for outcome, _, _ in samples)
    remaining, issued = map(int, sql("""
        SELECT remaining, (SELECT count(*) FROM voucher_issue WHERE stock_id = 1)
        FROM voucher_stock WHERE id = 1;
    """).split("|"))
    latencies = sorted(latency * 1000 for _, _, latency in samples)
    return {
        "strategy": strategy, "max_retries": retries,
        "requests_per_second": round(len(samples) / elapsed, 2),
        "issued_per_second": round(outcomes["ISSUED"] / elapsed, 2),
        "p95_ms": round(latencies[math.ceil(len(samples) * .95) - 1], 3),
        "p99_ms": round(latencies[math.ceil(len(samples) * .99) - 1], 3),
        "issued": outcomes["ISSUED"], "sold_out": outcomes["SOLD_OUT"],
        "conflicts": outcomes["CONFLICT"], "errors": outcomes["ERROR"],
        "success_rate": round(outcomes["ISSUED"] / len(samples), 4),
        "retries": sum(max(0, attempts - 1) for _, attempts, _ in samples),
        "db_issued": issued, "db_remaining": remaining,
        "oversold": max(0, issued - args.stock),
        "inventory_delta": issued + remaining - args.stock,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reset-lab-data", action="store_true", required=True,
                        help="Reset issuance records and stock in the Lab 01 Compose database")
    parser.add_argument("--workers", type=int, default=16)
    parser.add_argument("--requests", type=int, default=400)
    parser.add_argument("--stock", type=int, default=200)
    parser.add_argument("--warmups", type=int, default=1)
    parser.add_argument("--repetitions", type=int, default=3)
    args = parser.parse_args()
    if not (1 <= args.workers <= args.requests and args.stock > 0
            and args.warmups >= 0 and args.repetitions > 0):
        parser.error("require 1 <= workers <= requests, stock > 0, warmups >= 0, repetitions > 0")

    print(json.dumps({"settings": vars(args)}), flush=True)
    for phase, rounds in (("warmup", args.warmups), ("measurement", args.repetitions)):
        for index in range(rounds):
            offset = index % len(STRATEGIES)
            for strategy, retries in STRATEGIES[offset:] + STRATEGIES[:offset]:
                result = run(args, strategy, retries)
                print(json.dumps({"phase": phase, "round": index + 1, **result}), flush=True)
                if result["errors"] or result["issued"] != result["db_issued"]:
                    raise SystemExit("Unexpected HTTP errors or mismatch between HTTP and database counts")
                if strategy != "UNLOCKED" and result["inventory_delta"]:
                    raise SystemExit("Inventory invariant violated")


if __name__ == "__main__":
    main()
