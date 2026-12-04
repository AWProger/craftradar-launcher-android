"""Verify APK integrity, Android native libraries, and the bundled Java 21 VM."""
import struct
import sys
import tarfile
import zipfile

arch = sys.argv[2] if len(sys.argv) > 2 else "arm64"
abi, machine = {"arm64": ("arm64-v8a", 183), "x86_64": ("x86_64", 62)}[arch]


def verify_elf(header, path):
    if len(header) != 20 or header[:6] != b"\x7fELF\x02\x01" or struct.unpack_from("<H", header, 18)[0] != machine:
        sys.exit(f"Expected {abi} ELF: {path}")


with zipfile.ZipFile(sys.argv[1]) as apk:
    if apk.testzip():
        sys.exit("Corrupt APK")
    for archive in (f"bin-{arch}.tar.xz", "universal.tar.xz"):
        path = f"assets/app_runtime/java/jre21/{archive}"
        with apk.open(path) as src:
            if src.read(6) != b"\xfd7zXZ\x00" or apk.getinfo(path).file_size < 1_000_000:
                sys.exit("Missing Java 21 archive: " + path)
    with apk.open(f"assets/app_runtime/java/jre21/bin-{arch}.tar.xz") as runtime:
        with tarfile.open(fileobj=runtime, mode="r|xz") as tar:
            for entry in tar:
                if entry.isfile() and entry.name.lstrip("./") == "lib/server/libjvm.so":
                    with tar.extractfile(entry) as jvm:
                        verify_elf(jvm.read(20), entry.name)
                    break
            else:
                sys.exit("Missing Java 21 VM")
    natives = [entry for entry in apk.namelist() if entry.startswith("lib/") and entry.endswith(".so")]
    if not natives:
        sys.exit("Missing native libraries")
    for path in natives:
        with apk.open(path) as src:
            header = src.read(20)
        if not path.startswith(f"lib/{abi}/"):
            sys.exit("Unexpected native library: " + path)
        verify_elf(header, path)
    print(f"Verified {abi} Java 21 VM and {len(natives)} native libraries")
