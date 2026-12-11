#!/usr/bin/env python3
"""Translate a stable release tag into Android's monotonically ordered version."""
import re
import sys


def version_code(tag):
    match = re.fullmatch(r"v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)", tag)
    if not match:
        raise ValueError("标签必须为 v主版本.次版本.补丁，例如 v1.0.1")
    major, minor, patch = map(int, match.groups())
    if major > 2099 or minor > 999 or patch > 999:
        raise ValueError("版本号超出范围")
    code = major * 1_000_000 + minor * 1_000 + patch
    if not 1 <= code <= 2_100_000_000:
        raise ValueError("versionCode 超出 Android 范围")
    return code


if __name__ == "__main__":
    try:
        tag = sys.argv[1]
        print(f"VERSION_NAME={tag[1:]}")
        print(f"VERSION_CODE={version_code(tag)}")
    except (ValueError, IndexError) as error:
        sys.exit(str(error))
