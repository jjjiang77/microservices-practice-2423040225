"""Create a local Compose environment once. Never overwrite an existing file."""
from pathlib import Path
import os
import secrets

root = Path(__file__).resolve().parents[1]
lines = []
for line in (root / ".env.example").read_text(encoding="utf-8").splitlines():
    key, _, value = line.partition("=")
    if value.startswith(("change-me-", "replace-with-")):
        # 64 hexadecimal characters are also valid Base64 for Nacos.
        line = f"{key}={secrets.token_hex(32)}"
    lines.append(line)
with os.fdopen(os.open(root / ".env", os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600),
               "w", encoding="utf-8") as output:
    output.write("\n".join(lines) + "\n")
