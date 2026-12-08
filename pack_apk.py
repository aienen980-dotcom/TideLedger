#!/usr/bin/env python3
"""Assemble the APK from the checked-in Android resource carrier and fresh code."""
import argparse
from pathlib import Path
import struct
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile, ZipInfo

ANDROID_NS = "http://schemas.android.com/apk/res/android"
RESOURCE_NAMES = ("AndroidManifest.xml", "resources.arsc", "res/mipmap-xxxhdpi-v4/ic_tideledger.png")
ABIS = ("arm64-v8a", "x86_64")
APK_TIMESTAMP = (2026, 12, 5, 0, 0, 0)


def xml_string_pool(data):
    offset = struct.unpack_from("<H", data, 2)[0]
    kind, header, size, count, style_count, flags, start, _ = struct.unpack_from("<HH6I", data, offset)
    if kind != 1 or header != 28 or style_count or flags:
        raise ValueError("Expected the V25 UTF-16 Android manifest resource")
    strings = []
    for i in range(count):
        pointer = offset + start + struct.unpack_from("<I", data, offset+28+4*i)[0]
        length = struct.unpack_from("<H", data, pointer)[0]
        if length >= 0x8000:
            raise ValueError("Unsupported manifest string length")
        strings.append(data[pointer+2:pointer+2+length*2].decode("utf-16-le"))
    return offset, size, strings


def manifest_attributes(data, body, strings, tag):
    while body < len(data):
        kind, header, length = struct.unpack_from("<HHI", data, body)
        if length < 8 or body+length > len(data):
            raise ValueError("Corrupt Android manifest chunk")
        if kind == 0x0102:
            extension = body+header
            _, name, start, stride, count = struct.unpack_from("<IIHHH", data, extension)
            if strings[name] == tag:
                result = {}
                for i in range(count):
                    position = extension+start+stride*i
                    namespace, key, _, _, _, dtype, value = struct.unpack_from("<IIIHBBI", data, position)
                    decoded = strings[value] if dtype == 3 else value
                    result[(None if namespace == 0xffffffff else strings[namespace], strings[key])] = (
                        position, dtype, value, decoded)
                return result
        body += length
    raise ValueError("Missing Android manifest element " + tag)


def patch_manifest(data, version, code):
    offset, size, strings = xml_string_pool(data)
    attrs = manifest_attributes(data, offset+size, strings, "manifest")
    if attrs[(None, "package")][3] != "com.tideledger.mobile":
        raise ValueError("Unexpected package name in Android resources")
    _, name_type, name_value, _ = attrs[(ANDROID_NS, "versionName")]
    position, code_type, _, _ = attrs[(ANDROID_NS, "versionCode")]
    if name_type != 3 or code_type != 0x10:
        raise ValueError("Unexpected types for Android version fields")
    strings[name_value] = version
    buffer = bytearray()
    pointers = bytearray()
    for text in strings:
        raw = text.encode("utf-16-le")
        pointers.extend(struct.pack("<I", len(buffer)))
        buffer.extend(struct.pack("<H", len(raw)//2) + raw + b"\0\0")
    start = 28+len(pointers)
    buffer.extend(b"\0"*((-(start+len(buffer))) % 4))
    pool = struct.pack("<HH6I", 1, 28, start+len(buffer), len(strings), 0, 0, start, 0) + pointers + buffer
    output = bytearray(data)
    struct.pack_into("<I", output, position+16, code)
    output[offset:offset+size] = pool
    struct.pack_into("<I", output, 4, len(output))
    return output


def write_entry(archive, name, data, compression):
    entry = ZipInfo(name, APK_TIMESTAMP)
    entry.compress_type = compression
    entry.create_system = 3
    entry.external_attr = 0o100644 << 16
    if compression == ZIP_STORED:
        padding = (-(archive.fp.tell()+30+len(name.encode("utf-8")))) % 4
        if padding:
            size = padding+4
            entry.extra = struct.pack("<HH", 0xd935, size-4)+b"\0"*(size-4)
    archive.writestr(entry, data)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("resources", type=Path)
    parser.add_argument("out", type=Path)
    parser.add_argument("--dex", type=Path, required=True)
    parser.add_argument("--lib", type=Path, required=True)
    parser.add_argument("--assets", type=Path, required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--version-code", type=int, required=True)
    args = parser.parse_args()
    with ZipFile(args.out, "w") as output:
        for name in RESOURCE_NAMES:
            source = (args.resources / name).read_bytes()
            if name == "AndroidManifest.xml":
                source = patch_manifest(source, args.version, args.version_code)
            write_entry(output, name, source, ZIP_DEFLATED if name.endswith(".xml") else ZIP_STORED)
        for abi in ABIS:
            name = abi+"/libtidecore.so"
            write_entry(output, "lib/"+name, (args.lib/name).read_bytes(), ZIP_DEFLATED)
        if not (args.dex/"classes.dex").is_file():
            raise ValueError("D8 did not produce classes.dex")
        for path in sorted(args.dex.glob("classes*.dex")):
            write_entry(output, path.name, path.read_bytes(), ZIP_DEFLATED)
        assets = sorted(path for path in args.assets.rglob("*") if path.is_file())
        if not assets:
            raise ValueError("No runtime assets")
        for path in assets:
            name = "assets/"+path.relative_to(args.assets).as_posix()
            write_entry(output, name, path.read_bytes(), ZIP_STORED if path.suffix == ".wav" else ZIP_DEFLATED)
    print(f"Packed {len(assets)} assets, two native ABIs and dex into {args.out}")


if __name__ == "__main__":
    main()
