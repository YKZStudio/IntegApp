#!/usr/bin/env python3
"""Sign reviewed format-1 catalog entries offline with the distribution PKCS#12 key."""
import argparse
import base64
import json
import os
import re
import unicodedata
from pathlib import Path
from urllib.parse import urlsplit

CERT_SHA256 = '5f63f3d2a5903f6ff10133b62fd06a764d584208459b2fc4453b88c4433bb670'
LIMIT = 512 * 1024


def field(value, size, required=True):
    if (not isinstance(value, str) or value.strip() != value or (required and not value)
            or len(value.encode('utf-16-le')) > 2 * size
            or any(unicodedata.category(c) == 'Cc' or '\u202a' <= c <= '\u202e' or '\u2066' <= c <= '\u2069' for c in value)):
        raise ValueError('invalid string field')
    return value


def https(value):
    url = urlsplit(field(value, 2048))
    if (url.scheme != 'https' or not url.hostname or url.username is not None or '#' in value
            or url.port == 0 or any(c.isspace() for c in value)):
        raise ValueError('expected an HTTPS URL without credentials or fragment')
    return value


def signing_bytes(app):
    """Same ordered, NUL-delimited UTF-8 fields as CatalogApp.signingBytes()."""
    kind = app.get('type', 'app')
    if kind not in ('app', 'module') or not re.fullmatch(r'[a-z][a-z0-9]*(?:[.-][a-z0-9]+)+', app['id']):
        raise ValueError('invalid type or ID')
    if not re.fullmatch(r'[0-9A-Fa-f]{64}', app['sha256']):
        raise ValueError('invalid SHA-256')
    parts = ['IntegApp-Catalog/1', kind, field(app['id'], 80), field(app['name'], 48), field(app['version'], 40),
             field(app.get('description', ''), 240, False), https(app['url']), app['sha256'].lower(),
             field(app.get('author', ''), 80, False), field(app.get('category', ''), 40, False)]
    screenshots, history = app.get('screenshots', []), app.get('history', [])
    if not isinstance(screenshots, list) or len(screenshots) > 6 or not isinstance(history, list) or len(history) > 20:
        raise ValueError('invalid screenshots or history')
    parts += [str(len(screenshots)), *(https(url) for url in screenshots), str(len(history))]
    for release in history:
        parts += [field(release['version'], 40), field(release.get('date', ''), 24, False),
                  field(release.get('notes', ''), 480, False)]
    return '\0'.join(parts).encode('utf-8')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('catalog', type=Path)
    parser.add_argument('--keystore', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    args = parser.parse_args()
    from cryptography.hazmat.primitives import hashes
    from cryptography.hazmat.primitives.asymmetric import padding, rsa
    from cryptography.hazmat.primitives.serialization.pkcs12 import load_key_and_certificates

    if args.catalog.stat().st_size > LIMIT:
        parser.error('catalog exceeds 512 KiB')
    index = json.loads(args.catalog.read_text(encoding='utf-8-sig'))
    if type(index.get('format')) is not int or index['format'] != 1 or not isinstance(index.get('apps'), list) or not 1 <= len(index['apps']) <= 200:
        parser.error('expected format 1 and 1–200 apps')
    records = [signing_bytes(app) for app in index['apps']]
    if len({(a.get('type', 'app'), a['id']) for a in index['apps']}) != len(records):
        parser.error('duplicate type and ID')
    password = os.environ.get('INTEGAPP_SIGNING_PASSWORD')
    if not password:
        parser.error('set INTEGAPP_SIGNING_PASSWORD')
    key, cert, _ = load_key_and_certificates(args.keystore.read_bytes(), password.encode())
    if not isinstance(key, rsa.RSAPrivateKey) or cert is None or cert.fingerprint(hashes.SHA256()).hex() != CERT_SHA256:
        parser.error('not the distribution certificate')
    for app, record in zip(index['apps'], records):
        signature = key.sign(record, padding.PKCS1v15(), hashes.SHA256())
        cert.public_key().verify(signature, record, padding.PKCS1v15(), hashes.SHA256())
        app.pop('official', None)
        app['signature'] = base64.b64encode(signature).decode('ascii')
    data = json.dumps(index, ensure_ascii=False, separators=(',', ':')).encode()
    if len(data) > LIMIT:
        parser.error('signed catalog exceeds 512 KiB')
    with args.output.open('xb') as output:
        output.write(data)


if __name__ == '__main__':
    main()
