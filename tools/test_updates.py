import base64
import hashlib
import json
import shutil
import subprocess
import tempfile
import unittest
import zipfile
from pathlib import Path

import pack


class UpdateTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.source = self.root / 'project'
        self.source.mkdir()
        (self.source / 'layout.json').write_text('{"widgets":[]}')
        self.manifest = dict(format=2, id='test.notes', name={'default': 'Notes', 'zh': '笔记'}, version='1.10',
                             author='Example', entry='layout.json', changelog={'default': 'First\nSecond', 'zh': '说明'},
                             dataVersion=2, migrations=[{'from': 1, 'to': 2, 'rename': {'note': 'body'}},
                                                       {'from': 2, 'to': 1, 'rename': {'body': 'note'}}])
        self.output = self.root / 'app.integapp'

    def build(self, key=None):
        (self.source / 'manifest.json').write_text(json.dumps(self.manifest), encoding='utf-8')
        pack.pack(self.source, self.output, key)

    def test_localization_and_schema_validation(self):
        self.build()
        for key, value in [('name', {'zh': '笔记'}), ('description', {'default': 'a', 'en': 3}),
                           ('name', {'default': 'a', 'zh': 'a', 'ZH': 'b'}), ('dataVersion', True),
                           ('migrations', [{'from': 1, 'to': 3}]), ('migrations', [{'from': 1, 'to': 2, 'drop': 'a'}]),
                           ('migrations', [{'from': 1, 'to': 2, 'rename': {'a': 'b', 'x': 'b'}}]),
                           ('migrations', self.manifest['migrations'] * 2), ('signingKey', 'invalid'),
                           ('extra', [0] * 513), ('extra', json.loads('[' * 16 + '0' + ']' * 16)),
                           ('extra', float('nan')), ('extra', 10**129)]:
            with self.subTest(key=key, value=value), self.assertRaises(ValueError):
                old = self.manifest
                try:
                    self.manifest = dict(old, **{key: value})
                    self.build()
                finally:
                    self.manifest = old

    def test_example_update_has_a_reversible_storage_path(self):
        examples = Path(__file__).resolve().parents[1] / 'examples' / 'updates'
        def package(name):
            pack.pack(examples / name, self.output)
            with zipfile.ZipFile(self.output) as archive:
                manifest = json.loads(archive.read('manifest.json'))
                widgets = json.loads(archive.read(manifest['entry']))['widgets']
                return manifest, next(w['storageKey'] for w in widgets if w['type'] == 'input')

        old, first = package('v1')
        new, second = package('v2')
        self.assertEqual(old['id'], new['id'])
        self.assertEqual(old['author'], new['author'])
        self.assertEqual(set(new['permissions']) - set(old['permissions']), {'fileWrite'})
        renames = {(m['from'], m['to']): m['rename'] for m in new['migrations']}
        self.assertEqual(second, renames[1, 2][first])
        self.assertEqual(first, renames[2, 1][second])

    @unittest.skipUnless(shutil.which('openssl'), 'requires OpenSSL')
    def test_rsa_signature_verifies_outside_packer(self):
        key = self.root / 'author.pem'
        subprocess.run(['openssl', 'genrsa', '-out', str(key), '2048'], check=True)
        (self.source / 'data').mkdir()
        (self.source / 'data' / 'a.txt').write_bytes(b'abcd' * 50000)
        self.build(key)
        with zipfile.ZipFile(self.output) as archive:
            self.assertIsNone(archive.testzip())
            manifest = json.loads(archive.read('manifest.json'))
            self.assertNotIn('signingKey', json.loads((self.source / 'manifest.json').read_text()))
            (self.root / 'public.der').write_bytes(base64.b64decode(manifest.pop('signingKey')))
            self.assertEqual(manifest, self.manifest)
            (self.root / 'sig').write_bytes(base64.b64decode(archive.read('META-INF/signature.txt')))
            data = b'IntegApp-v1\n'
            for path in ['data/a.txt', 'layout.json', 'manifest.json']:
                data += f'{hashlib.sha256(archive.read(path)).hexdigest()}  {path}\n'.encode()
            subprocess.run(['openssl', 'dgst', '-sha256', '-verify', 'public.der', '-keyform', 'DER',
                            '-signature', 'sig'], input=data, cwd=self.root, check=True, capture_output=True)
