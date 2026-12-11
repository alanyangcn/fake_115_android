import base64
import contextlib
import hashlib
import io
import json
import tempfile
import unittest
from pathlib import Path
from urllib.error import HTTPError
from release_config import parse_config, prepare, read_signing_properties
from publish_release import publish, NoRedirect, version_code


def config():
    return json.dumps(dict(keystoreBase64=base64.b64encode(b'fixture keystore').decode(),
        storePassword='store=pass', keyAlias='alias', keyPassword='keypass',
        publishToken='t' * 48, siteUrl='https://115.example'))


class ReleaseToolsTest(unittest.TestCase):
    def test_java_properties_signing_escapes_match_gradle(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'local.properties'
            path.write_bytes(b'RELEASE_KEY_PASSWORD=pass\\=word\\\\tail\nRELEASE_KEY_ALIAS=\\u0061lias\n')
            props = read_signing_properties(path)
            self.assertEqual('pass=word\\tail', props['RELEASE_KEY_PASSWORD'])
            self.assertEqual('alias', props['RELEASE_KEY_ALIAS'])
            path.write_bytes(b'RELEASE_KEY_ALIAS : hello\\\n  world\nRELEASE_STORE_PASSWORD  password  \n')
            props = read_signing_properties(path)
            self.assertEqual('helloworld', props['RELEASE_KEY_ALIAS'])
            self.assertEqual('password  ', props['RELEASE_STORE_PASSWORD'])

    def test_config_requires_https_without_credentials_and_one_valid_bundle(self):
        self.assertEqual(b'fixture keystore', parse_config(config())[1])
        for field, value in [('siteUrl', 'http://example.com'), ('siteUrl', 'https://user:pass@example.com'),
                             ('siteUrl', 'https://example.com/other'), ('publishToken', 'short'), ('keyPassword', 'bad\nvalue'), ('keystoreBase64', '!!')]:
            data = json.loads(config()); data[field] = value
            with self.assertRaises(ValueError): parse_config(json.dumps(data))
        with self.assertRaises(ValueError): parse_config('{}')

    def test_preparation_writes_private_key_and_exports_all_build_settings(self):
        with tempfile.TemporaryDirectory() as directory:
            env_file = Path(directory) / 'env'
            with contextlib.redirect_stdout(io.StringIO()): prepare(config(), directory, env_file)
            key = Path(directory) / 'fake115-release.jks'
            self.assertEqual(b'fixture keystore', key.read_bytes())
            self.assertEqual(0o600, key.stat().st_mode & 0o777)
            for name in ['RELEASE_STORE_FILE', 'RELEASE_STORE_PASSWORD', 'RELEASE_KEY_ALIAS', 'RELEASE_KEY_PASSWORD']:
                self.assertIn(name + '<<', env_file.read_text())

    def test_publisher_uploads_exact_bytes_and_metadata_with_dedicated_token(self):
        class Opener:
            def open(inner, request, timeout):
                self.assertEqual('https://115.example/api/app-releases', request.full_url)
                self.assertEqual('Bearer ' + 't' * 48, request.get_header('Authorization'))
                self.assertEqual(b'PK\x03\x04fixture', request.data)
                self.assertEqual('v1.0.1', request.get_header('X-release-tag'))
                self.assertEqual(hashlib.sha256(request.data).hexdigest(), request.get_header('X-release-sha256'))
                self.assertEqual('修复', base64.b64decode(request.get_header('X-release-notes')).decode())
                response = io.BytesIO(json.dumps({"success": True, "release": {"versionCode": 1000001, "sha256": hashlib.sha256(request.data).hexdigest()}}).encode()); response.status = 201
                return response
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'app.apk'; path.write_bytes(b'PK\x03\x04fixture')
            self.assertEqual(hashlib.sha256(path.read_bytes()).hexdigest(), publish(config(), 'v1.0.1', path, '修复', Opener()))
            path.write_bytes(b'')
            with self.assertRaises(ValueError): publish(config(), 'v1.0.1', path, opener=Opener())

    def test_publisher_rejects_success_http_without_release_confirmation(self):
        class InvalidOpener:
            def open(self, request, timeout):
                response = io.BytesIO(b'{"success":false}'); response.status = 200
                return response
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'app.apk'; path.write_bytes(b'PK\x03\x04fixture')
            with self.assertRaises(ValueError): publish(config(), 'v1.0.1', path, opener=InvalidOpener())

    def test_publisher_refuses_redirects_to_avoid_forwarding_credentials(self):
        self.assertIsNone(NoRedirect().redirect_request(None, None, 302, 'redirect', {}, 'https://evil.example'))

    def test_version_codes_are_ordered_and_reject_preleases_or_overflow(self):
        self.assertEqual(1002003, version_code('v1.2.3'))
        self.assertGreater(version_code('v2.0.0'), version_code('v1.999.999'))
        for tag in ['v1.0.1-beta', 'v01.2.3', 'v1.1000.0', 'v999999.0.0', 'v0.0.0']:
            with self.assertRaises(ValueError): version_code(tag)
