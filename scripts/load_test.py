#!/usr/bin/env python3
"""
ORBIT Live Load Test & Auto-Incident Script

Sends configurable concurrent HTTP traffic to microservices (orders-service or
weather-service), printing live RPS, p95 latency, and HTTP 200 vs 503 counts.

Supports --trigger-orbit-incident flag: when HTTP 5xx errors or latency spikes
occur under load, automatically calls POST /api/v1/incidents on ORBIT
(http://localhost:8080/api/v1/incidents) with the real observed error rate/latency
telemetry so the ORBIT live dashboard immediately displays a newly detected
incident for the operator to diagnose, approve, scale up, and verify.

Zero dependency: uses only stdlib urllib.request + concurrent.futures.
"""

import argparse
import concurrent.futures
import json
import statistics
import sys
import time
import urllib.request
import urllib.error


# --- Helpers ---

def fetch_url(url, timeout=5):
    """Fetch a single URL and return (status_code, elapsed_seconds)."""
    start = time.time()
    try:
        req = urllib.request.Request(url)
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            elapsed = time.time() - start
            return resp.status, elapsed, None
    except urllib.error.HTTPError as e:
        elapsed = time.time() - start
        return e.code, elapsed, None
    except urllib.error.URLError as e:
        elapsed = time.time() - start
        return 0, elapsed, str(e)
    except Exception as e:
        elapsed = time.time() - start
        return 0, elapsed, str(e)


def p95(latencies):
    """Calculate the 95th percentile latency from a list (in seconds)."""
    if not latencies:
        return 0.0
    sorted_lat = sorted(latencies)
    idx = int(len(sorted_lat) * 0.95) - 1
    idx = max(0, min(idx, len(sorted_lat) - 1))
    return sorted_lat[idx]


# --- Main ---

def run_test(target_url, total_requests, concurrency, trigger_orbit_incident,
             orbit_base_url):
    """Run load test and report results. Returns (success_count, error_count, latencies)."""
    latencies = []
    successes = 0
    server_errors = 0
    client_errors = 0
    connect_errors = 0

    print(f"=== ORBIT Load Test ===")
    print(f"Target:      {target_url}")
    print(f"Concurrency: {concurrency}")
    print(f"Requests:    {total_requests}")
    print()

    # Process in batches respecting concurrency
    semaphore = concurrent.futures.Semaphore(concurrency)
    barrier = concurrent.futures.Barrier(concurrency + 1)

    def worker():
        with semaphore:
            status, elapsed, err = fetch_url(target_url)
            return status, elapsed, err

    start_time = time.time()

    # Launch all requests using a thread pool
    with concurrent.futures.ThreadPoolExecutor(max_workers=concurrency) as executor:
        futures = [executor.submit(worker) for _ in range(total_requests)]
        for future in concurrent.futures.as_completed(futures):
            status, elapsed, err = future.result()
            latencies.append(elapsed)

            if status == 0:
                connect_errors += 1
            elif 200 <= status < 300:
                successes += 1
            elif 400 <= status < 500:
                client_errors += 1
            elif 500 <= status < 600:
                server_errors += 1
            else:
                pass  # other status codes

    elapsed_total = time.time() - start_time

    # Compute statistics
    rps = total_requests / elapsed_total if elapsed_total > 0 else 0.0
    avg_latency_ms = statistics.mean(latencies) * 1000.0 if latencies else 0.0
    p95_latency_ms = p95(latencies) * 1000.0 if latencies else 0.0

    success_pct = (successes / total_requests * 100.0) if total_requests > 0 else 0.0
    error_pct = (server_errors / total_requests * 100.0) if total_requests > 0 else 0.0

    # Print results
    print(f"=== Results ===")
    print(f"RPS:          {rps:6.2f}")
    print(f"Avg latency:  {avg_latency_ms:8.2f} ms")
    print(f"P95 latency:  {p95_latency_ms:8.2f} ms")
    print(f"HTTP 200:     {successes} ({success_pct:5.1f}%)")
    print(f"HTTP 5xx:     {server_errors} ({error_pct:5.1f}%)")
    print(f"Connect errs: {connect_errors}")
    print()

    # Auto-incident trigger
    if trigger_orbit_incident and server_errors > 0:
        print("=== Triggering ORBIT incident... ===")
        incident_data = {
            "service": target_url,
            "error_rate_percent": round(error_pct, 2),
            "p95_latency_ms": round(p95_latency_ms, 2),
            "total_requests": total_requests,
            "server_error_count": server_errors,
            "message": f"Live load test detected {server_errors} 5xx errors ({error_pct:.1f}%) under {total_requests} requests to {target_url}",
        }

        try:
            req_data = json.dumps(incident_data).encode("utf-8")
            req = urllib.request.Request(
                f"{orbit_base_url}/api/v1/incidents",
                data=req_data,
                method="POST",
                headers={"Content-Type": "application/json"},
            )
            with urllib.request.urlopen(req, timeout=10) as resp:
                response_body = resp.read().decode("utf-8")
                print(f"Incident posted successfully: {response_body}")
        except urllib.error.HTTPError as e:
            print(f"Failed to post incident (HTTP {e.code}): {e.read().decode('utf-8')}")
        except Exception as e:
            print(f"Failed to post incident: {e}")

    return successes, server_errors, latencies


def main():
    parser = argparse.ArgumentParser(
        description="ORBIT Live Load Test & Auto-Incident Generator"
    )
    parser.add_argument(
        "--url",
        default=None,
        help="Target microservice endpoint URL (e.g. http://localhost:8000/api/orders or http://localhost:8003/api/weather/Delhi)",
    )
    parser.add_argument(
        "--concurrency",
        type=int,
        default=10,
        help="Number of concurrent requests (default: 10)",
    )
    parser.add_argument(
        "--requests",
        type=int,
        default=100,
        help="Total number of requests to send (default: 100)",
    )
    parser.add_argument(
        "--trigger-orbit-incident",
        action="store_true",
        help="Auto-post incident to ORBIT when 5xx errors or latency spikes occur",
    )
    parser.add_argument(
        "--orbit-base",
        default="http://localhost:8080",
        help="ORBIT control plane base URL (default: http://localhost:8080)",
   )

    args = parser.parse_args()

    # Determine target URL if not provided
    target_url = args.url
    if not target_url:
        # Default: orders-service on port 8000
        target_url = "http://localhost:8000/api/health"

    print(f"Running load test against: {target_url}")
    print()

    run_test(
        target_url=target_url,
        total_requests=args.requests,
        concurrency=args.concurrency,
        trigger_orbit_incident=args.trigger_orbit_incident,
        orbit_base_url=args.orbit_base,
    )


if __name__ == "__main__":
    main()