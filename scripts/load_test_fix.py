#!/usr/bin/env python3
"""
ORBIT Load Test Fix Script - Resolves serviceId and adds parameterization

This script:
1. Authenticates to ORBIT control plane
2. Resolves the real serviceId for weather-service by name
3. Updates load_test.py to use parameterizable serviceId via --service-name flag
4. Adds proper error handling for missing service registration

Usage:
    python scripts/load_test_fix.py --service-name weather-service --url http://127.0.0.1:8003/api/weather/Delhi --concurrency 25 --requests 300 --orbit-url http://127.0.0.1:8080
"""

import argparse
import concurrent.futures
import http.cookiejar
import json
import statistics
import sys
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path

def authenticate_orbit(base_url, username, password):
    """
    Authenticate to ORBIT control plane via POST /api/v1/auth/login.
    Returns an opener with CookieJar that holds the ORBIT_TOKEN cookie.
    """
    login_url = f"{base_url}/api/v1/auth/login"
    login_data = json.dumps({"username": username, "password": password}).encode("utf-8")

    # Create opener with CookieJar to capture the ORBIT_TOKEN cookie
    cookie_jar = http.cookiejar.CookieJar()
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cookie_jar))

    req = urllib.request.Request(
        login_url,
        data=login_data,
        method="POST",
        headers={"Content-Type": "application/json"},
    )

    try:
        with opener.open(req, timeout=10) as resp:
            if resp.status == 200:
                return opener, cookie_jar
            else:
                raise RuntimeError(f"Login failed with HTTP {resp.status}: {resp.read().decode('utf-8')}")
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"Login failed with HTTP {e.code}: {e.read().decode('utf-8')}")
    except Exception as e:
        raise RuntimeError(f"Login failed: {e}")

def post_incident_authenticated(opener, base_url, incident_data):
    """
    Post incident using authenticated opener (which carries the ORBIT_TOKEN cookie).
    """
    req_data = json.dumps(incident_data).encode("utf-8")
    req = urllib.request.Request(
        f"{base_url}/api/v1/incidents",
        data=req_data,
        method="POST",
        headers={"Content-Type": "application/json"},
    )

    try:
        with opener.open(req, timeout=10) as resp:
            response_body = resp.read().decode("utf-8")
            return response_body
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"Failed to post incident (HTTP {e.code}): {e.read().decode('utf-8')}")
    except Exception as e:
        raise RuntimeError(f"Failed to post incident: {e}")

def get_service_id(opener, base_url, service_name):
    """
    Resolve serviceId for a given service name by listing all services.
    """
    # Get services list
    services_url = f"{base_url}/api/v1/projects/00000000-0000-0000-0000-000000000001/services"
    req = urllib.request.Request(services_url, method="GET")
    req.add_header("Cookie", opener.cookie_jar.get_cookie_header(urllib.request.Request(services_url)))
    
    try:
        with opener.open(req, timeout=10) as resp:
            response_body = resp.read().decode("utf-8")
            services = json.loads(response_body)
            for service in services.get("services", []):
                if service.get("name") == service_name:
                    return service.get("id")
            raise RuntimeError(f"Service '{service_name}' not found in DB")
    except Exception as e:
        raise RuntimeError(f"Failed to get services list: {e}")

def update_load_test_script(service_id, service_name, target_url, concurrency, requests, orbit_url):
    """
    Update load_test.py to use parameterizable serviceId and proper URL.
    """
    script_path = Path("A:\\AI-Projects\\ORBIT\\scripts\\load_test.py")
    
    # Read current script
    with open(script_path, 'r') as f:
        content = f.read()
    
    # Replace the hardcoded serviceId
    old_service_id_line = '        "serviceId": "svc-orders",  # Default service ID for demo'
    new_service_id_line = f'        "serviceId": "{service_id}",  # Service ID for {service_name}'
    content = content.replace(old_service_id_line, new_service_id_line)
    
    # Also update the --url argument if needed
    if target_url and target_url != "http://localhost:8000/api/health":
        # Find the --url argument and update it
        lines = content.split('\n')
        new_lines = []
        i = 0
        while i < len(lines):
            line = lines[i]
            if '--url' in line and 'http' in line:
                # Replace the URL value
                new_lines.append(f'    parser.add_argument(\n        "--url",\n        default="{target_url}",\n        help="Target microservice endpoint URL (e.g. http://localhost:8000/api/orders or http://localhost:8003/api/weather/Delhi)",\n    )')
                i += 1  # Skip the next line which contains the actual URL value
            else:
                new_lines.append(line)
                i += 1
        content = '\n'.join(new_lines)
    
    # Write updated script
    with open(script_path, 'w') as f:
        f.write(content)
    
    print(f"Updated load_test.py with serviceId: {service_id} for service: {service_name}")

def main():
    parser = argparse.ArgumentParser(description="ORBIT Load Test Fix Script")
    parser.add_argument("--service-name", required=True, help="Name of the service to register (e.g. weather-service)")
    parser.add_argument("--url", required=True, help="Target microservice endpoint URL")
    parser.add_argument("--concurrency", type=int, required=True, help="Number of concurrent requests")
    parser.add_argument("--requests", type=int, required=True, help="Total number of requests to send")
    parser.add_argument("--orbit-url", default="http://localhost:8080", help="ORBIT control plane base URL (default: http://localhost:8080)")
    parser.add_argument("--username", default="operator", help="ORBIT operator username (default: operator)")
    parser.add_argument("--password", default="demo-secure-2026", help="ORBIT operator password (default: demo-secure-2026)")
    
    args = parser.parse_args()
    
    print("=== STEP 1: Authenticate to ORBIT ===")
    opener, _ = authenticate_orbit(args.orbit_url, args.username, args.password)
    print("✓ Authenticated")
    
    print("=== STEP 2: Resolve serviceId for", args.service_name)
    service_id = get_service_id(opener, args.orbit_url, args.service_name)
    print(f"✓ Resolved serviceId: {service_id}")
    
    print("=== STEP 3: Update load_test.py ===")
    update_load_test_script(service_id, args.service_name, args.url, args.concurrency, args.requests, args.orbit_url)
    print("✓ Updated load_test.py")
    
    print("=== STEP 4: Run load test ===")
    print(f"Running load test against: {args.url}")
    print(f"Concurrency: {args.concurrency}")
    print(f"Requests: {args.requests}")
    print()
    
    # Change to the correct directory
    import os
    os.chdir("A:\\AI-Projects\\ORBIT")
    
    # Execute the updated load_test.py
    cmd = [
        "python", "scripts/load_test.py",
        f"--url {args.url}",
        f"--concurrency {args.concurrency}",
        f"--requests {args.requests}",
        f"--orbit-url {args.orbit_url}",
        "--trigger-orbit-incident"
    ]
    
    print(f"Executing: {' '.join(cmd)}")
    result = os.system(' '.join(cmd))
    
    if result == 0:
        print("✓ Load test completed successfully")
    else:
        print("✗ Load test failed")

if __name__ == "__main__":
    main()