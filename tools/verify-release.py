#!/usr/bin/env python3
"""Validate the signed APK against the trusted unsigned Release and project certificate."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import zipfile

PROJECT_CERT = "36b0ff683226a49f7bc8b2a0193c2812d1c35e246521a6abaaefc94ba6c54d05"
SIGNATURE = re.compile(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:RSA|DSA|EC|SF))", re.I)


def run(tool, *args):
    result = subprocess.run([tool, *args], text=True, stdout=subprocess.PIPE,
                            env={**os.environ, "LC_ALL": "C"}, check=True)
    return result.stdout


def payload(path):
    with zipfile.ZipFile(path) as apk:
        names = apk.namelist()
        if len(names) != len(set(names)):
            raise ValueError("Duplicate ZIP entry")
        return {n: hashlib.sha256(apk.read(n)).digest() for n in names if not SIGNATURE.fullmatch(n)}


def check_badging(text):
    match = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", text, re.M)
    if not match or match.groups() != ("me.yun.usagipass", "18", "0.9.0"):
        raise ValueError("Unexpected application ID or version")
    if "application-debuggable" in text:
        raise ValueError("Debuggable APK")


def check_certificate(text):
    # Build Tools 37 labels certificates by scheme, older versions by signer index.
    counts = re.findall(r"^Number of signers:[ \t]*(\d+)[ \t]*$", text, re.M)
    digests = [line.strip() for line in text.splitlines() if "certificate SHA-256 digest:" in line]
    pattern = r"(?:Signer #1|V\d+\.\d+ Signer:) certificate SHA-256 digest:[ \t]*([0-9a-fA-F]{64})"
    match = re.fullmatch(pattern, digests[0]) if len(digests) == 1 else None
    if counts != ["1"] or match is None or match.group(1).lower() != PROJECT_CERT:
        raise ValueError("Expected a single project signing certificate")


def verify(unsigned, signed):
    if unsigned.samefile(signed):
        raise ValueError("Supply separate unsigned and signed files")
    check_certificate(run("apksigner", "verify", "--verbose", "--print-certs", str(signed)))
    check_badging(run("aapt2", "dump", "badging", str(signed)))
    contents = payload(unsigned)
    if contents != payload(signed):
        raise ValueError("Signed APK differs from the trusted build")
    for name in ("java_init.list", "module.prop", "scope.list"):
        if "META-INF/xposed/" + name not in contents:
            raise ValueError("Missing module metadata: " + name)
    print("UsagiPass v0.9.0 (18) Release verified")
    print("Signer SHA-256:", PROJECT_CERT)
    print("APK SHA-256:", hashlib.sha256(signed.read_bytes()).hexdigest())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("unsigned", type=Path, help="Trusted, unsigned Release APK")
    parser.add_argument("signed", type=Path, help="Project-signed copy of the same build")
    args = parser.parse_args()
    try:
        verify(args.unsigned.resolve(), args.signed.resolve())
    except (OSError, ValueError, subprocess.CalledProcessError, zipfile.BadZipFile) as error:
        sys.exit("Verification failed: " + str(error))
