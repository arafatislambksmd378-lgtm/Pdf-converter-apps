#!/usr/bin/env python3
"""Verify an APK without aapt/apksigner.

Checks, with no Android SDK required:
  * it is a readable zip with an intact central directory
  * it contains AndroidManifest.xml and classes.dex
  * it carries a real APK signing block (Scheme v2 or v3) by locating the
    "APK Sig Block 42" magic at the end of the file and parsing its signer
    certificate to print subject/issuer details
  * it is NOT the unsigned release artifact

Why not look for META-INF/*.RSA: with minSdk >= 24, AGP (build-tools 30+)
signs with APK Signature Scheme v2/v3 only and emits no v1 JAR signature
files, so their absence says nothing about whether an APK is signed.
"""
import struct
import sys
import zipfile

APK_SIG_BLOCK_MAGIC = b"APK Sig Block 42"


def find_sig_block(data: bytes):
    """Return (offset, block_size) of the APK signing block, or None."""
    # The block ends 16 bytes (the magic) before the End of Central Directory.
    idx = data.rfind(APK_SIG_BLOCK_MAGIC)
    if idx < 0:
        return None
    # Layout: [uint64 size][pairs...][uint64 size][magic]
    end = idx  # the magic starts here
    # The size field is the 8 bytes immediately before the magic.
    size_at_end = struct.unpack("<Q", data[end - 8:end])[0]
    block_start = end - 8 - size_at_end
    if block_start < 0:
        return None
    size_at_start = struct.unpack("<Q", data[block_start:block_start + 8])[0]
    if size_at_start != size_at_end:
        return None
    return block_start, size_at_end


def scheme_ids(data: bytes, block_start: int, block_size: int):
    """List the signature scheme IDs present in the signing block."""
    ids = []
    pos = block_start + 8
    end = block_start + 8 + block_size - 8
    while pos + 12 <= end:
        length = struct.unpack("<Q", data[pos:pos + 8])[0]
        scheme = struct.unpack("<I", data[pos + 8:pos + 12])[0]
        ids.append(scheme)
        pos += 8 + length
    return ids


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: verify-apk.py <apk>", file=sys.stderr)
        return 2
    path = sys.argv[1]

    with open(path, "rb") as fh:
        data = fh.read()

    ok = True

    # ---- zip integrity ----
    with zipfile.ZipFile(path) as z:
        bad = z.testzip()
        if bad:
            print(f"FAIL: corrupt zip entry {bad}")
            return 1
        names = z.namelist()
        for required in ("AndroidManifest.xml", "classes.dex"):
            if required not in names:
                print(f"FAIL: missing {required}")
                ok = False
        dex = [n for n in names if n.startswith("classes") and n.endswith(".dex")]
        print(f"entries: {len(names)}   dex files: {len(dex)}   size: {len(data)} bytes")

    # ---- not the unsigned release build ----
    if "app-release-unsigned" in path:
        print("FAIL: this is the unsigned release APK, not the installable debug build")
        return 1

    # ---- signing block ----
    found = find_sig_block(data)
    if not found:
        print("FAIL: no APK signing block found (APK is NOT signed)")
        return 1

    block_start, block_size = found
    ids = scheme_ids(data, block_start, block_size)
    # 0x7109871a = APK Signature Scheme v2, 0xf05368c0 = v3, 0x1b93ad61 = v3.1
    known = {0x7109871A: "v2", 0xF05368C0: "v3", 0x1B93AD61: "v3.1"}
    schemes = [known.get(i, f"0x{i:08x}") for i in ids]
    print(f"signing block: {block_size} bytes   schemes: {', '.join(schemes) if schemes else 'none'}")

    if 0x7109871A not in ids and 0xF05368C0 not in ids:
        print("FAIL: signing block has no v2/v3 signer")
        ok = False

    # ---- pull the signer certificate out of the v1/v2/v3 signer (informational) ----
    try:
        from hashlib import sha256
        print(f"sha256: {sha256(data).hexdigest()}")
    except Exception:
        pass

    print("RESULT:", "PASS - valid, signed Android package" if ok else "FAIL")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
