"""Report static 16 KiB compatibility for the APK and bundled runtime binaries."""
import argparse
import io
import struct
import sys
import tarfile
import zipfile
from pathlib import PurePosixPath


PAGE_SIZE = 16 * 1024
RUNTIME_PREFIX = "assets/app_runtime/"
LOCAL_HEADER = struct.Struct("<4s22xHH")


def native_library(name):
    filename = PurePosixPath(name).name
    if filename.endswith((".sha1", ".sha256", ".sha512", ".md5")):
        return False
    return filename.endswith(".so") or ".so." in filename


def elf_issues(stream, size, expected=False):
    header = stream.read(64)
    if header[:4] != b"\x7fELF":
        return ["expected ELF shared library"] if expected else None
    if len(header) < 52 or header[4] not in (1, 2) or header[5] not in (1, 2):
        raise ValueError("invalid ELF header")
    endian = "<" if header[5] == 1 else ">"
    elf64 = header[4] == 2
    if elf64 and len(header) < 64:
        raise ValueError("truncated ELF64 header")
    if elf64:
        table = struct.unpack_from(endian + "Q", header, 32)[0]
        stride, count = struct.unpack_from(endian + "HH", header, 54)
        entry_format = struct.Struct(endian + "IIQQQQQQ")
    else:
        table = struct.unpack_from(endian + "I", header, 28)[0]
        stride, count = struct.unpack_from(endian + "HH", header, 42)
        entry_format = struct.Struct(endian + "IIIIIIII")
    if not count:
        return ["missing ELF program headers"] if expected else None
    if stride < entry_format.size or table < (64 if elf64 else 52) or table + count * stride > size:
        raise ValueError("invalid ELF program header table")
    # ELF32's table can start inside the bytes read above, including on a
    # non-seekable compressed runtime member.
    buffered = header[table:] if table < len(header) else b""
    remaining = max(0, table - len(header))
    while remaining:
        skipped = stream.read(min(remaining, 64 * 1024))
        if not skipped:
            raise ValueError("truncated ELF program header offset")
        remaining -= len(skipped)
    need = count * stride
    data = buffered[:need] + stream.read(max(0, need - len(buffered)))
    if len(data) != need:
        raise ValueError("truncated ELF program header table")
    issues = []
    has_load = False
    for index in range(count):
        entry = entry_format.unpack_from(data, index * stride)
        if entry[0] != 1:  # PT_LOAD
            continue
        has_load = True
        offset, address = entry[2:4] if elf64 else entry[1:3]
        alignment = entry[-1]
        if alignment < PAGE_SIZE or alignment & (alignment - 1):
            issues.append(f"PT_LOAD[{index}] p_align=0x{alignment:x}")
        elif (offset - address) % PAGE_SIZE:
            issues.append(f"PT_LOAD[{index}] offset 0x{offset:x} vs vaddr 0x{address:x}")
    if not has_load:
        return ["missing PT_LOAD segment"] if expected else None
    return issues


def raw_offset(apk_file, info):
    apk_file.seek(info.header_offset)
    header = apk_file.read(LOCAL_HEADER.size)
    if len(header) != LOCAL_HEADER.size or header[:4] != b"PK\x03\x04":
        raise ValueError(f"invalid local ZIP header for {info.filename}")
    _, name_size, extra_size = LOCAL_HEADER.unpack(header)
    return info.header_offset + LOCAL_HEADER.size + name_size + extra_size


def report(apk_path):
    count = 0
    findings = []

    def inspect(stream, label, size, library=False):
        nonlocal count
        try:
            issues = elf_issues(stream, size, library)
        except ValueError as error:
            raise ValueError(f"{label}: {error}") from error
        if issues is not None:
            count += 1
            findings.extend((label, issue) for issue in issues)

    with open(apk_path, "rb") as raw, zipfile.ZipFile(apk_path) as apk:
        for entry in apk.infolist():
            name = entry.filename
            if entry.is_dir():
                continue
            runtime_asset = name.startswith(RUNTIME_PREFIX)
            library = native_library(name)
            if library:
                with apk.open(entry) as stream:
                    inspect(stream, name, entry.file_size, True)
                # zipalign -P 16 checks page mapping for directly loaded APK
                # libraries. Compressed libraries and runtime assets unpacked
                # by FCL are judged by their ELF segments.
                if name.startswith("lib/") and entry.compress_type == zipfile.ZIP_STORED:
                    offset = raw_offset(raw, entry)
                    if offset % PAGE_SIZE:
                        findings.append((name, f"stored APK data offset 0x{offset:x} is not 16 KiB aligned"))
            elif runtime_asset and name.endswith((".tar.xz", ".tar.gz", ".tar")):
                with apk.open(entry) as stream, tarfile.open(fileobj=stream, mode="r|*") as archive:
                    for member in archive:
                        if member.isfile():
                            with archive.extractfile(member) as source:
                                inspect(source, f"{name}!{member.name}", member.size, native_library(member.name))
            elif runtime_asset and name.endswith((".jar", ".zip")):
                with apk.open(entry) as resource, zipfile.ZipFile(io.BytesIO(resource.read())) as archive:
                    for member in archive.infolist():
                        if not member.is_dir() and native_library(member.filename):
                            with archive.open(member) as source:
                                inspect(source, f"{name}!{member.filename}", member.file_size, True)
            elif runtime_asset:
                with apk.open(entry) as stream:
                    inspect(stream, name, entry.file_size)
    if not count:
        raise ValueError("APK contains no inspectable native binaries")
    return count, findings


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    parser.add_argument("--require-16k", action="store_true", help="exit 1 on a static compatibility finding")
    args = parser.parse_args()
    try:
        count, findings = report(args.apk)
    except (ValueError, OSError, EOFError, tarfile.TarError, zipfile.BadZipFile) as error:
        parser.exit(2, f"Unable to inspect APK: {error}\n")
    for name, issue in findings:
        print(f"{name}: {issue}")
    print(f"16 KiB: {count} native binaries inspected, {len(findings)} alignment findings.")
    print("Static report only. Verify Android startup and Java rendering on a device with PAGE_SIZE=16384.")
    return int(args.require_16k and bool(findings))


if __name__ == "__main__":
    sys.exit(main())
