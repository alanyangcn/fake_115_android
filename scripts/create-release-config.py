#!/usr/bin/env python3
"""Generate a single Secret bundle from local signing settings, without printing credentials."""
import argparse
import base64
import json
import os
import secrets
from pathlib import Path
from release_config import parse_config, read_signing_properties

parser = argparse.ArgumentParser()
parser.add_argument('--site-url', required=True)
parser.add_argument('--output', required=True, help='Private output file outside the repository')
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
output = Path(args.output).expanduser().resolve()
if output == root or root in output.parents:
    parser.error('Output must be outside the repository')
values = read_signing_properties(root / 'local.properties')
try:
    keystore = Path(values['RELEASE_STORE_FILE'])
    if not keystore.is_absolute():
        keystore = root / 'app' / keystore
    config = {
        'keystoreBase64': base64.b64encode(keystore.read_bytes()).decode(),
        'storePassword': values['RELEASE_STORE_PASSWORD'],
        'keyAlias': values['RELEASE_KEY_ALIAS'],
        'keyPassword': values['RELEASE_KEY_PASSWORD'],
        'siteUrl': args.site_url.rstrip('/'),
        'publishToken': secrets.token_urlsafe(48),
    }
    serialized = json.dumps(config)
    parse_config(serialized)
    descriptor = os.open(output, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(descriptor, 'w', encoding='utf-8') as target:
        target.write(serialized)
except (KeyError, OSError, ValueError):
    parser.exit(1, 'Could not generate configuration; verify local signing settings and a new output path.\n')
print('Private configuration created. Upload this file as the RELEASE_CONFIG GitHub Secret.')
