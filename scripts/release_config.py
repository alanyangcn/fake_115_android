"""Read one GitHub Secret; never log its contents."""
import base64
import json
import os
import re
import uuid
from pathlib import Path
from urllib.parse import urlsplit

KEYS = {
    "storePassword": "RELEASE_STORE_PASSWORD",
    "keyAlias": "RELEASE_KEY_ALIAS",
    "keyPassword": "RELEASE_KEY_PASSWORD",
    "publishToken": "APP_RELEASE_TOKEN",
    "siteUrl": "APP_RELEASE_SITE",
}


def read_signing_properties(path):
    # java.util.Properties escapes are also used by Gradle's local.properties.
    values = {}
    pending = ""
    for raw in Path(path).read_text(encoding="iso-8859-1").splitlines():
        line = pending + (raw.lstrip() if pending else raw)
        trailing = len(line) - len(line.rstrip("\\"))
        if trailing % 2:
            pending = line[:-1]
            continue
        pending = ""
        line = line.lstrip(" \t\f")
        if not line or line.startswith(("#", "!")):
            continue
        end = 0
        while end < len(line):
            if line[end] == "\\":
                end += 2
            elif line[end] in "=: \t\f":
                break
            else:
                end += 1
        key = line[:end]
        separator = end
        while separator < len(line) and line[separator] in " \t\f":
            separator += 1
        if separator < len(line) and line[separator] in "=:":
            separator += 1
        value = line[separator:].lstrip(" \t\f")
        def unescape(match):
            if match.group(1):
                return chr(int(match.group(1), 16))
            char = match.group(2)
            return {"t": "\t", "n": "\n", "r": "\r", "f": "\f"}.get(char, char)
        pattern = r"\\u([0-9a-fA-F]{4})|\\(.)"
        values[re.sub(pattern, unescape, key)] = re.sub(pattern, unescape, value)
    return values


def parse_config(raw):
    try:
        config = json.loads(raw)
        if not isinstance(config, dict):
            raise ValueError()
        for key in ["keystoreBase64", *KEYS]:
            if not isinstance(config.get(key), str) or not config[key] or any(c in config[key] for c in "\r\n\x00"):
                raise ValueError()
        url = urlsplit(config["siteUrl"])
        if url.scheme != "https" or not url.netloc or url.username or url.password or url.query or url.fragment or url.path not in ["", "/"]:
            raise ValueError()
        if not re.fullmatch(r"[A-Za-z0-9_-]{32,256}", config["publishToken"]):
            raise ValueError()
        data = base64.b64decode(config["keystoreBase64"], validate=True)
        if not data or len(data) > 1024 * 1024:
            raise ValueError()
        return config, data
    except (ValueError, TypeError, KeyError):
        raise ValueError("RELEASE_CONFIG 格式不正确，请使用生成脚本重新生成") from None


def prepare(raw, directory, env_file):
    config, data = parse_config(raw)
    key = Path(directory) / "fake115-release.jks"
    descriptor = os.open(key, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(descriptor, "wb") as output:
        output.write(data)
    values = {env: config[name].rstrip('/') if name == 'siteUrl' else config[name] for name, env in KEYS.items()}
    values["RELEASE_STORE_FILE"] = str(key.resolve())
    with open(env_file, "a", encoding="utf-8") as output:
        for name, value in values.items():
            # GitHub command escaping prevents values from becoming workflow commands.
            escaped = value.replace('%', '%25').replace('\r', '%0D').replace('\n', '%0A')
            print(f"::add-mask::{escaped}")
            delimiter = uuid.uuid4().hex
            output.write(f"{name}<<{delimiter}\n{value}\n{delimiter}\n")


if __name__ == "__main__":
    try:
        prepare(os.environ.get("RELEASE_CONFIG", ""), os.environ["RUNNER_TEMP"], os.environ["GITHUB_ENV"])
    except (ValueError, KeyError):
        raise SystemExit("Missing or invalid RELEASE_CONFIG; regenerate it using scripts/create-release-config.py")
