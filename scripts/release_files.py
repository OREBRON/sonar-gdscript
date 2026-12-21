#!/usr/bin/env python3
"""Write dist/: the plugin JAR with fixed archive times, its SHA-256 checksum and the release notes.

    mvn --batch-mode --no-transfer-progress clean verify
    python3 scripts/release_files.py --tag v1.0.0

With --tag the version in the POMs must be that release and CHANGELOG.md must have a section for it. Without it the
files are written for a trial. The packaging plugin stores the build time of every entry; this script stores the
entries sorted, uncompressed and with one fixed time instead, so the same classes always give the same checksum.
"""
import argparse
import hashlib
from pathlib import Path
import re
import shutil
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = 'META-INF/MANIFEST.MF'
FIXED_TIME = (1980, 1, 1, 0, 0, 0)


def version():
    return re.search(r'<artifactId>sonar-gdscript-parent</artifactId><version>([^<]+)</version>', (ROOT / 'pom.xml').read_text(encoding='utf-8')).group(1)


def notes(release):
    """The CHANGELOG section '## 1.0.0 (2026-12-22)' without its heading."""
    text = (ROOT / 'CHANGELOG.md').read_text(encoding='utf-8')
    match = re.search(rf'^## {re.escape(release)}\b[^\n]*\n(.*?)(?=^## |\Z)', text, re.MULTILINE | re.DOTALL)
    return match.group(1).strip() + '\n' if match else None


def normalize(source, target):
    with zipfile.ZipFile(source) as archive, zipfile.ZipFile(target, 'w', zipfile.ZIP_STORED) as result:
        # Java reads the manifest from the first entries of a JAR.
        for name in sorted((name for name in archive.namelist() if not name.endswith('/')), key=lambda name: (name != MANIFEST, name)):
            entry = zipfile.ZipInfo(name, FIXED_TIME)
            entry.create_system = 3
            entry.external_attr = 0o644 << 16
            result.writestr(entry, archive.read(name))


def main():
    parser = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    parser.add_argument('--tag', help='the release tag, such as v1.0.0')
    tag = parser.parse_args().tag
    current = version()
    changes = notes(current.removesuffix('-SNAPSHOT'))
    if tag and tag != f'v{current}':
        raise SystemExit(f'The tag is {tag} but the POMs have version {current}.')
    if tag and current.endswith('-SNAPSHOT'):
        raise SystemExit('A snapshot cannot be released.')
    if changes is None:
        raise SystemExit(f'CHANGELOG.md has no section for {current}.')
    jar = ROOT / 'sonar-gdscript-plugin' / 'target' / f'sonar-gdscript-plugin-{current}.jar'
    if not jar.exists():
        raise SystemExit(f'{jar.relative_to(ROOT)} is missing; run mvn clean verify first.')
    dist = ROOT / 'dist'
    shutil.rmtree(dist, ignore_errors=True)
    dist.mkdir()
    released = dist / jar.name
    normalize(jar, released)
    checksum = hashlib.sha256(released.read_bytes()).hexdigest()
    (dist / f'{jar.name}.sha256').write_text(f'{checksum}  {jar.name}\n', encoding='utf-8')
    (dist / 'NOTES.md').write_text(changes, encoding='utf-8')
    print(f'{checksum}  {jar.name}')
    return 0


if __name__ == '__main__':
    sys.exit(main())
