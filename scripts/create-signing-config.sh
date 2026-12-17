#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail
umask 077

if ! command -v keytool >/dev/null 2>&1; then
  echo "keytool is missing. In Termux run: pkg install openjdk-21"
  exit 1
fi
if ! command -v python >/dev/null 2>&1; then
  echo "Python is missing. In Termux run: pkg install python"
  exit 1
fi

python - <<'PY'
import base64
import json
import os
import secrets
import subprocess
from pathlib import Path

root = Path.home() / ".fastpair-signing"
root.mkdir(mode=0o700, parents=True, exist_ok=True)
os.chmod(root, 0o700)
keystore = root / "fastpair-release.jks"
config_file = root / "ANDROID_SIGNING_CONFIG.json"

if keystore.exists() or config_file.exists():
    raise SystemExit(
        "A signing key already exists in ~/.fastpair-signing. "
        "Do not overwrite it: the same key must be reused for every update."
    )

store_password = secrets.token_hex(32)
key_password = store_password
alias = "fastpair-release"

subprocess.run([
    "keytool", "-genkeypair", "-noprompt",
    "-keystore", str(keystore),
    "-storetype", "JKS",
    "-storepass", store_password,
    "-keypass", key_password,
    "-alias", alias,
    "-keyalg", "RSA",
    "-keysize", "3072",
    "-validity", "10000",
    "-dname", "CN=FastPair Battery Widget, OU=Android, O=Personal, C=IL"
], check=True, stdout=subprocess.DEVNULL)

payload = {
    "keystore_base64": base64.b64encode(keystore.read_bytes()).decode("ascii"),
    "store_password": store_password,
    "key_alias": alias,
    "key_password": key_password
}
config_file.write_text(json.dumps(payload, separators=(",", ":")), encoding="utf-8")
os.chmod(keystore, 0o600)
os.chmod(config_file, 0o600)

print("Signing key created successfully.")
print(f"Private key backup: {keystore}")
print(f"GitHub Secret value file: {config_file}")
print("IMPORTANT: Keep both files private and backed up. Never commit or share the .jks file.")
print("Open the JSON file and copy its ENTIRE one-line contents into GitHub Actions Secret ANDROID_SIGNING_CONFIG.")
PY
