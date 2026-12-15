#!/usr/bin/env python3
"""Check that the FOSS artifact contains no Google Play client code."""
import argparse
import re
import struct
import subprocess
import zipfile
from pathlib import Path

FORBIDDEN_TYPES = (
    "Lcom/google/android/gms/",
    "Lcom/google/android/play/",
    "Lcom/google/firebase/",
    "Lcom/google/android/datatransport/",
    "Landroidx/credentials/playservices/",
)
FORBIDDEN_MANIFEST = (
    "androidx.credentials.playservices",
    "PlayCoreDialogWrapperActivity",
    "com.google.android.gms.permission.AD_ID",
    "com.google.firebase.provider.FirebaseInitProvider",
)


def run(*args):
    return subprocess.check_output(args, text=True)


def dex_types(buf):
    if not re.match(rb"dex\n(?:03[5-9]|040)\x00", buf[:8]):
        raise ValueError("unrecognized DEX format")
    string_count, strings, type_count, types = struct.unpack_from("<4I", buf, 56)
    if not (string_count and type_count and strings >= 112 and types >= 112
            and strings + 4 * string_count <= len(buf) and types + 4 * type_count <= len(buf)):
        raise ValueError("invalid DEX type table")
    for (sid,) in struct.iter_unpack("<I", buf[types:types + 4 * type_count]):
        if sid >= string_count:
            raise ValueError("invalid DEX string index")
        offset, = struct.unpack_from("<I", buf, strings + sid * 4)
        for _ in range(5):  # Skip the ULEB128 UTF-16 length.
            c = buf[offset]
            offset += 1
            if c < 0x80:
                break
        else:
            raise ValueError("invalid DEX string length")
        yield buf[offset:buf.index(b"\x00", offset)].decode("utf-8", "replace")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--tools", type=Path, required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--code", required=True)
    parser.add_argument("--signer", required=True)
    parser.add_argument("--abis", nargs="+", required=True)
    args = parser.parse_args()
    apk = str(args.apk)
    badging = run(args.tools / "aapt2", "dump", "badging", apk)
    fields = dict(re.findall(r"(\w+)='([^']*)'", badging.splitlines()[0]))
    expected = {"name": "org.forkgram.classic", "versionCode": args.code,
                "versionName": args.version}
    if any(fields.get(k) != v for k, v in expected.items()):
        raise SystemExit(f"Wrong package, version, or code: {fields}")
    signer = run(args.tools / "apksigner", "verify", "--print-certs", apk)
    certs = re.findall(r"^Signer #\d+ certificate SHA-256 digest: (\w+)$", signer, re.M)
    if certs != [args.signer]:
        raise SystemExit(f"Unexpected signing certificate: {certs}")
    manifest = run(args.tools / "aapt2", "dump", "xmltree", apk, "--file", "AndroidManifest.xml")
    forbidden = {x for x in FORBIDDEN_MANIFEST if x in manifest}
    with zipfile.ZipFile(apk) as archive:
        names = archive.namelist()
        if len(set(names)) != len(names):
            raise SystemExit("APK contains duplicate entries")
        dex_names = [n for n in names if re.fullmatch(r"classes(?:[2-9]|[1-9]\d+)?\.dex", n)]
        if "classes.dex" not in dex_names:
            raise SystemExit("APK has no primary DEX")
        for name in dex_names:
            forbidden.update(t for t in dex_types(archive.read(name))
                             if t.lstrip("[").startswith(FORBIDDEN_TYPES))
        libs = {n for n in names if re.fullmatch(r"lib/[^/]+/[^/]+\.so", n)}
        if {n.split("/")[1] for n in libs} != set(args.abis):
            raise SystemExit(f"Unexpected native libraries: {sorted(libs)}")
        for abi in args.abis:
            for lib in ("libtmessages.49.so", "libtwidget.so"):
                if archive.getinfo(f"lib/{abi}/{lib}").file_size == 0:
                    raise SystemExit(f"Empty {lib} for {abi}")
    if forbidden:
        raise SystemExit("Google Play client code present:\n" + "\n".join(sorted(forbidden)[:40]))
    print(f"{fields['name']} {args.version} ({args.code}), {', '.join(args.abis)}; "
          f"signer verified, {len(dex_names)} DEX files clean")


if __name__ == "__main__":
    main()
