"""Check the signing identity of the verified MyVPN APK against the 2.4.5 release."""
import hashlib
from pathlib import Path
import struct
import subprocess
import sys
import zipfile

EXPECTED = "ae59c14e18649b3ac18ccd944a9bc1873b100efd25cd3cb3b7b3d3c4b26532ea"


def fields(buf):
    while buf:
        size, = struct.unpack_from("<I", buf)
        if not size or len(buf) < 4 + size:
            raise ValueError("Invalid APK signing field")
        yield buf[4:4 + size]
        buf = buf[4 + size:]


def verify_identity(path):
    # apksigner verifies the APK first. Compare DER certificates separately because
    # the CLI's printed signer labels vary between Android build tools.
    with zipfile.ZipFile(path) as apk, path.open("rb") as stream:
        stream.seek(apk.start_dir - 24)
        size, magic = struct.unpack("<Q16s", stream.read(24))
        if magic != b"APK Sig Block 42" or not 24 < size < apk.start_dir:
            raise ValueError("Invalid APK signing block")
        stream.seek(apk.start_dir - size - 8)
        if struct.unpack("<Q", stream.read(8))[0] != size:
            raise ValueError("Mismatched APK signing block size")
        block = memoryview(stream.read(size - 24))
    seen = set()
    while block:
        length, scheme = struct.unpack_from("<QI", block)
        if length < 4 or length + 8 > len(block):
            raise ValueError("Invalid signing record")
        value, block = block[12:8 + length], block[8 + length:]
        if scheme not in (0x7109871A, 0xF05368C0, 0x1B93AD61):
            continue
        if scheme in seen:
            raise ValueError("Duplicate APK signature scheme")
        seen.add(scheme)
        signers, = fields(value)
        signer, = fields(signers)
        signed_data = next(fields(signer))
        entries = fields(signed_data)
        next(entries)  # signed digests
        certificate = next(fields(next(entries)))
        digest = hashlib.sha256(certificate).hexdigest()
        print(path.name, hex(scheme), digest)
        if digest != EXPECTED:
            raise ValueError("MyVPN production signing certificate mismatch")
    if 0x7109871A not in seen:
        raise ValueError("Missing APK v2 signature for Android 7")


if __name__ == "__main__":
    tool, filename = sys.argv[1:]
    subprocess.run([tool, "verify", "--verbose", filename], check=True)
    verify_identity(Path(filename))
