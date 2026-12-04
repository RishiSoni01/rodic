#!/usr/bin/env python3
"""Create the durable release signing identity outside the repository. Never overwrites a key."""
import os
from pathlib import Path
import secrets
import subprocess
import sys

directory = Path(sys.argv[1]).expanduser().resolve()
repository = Path(__file__).resolve().parents[1]
if directory == repository or repository in directory.parents:
    raise SystemExit("Signing material must be outside the repository.")
directory.mkdir(parents=True, exist_ok=True, mode=0o700)
directory.chmod(0o700)
key = directory / "rodic-release.p12"
properties = directory / "signing.properties"
if key.exists() or properties.exists():
    raise SystemExit("Existing signing material retained. Reuse it; this helper never overwrites keys.")
password = secrets.token_urlsafe(36)
environment = dict(os.environ, RODIC_KEY_PASSWORD=password)
result = subprocess.run([
    "keytool", "-genkeypair", "-noprompt", "-keystore", str(key), "-storetype", "PKCS12",
    "-alias", "rodic-evaluation", "-keyalg", "RSA", "-keysize", "3072", "-validity", "10000",
    "-storepass:env", "RODIC_KEY_PASSWORD", "-keypass:env", "RODIC_KEY_PASSWORD",
    "-dname", "CN=Site Inspection Evaluation, OU=Application Development"
], env=environment, capture_output=True)
if result.returncode:
    raise SystemExit("Key generation failed. Inspect keytool availability; no credentials were printed.")
key.chmod(0o600)
with properties.open("x") as output:
    properties.chmod(0o600)
    output.write(f"storeFile={str(key).replace(chr(92), chr(92)*2)}\nstorePassword={password}\nkeyAlias=rodic-evaluation\nkeyPassword={password}\n")
print("Release signing identity created outside the repository. Back up that private directory securely.")
