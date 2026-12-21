#!/usr/bin/env python3
"""
Convert a Playwright storage_state JSON (burner-account session) into a
Netscape cookies.txt that yt-dlp understands, dropped ATOMICALLY into the
cookie pool so the server never reads a half-written file.

Usage:
  python3 storage_state_to_cookies.py <state.json> <dest-cookies.txt>

Example (after your Playwright harvest saves ig-state.json):
  python3 scripts/storage_state_to_cookies.py \
      ig-state.json cookies/cookies_instagram_burner1.txt
"""
import json
import os
import sys
import tempfile


def main() -> None:
    if len(sys.argv) != 3:
        sys.exit("usage: storage_state_to_cookies.py <state.json> <dest-cookies.txt>")
    src, dest = sys.argv[1], sys.argv[2]

    with open(src, encoding="utf-8") as fh:
        state = json.load(fh)

    lines = ["# Netscape HTTP Cookie File"]
    for cookie in state.get("cookies", []):
        domain = cookie.get("domain", "")
        name = cookie.get("name", "")
        if not domain or not name:
            continue
        include_subdomains = "TRUE" if domain.startswith(".") else "FALSE"
        path = cookie.get("path", "/")
        secure = "TRUE" if cookie.get("secure") else "FALSE"
        expires = cookie.get("expires", -1)
        expires_int = int(expires) if isinstance(expires, (int, float)) and expires > 0 else 0
        lines.append(
            "\t".join(
                [domain, include_subdomains, path, secure, str(expires_int), name, cookie.get("value", "")]
            )
        )

    # Temp file in the SAME directory → os.replace is atomic on one filesystem.
    dest_dir = os.path.dirname(os.path.abspath(dest))
    fd, tmp_path = tempfile.mkstemp(dir=dest_dir, prefix=".cookies-", suffix=".tmp")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as out:
            out.write("\n".join(lines) + "\n")
        os.chmod(tmp_path, 0o644)
        os.replace(tmp_path, dest)
    finally:
        if os.path.exists(tmp_path):
            os.unlink(tmp_path)

    print(f"wrote {len(lines) - 1} cookies -> {dest}")


if __name__ == "__main__":
    main()
