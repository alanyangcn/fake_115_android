"""Upload a signed APK to the site's dedicated machine-authenticated endpoint."""
import base64
import hashlib
import json
import os
import sys
import urllib.error
import urllib.request
from pathlib import Path

from release_config import parse_config
import runpy
version_code = runpy.run_path(str(Path(__file__).with_name("release-version.py")))["version_code"]


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        # Never forward the release credential to a redirected location.
        return None


def publish(raw, tag, apk, notes="", opener=None):
    config, _ = parse_config(raw)
    code = version_code(tag)
    path = Path(apk)
    if not 1 <= path.stat().st_size <= 32 * 1024 * 1024:
        raise ValueError("APK must be between 1 byte and 32 MiB")
    data = path.read_bytes()
    notes_bytes = notes.encode("utf-8")
    if len(notes_bytes) > 6000:
        raise ValueError("Release notes are too long")
    sha = hashlib.sha256(data).hexdigest()
    request = urllib.request.Request(config["siteUrl"].rstrip('/') + "/api/app-releases", data=data, method="POST", headers={
        "Authorization": "Bearer " + config["publishToken"],
        "Content-Type": "application/vnd.android.package-archive",
        "X-Release-Tag": tag,
        "X-Release-Sha256": sha,
        "X-Release-Notes": base64.b64encode(notes_bytes).decode("ascii"),
        "User-Agent": "Fake115-GitHub-Actions",
    })
    opener = opener or urllib.request.build_opener(NoRedirect())
    with opener.open(request, timeout=120) as response:
        if response.status not in (200, 201):
            raise ValueError("Unexpected publish response")
        result = json.loads(response.read(65536))
        if not isinstance(result, dict):
            raise ValueError("Invalid publish response")
        release = result.get("release", {})
        if not isinstance(release, dict):
            raise ValueError("Invalid release response")
        if not result.get("success") or release.get("versionCode") != code or release.get("sha256") != sha:
            raise ValueError("The server did not confirm the uploaded release")
    return sha


if __name__ == "__main__":
    try:
        publish(os.environ.get("RELEASE_CONFIG", ""), sys.argv[1], sys.argv[2], os.environ.get("RELEASE_NOTES", ""))
        print("Signed APK published successfully")
    except urllib.error.HTTPError as error:
        raise SystemExit(f"Publish rejected (HTTP {error.code}); verify the site deployment and release token")
    except (ValueError, OSError, IndexError):
        raise SystemExit("Publish failed; verify RELEASE_CONFIG, tag, APK and server availability")
