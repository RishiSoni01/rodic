#!/usr/bin/env python3
"""Observe reboot recovery through HTTP without reopening the Android application."""
import base64
import hashlib
import json
import os
import sys
import time
import urllib.error
import urllib.request
import uuid

inspection = str(uuid.UUID(sys.argv[1]))
origin = os.environ.get("RODIC_TEST_URL", "http://localhost:8080").rstrip("/")
credentials = os.environ.get("RODIC_TEST_CREDENTIALS", "engineer:RodicDemo!2026")
headers = {
    "Authorization": "Basic " + base64.b64encode(credentials.encode()).decode(),
    "X-Rodic-Client": "acceptance-test",
    "Content-Type": "application/json",
}


def request(suffix="", body=None):
    req = urllib.request.Request(
        f"{origin}/api/inspections/{inspection}{suffix}", data=body, headers=headers
    )
    with urllib.request.urlopen(req, timeout=5) as response:
        return json.load(response)


deadline = time.monotonic() + 180
last_error = "No server acknowledgement yet"
while time.monotonic() < deadline:
    try:
        record = request()
        if record["outcome"] == "ACCEPTED":
            assert len(record["photos"]) == 3, record
            assert len({p["id"] for p in record["photos"]}) == 3, record
            for photo in record["photos"]:
                req = urllib.request.Request(
                    f"{origin}/api/photos/{photo['id']}", headers=headers
                )
                with urllib.request.urlopen(req, timeout=5) as response:
                    evidence = response.read()
                assert len(evidence) == photo["bytes"]
                assert hashlib.sha256(evidence).hexdigest() == photo["sha256"]
            repeated = request("/finalize", b"{}")
            assert repeated["received_at"] == record["received_at"]
            assert repeated["photos"] == record["photos"]
            print(f"PASS: {inspection}: accepted with 3 unique photos, matching sizes and SHA-256; replay unchanged")
            break
        last_error = record["outcome"]
    except (urllib.error.URLError, TimeoutError) as error:
        last_error = str(error)
    time.sleep(2)
else:
    raise SystemExit(f"Background sync was not observed in 180 seconds: {last_error}")
