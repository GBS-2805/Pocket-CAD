#!/usr/bin/env python3
"""Verify that the minified release test APK only references app APIs that survive R8.

Usage:
  python3 tools/verify_release_test_refs.py \
    --app app/build/outputs/apk/release/app-release.apk \
    --test app/build/outputs/apk/androidTest/release/app-release-androidTest.apk \
    --mapping app/build/outputs/mapping/release/mapping.txt

The release test APK is built with -Pformia.testBuildType=release. Its direct references
to app classes/methods/fields must exist in the release APK. A missing reference means
a keep rule in app/proguard-rules-instrumentation.pro is missing or stale.
"""
import argparse
import re
import struct
import sys
from pathlib import Path
from zipfile import ZipFile

# Packages shared between the test APK and the minified app that need keep rules.
SCOPE_PREFIXES = (
    "Lcom/example/",
    "Lkotlin/",
    "Lkotlinx/",
    "Ljavax/inject/",
    "Lcom/google/common/util/concurrent/",
    "Landroidx/tracing/",
    "Landroidx/compose/runtime/",
    "Landroidx/compose/ui/",
    "Landroidx/activity/",
    "Landroidx/lifecycle/",
    "Landroidx/core/",
    "Landroidx/collection/",
    "Landroidx/concurrent/",
    "Landroidx/arch/",
    "Landroidx/savedstate/",
)


def in_scope(descriptor: str) -> bool:
    return descriptor.startswith(SCOPE_PREFIXES)


def read_uleb128(data: bytes, pos: int):
    result = 0
    shift = 0
    while True:
        byte = data[pos]
        pos += 1
        result |= (byte & 0x7F) << shift
        if not (byte & 0x80):
            return result, pos
        shift += 7
        if shift > 35:
            raise ValueError("bad uleb128")


class DexFile:
    def __init__(self, data: bytes, label: str):
        self.data = data
        self.label = label
        if data[:4] != b"dex\n":
            raise ValueError(f"{label}: not a dex file")
        self.strings = self._read_strings()
        self.types = self._read_types()
        self.protos = self._read_protos()
        self.fields = self._read_fields()
        self.methods = self._read_methods()
        self.defined_classes = set()
        self.defined_methods = set()
        self.defined_fields = set()
        self.hierarchy = {}
        self._read_class_defs()

    def _read_strings(self):
        size, off = struct.unpack_from("<II", self.data, 56)
        strings = []
        for i in range(size):
            str_data_off = struct.unpack_from("<I", self.data, off + i * 4)[0]
            pos = str_data_off
            _, pos = read_uleb128(self.data, pos)
            end = self.data.index(b"\x00", pos)
            strings.append(self.data[pos:end].decode("utf-8", "replace"))
        return strings

    def _read_types(self):
        size, off = struct.unpack_from("<II", self.data, 64)
        return [
            self.strings[struct.unpack_from("<I", self.data, off + i * 4)[0]]
            for i in range(size)
        ]

    def _read_type_list(self, type_list_off):
        if type_list_off == 0:
            return []
        size = struct.unpack_from("<I", self.data, type_list_off)[0]
        return [
            self.types[struct.unpack_from("<H", self.data, type_list_off + 4 + i * 2)[0]]
            for i in range(size)
        ]

    def _read_protos(self):
        size, off = struct.unpack_from("<II", self.data, 72)
        protos = []
        for i in range(size):
            _, return_type_idx, params_off = struct.unpack_from("<III", self.data, off + i * 12)
            params = "".join(self._read_type_list(params_off))
            protos.append(f"({params}){self.types[return_type_idx]}")
        return protos

    def _read_fields(self):
        size, off = struct.unpack_from("<II", self.data, 80)
        fields = []
        for i in range(size):
            class_idx, type_idx, name_idx = struct.unpack_from("<HHI", self.data, off + i * 8)
            fields.append((self.types[class_idx], self.strings[name_idx], self.types[type_idx]))
        return fields

    def _read_methods(self):
        size, off = struct.unpack_from("<II", self.data, 88)
        methods = []
        for i in range(size):
            class_idx, proto_idx, name_idx = struct.unpack_from("<HHI", self.data, off + i * 8)
            methods.append((self.types[class_idx], self.strings[name_idx], self.protos[proto_idx]))
        return methods

    def _read_class_defs(self):
        size, off = struct.unpack_from("<II", self.data, 96)
        for i in range(size):
            (
                class_idx,
                _access,
                super_idx,
                interfaces_off,
                _source_idx,
                _annotations_off,
                class_data_off,
                _static_values_off,
            ) = struct.unpack_from("<8I", self.data, off + i * 32)
            descriptor = self.types[class_idx]
            self.defined_classes.add(descriptor)
            superclass = self.types[super_idx] if super_idx != 0xFFFFFFFF else None
            self.hierarchy[descriptor] = (superclass, self._read_type_list(interfaces_off))
            if class_data_off:
                self._read_class_data(class_data_off)

    def _read_class_data(self, off):
        pos = off
        static_fields_size, pos = read_uleb128(self.data, pos)
        instance_fields_size, pos = read_uleb128(self.data, pos)
        direct_methods_size, pos = read_uleb128(self.data, pos)
        virtual_methods_size, pos = read_uleb128(self.data, pos)

        def read_fields(count, start_pos):
            index = 0
            for _ in range(count):
                diff, start_pos = read_uleb128(self.data, start_pos)
                _, start_pos = read_uleb128(self.data, start_pos)
                index += diff
                self.defined_fields.add(self.fields[index])
            return start_pos

        # Static and instance field lists each restart their index diff at zero.
        pos = read_fields(static_fields_size, pos)
        pos = read_fields(instance_fields_size, pos)

        def read_methods(count, start_pos):
            index = 0
            for _ in range(count):
                diff, start_pos = read_uleb128(self.data, start_pos)
                _, start_pos = read_uleb128(self.data, start_pos)
                _, start_pos = read_uleb128(self.data, start_pos)
                index += diff
                self.defined_methods.add(self.methods[index])
            return start_pos

        # Direct and virtual method lists each restart their index diff at zero.
        pos = read_methods(direct_methods_size, pos)
        read_methods(virtual_methods_size, pos)


def load_apk_dex(path: Path):
    dex_files = []
    with ZipFile(path) as archive:
        names = sorted(n for n in archive.namelist() if re.fullmatch(r"classes\d*\.dex", n))
        if not names:
            raise ValueError(f"{path}: no classes*.dex entries")
        for name in names:
            dex_files.append(DexFile(archive.read(name), f"{path.name}:{name}"))
    return dex_files


def merge_dex(apk_path: Path):
    defined_classes = set()
    defined_methods = set()
    defined_fields = set()
    referenced_types = set()
    referenced_methods = set()
    referenced_fields = set()
    hierarchy = {}
    for dex in load_apk_dex(apk_path):
        defined_classes.update(dex.defined_classes)
        defined_methods.update(dex.defined_methods)
        defined_fields.update(dex.defined_fields)
        referenced_types.update(dex.types)
        referenced_methods.update(dex.methods)
        referenced_fields.update(dex.fields)
        hierarchy.update(dex.hierarchy)
    return {
        "classes": defined_classes,
        "methods": defined_methods,
        "fields": defined_fields,
        "types": referenced_types,
        "method_refs": referenced_methods,
        "field_refs": referenced_fields,
        "hierarchy": hierarchy,
    }


def type_chain(hierarchy, descriptor):
    """Returns the class, superclasses, and interfaces in resolution order."""
    chain = []
    seen = set()
    stack = [descriptor]
    while stack:
        current = stack.pop()
        if not current or current in seen:
            continue
        seen.add(current)
        chain.append(current)
        superclass, interfaces = hierarchy.get(current, (None, []))
        for interface in reversed(interfaces):
            stack.append(interface)
        if superclass:
            stack.append(superclass)
    return chain


def method_present(app, cls, name, proto):
    chain = type_chain(app["hierarchy"], cls)
    for owner in chain:
        if (owner, name, proto) in app["methods"]:
            return True
    # App-owned APIs must survive as direct definitions. For shared library
    # interfaces, R8 can move Kotlin default bodies to DefaultImpls or generate
    # access$...$jd dispatch helpers, and method resolution still finds them.
    if cls.startswith("Lcom/example/"):
        return False
    for owner in chain:
        if not owner.endswith(";"):
            continue
        default_impls = owner[:-1] + "$DefaultImpls;"
        if (default_impls, name, "(" + owner + proto[1:]) in app["methods"]:
            return True
        accessor = "access$" + name + "$jd"
        if (owner, accessor, "(" + owner + proto[1:]) in app["methods"]:
            return True
    return False


def field_present(app, cls, name, type_desc):
    chain = type_chain(app["hierarchy"], cls)
    return any((owner, name, type_desc) in app["fields"] for owner in chain)


def parse_mapping(path: Path):
    reverse_classes = {}
    if not path or not path.is_file():
        return reverse_classes
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        if not line or line.startswith(" ") or line.startswith("#"):
            continue
        match = re.match(r"^(\S+) -> (\S+):$", line)
        if match:
            original, obfuscated = match.groups()
            reverse_classes["L" + obfuscated.replace(".", "/") + ";"] = original
    return reverse_classes


def describe_class(descriptor: str, reverse_classes):
    original = reverse_classes.get(descriptor)
    return f"{descriptor} (original {original})" if original else descriptor


def verify(app_path: Path, test_path: Path, mapping_path=None):
    app = merge_dex(app_path)
    test = merge_dex(test_path)
    reverse_classes = parse_mapping(mapping_path)

    missing_classes = []
    missing_methods = []
    missing_fields = []

    for descriptor in sorted(test["types"]):
        if not in_scope(descriptor) or descriptor in test["classes"]:
            continue
        if descriptor not in app["classes"]:
            missing_classes.append(descriptor)

    for cls, name, proto in sorted(test["method_refs"]):
        if not in_scope(cls) or cls in test["classes"]:
            continue
        if not method_present(app, cls, name, proto):
            missing_methods.append((cls, name, proto))

    for cls, name, type_desc in sorted(test["field_refs"]):
        if not in_scope(cls) or cls in test["classes"]:
            continue
        if not field_present(app, cls, name, type_desc):
            missing_fields.append((cls, name, type_desc))

    checked_classes = sum(
        1 for d in test["types"] if in_scope(d) and d not in test["classes"]
    )
    checked_methods = sum(
        1 for cls, _, _ in test["method_refs"] if in_scope(cls) and cls not in test["classes"]
    )
    checked_fields = sum(
        1 for cls, _, _ in test["field_refs"] if in_scope(cls) and cls not in test["classes"]
    )

    print(
        f"Release test reference check: test APK has {checked_classes} external in-scope classes, "
        f"{checked_methods} methods, {checked_fields} fields."
    )
    for descriptor in missing_classes:
        print(
            f"::error::Missing app class referenced by release test APK: "
            f"{describe_class(descriptor, reverse_classes)}",
            file=sys.stderr,
        )
    for cls, name, proto in missing_methods:
        print(
            f"::error::Missing app method referenced by release test APK: "
            f"{describe_class(cls, reverse_classes)}->{name}{proto}",
            file=sys.stderr,
        )
    for cls, name, type_desc in missing_fields:
        print(
            f"::error::Missing app field referenced by release test APK: "
            f"{describe_class(cls, reverse_classes)}->{name}:{type_desc}",
            file=sys.stderr,
        )

    total_missing = len(missing_classes) + len(missing_methods) + len(missing_fields)
    if total_missing:
        print(
            f"FAILED: {total_missing} missing reference(s). Add keep rules to "
            "app/proguard-rules-instrumentation.pro.",
            file=sys.stderr,
        )
        return 1
    print("PASS: every in-scope release test reference exists in the minified release APK.")
    return 0


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--app", required=True, type=Path)
    parser.add_argument("--test", required=True, type=Path)
    parser.add_argument("--mapping", type=Path, default=None)
    args = parser.parse_args()
    for path in (args.app, args.test):
        if not path.is_file():
            print(f"::error::Missing APK: {path}", file=sys.stderr)
            return 2
    return verify(args.app, args.test, args.mapping)


if __name__ == "__main__":
    sys.exit(main())
