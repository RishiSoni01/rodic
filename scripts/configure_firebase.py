#!/usr/bin/env python3
"""Configure local FCM files without printing or committing service-account secrets."""
import argparse
import json
import os
from pathlib import Path


def configure(android_file: Path, account_file: Path, root: Path):
    android = json.loads(android_file.read_text())
    account = json.loads(account_file.read_text())
    project = android["project_info"]
    client = next((c for c in android["client"] if c["client_info"]["android_client_info"]["package_name"] == "com.rodic.site"), None)
    if client is None:
        raise ValueError("Register the Android package com.rodic.site in Firebase.")
    if account.get("type") != "service_account" or account.get("project_id") != project["project_id"]:
        raise ValueError("The service account and Android app must belong to the same Firebase project.")
    if not account.get("private_key") or not account.get("client_email"):
        raise ValueError("Select the downloaded Firebase service-account JSON file.")
    values = {
        "fcmAppId": client["client_info"]["mobilesdk_app_id"],
        "fcmProjectId": project["project_id"],
        "fcmApiKey": client["api_key"][0]["current_key"],
        "fcmSenderId": project["project_number"],
    }
    if any(not isinstance(v, str) or not v or any(c in v for c in '\r\n\\"') for v in values.values()):
        raise ValueError("Firebase Android configuration contains invalid values.")
    runtime = root / ".runtime"
    runtime.mkdir(parents=True, exist_ok=True)
    runtime.chmod(0o700)
    properties = runtime / "firebase.properties"
    properties.write_text("".join(f"{key}={value}\n" for key, value in values.items()))
    properties.chmod(0o600)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--android", type=Path, required=True, help="Path to google-services.json")
    parser.add_argument("--service-account", type=Path, required=True, help="Path to private service-account JSON")
    args = parser.parse_args()
    try:
        configure(args.android, args.service_account, Path(__file__).resolve().parents[1])
    except (ValueError, KeyError, IndexError, OSError):
        parser.exit(1, "Configuration failed. Check file access, the com.rodic.site Android app, and matching Firebase projects. No secrets were printed.\n")
    import subprocess
    subprocess.run(["docker", "volume", "create", "rodic_firebase_credentials"], check=True, stdout=subprocess.DEVNULL)
    subprocess.run(["docker", "run", "--rm", "--user", "0:0", "--entrypoint", "sh",
        "--mount", f"type=bind,source={args.service_account.resolve()},target=/source.json,readonly",
        "--mount", "type=volume,source=rodic_firebase_credentials,target=/secrets",
        "postgres:18.7-alpine", "-c", "cp /source.json /secrets/firebase.json && chown 10001:10001 /secrets/firebase.json && chmod 600 /secrets/firebase.json"], check=True, stdout=subprocess.DEVNULL)
    print("Firebase configured locally. Rebuild the APK and start Compose with compose.firebase.yaml. Real push delivery still needs verification.")
