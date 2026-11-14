#!/usr/bin/env python3
"""Inspect YSM jars for screen classes.

YSM obfuscates its class names and they change between builds. This tool helps
find the model selection screen and verify that a candidate can be constructed
the way YSM Quick Menu does it (public no-arg constructor).

Usage:
    # list all direct subclasses of net/minecraft/client/gui/screens/Screen
    python tools/find_ysm_screens.py path/to/ysm-xxx.jar

    # verify one candidate (internal name with '/')
    python tools/find_ysm_screens.py path/to/ysm-xxx.jar --check com/elfmcys/yesstevemodel/O0o0oOO0OOO0O0OooOooOo0o

The model selection GUI is usually the largest screen class (about 33 KB of
bytecode); the config sub-screen is much smaller.
"""

import struct
import sys
import zipfile

SCREEN = "net/minecraft/client/gui/screens/Screen"
ACC_PUBLIC = 0x0001


def u2(buf, off):
    return struct.unpack_from(">H", buf, off)[0]


def u4(buf, off):
    return struct.unpack_from(">I", buf, off)[0]


class ClassInfo:
    def __init__(self, name, super_name, access, has_public_noarg_ctor):
        self.name = name
        self.super_name = super_name
        self.access = access
        self.has_public_noarg_ctor = has_public_noarg_ctor

    @property
    def is_public(self):
        return bool(self.access & ACC_PUBLIC)


def parse_class(data):
    if data[:4] != b"\xca\xfe\xba\xbe":
        raise ValueError("not a class file")

    off = 8
    cp_count = u2(data, off)
    off += 2
    cp = [None] * cp_count
    i = 1
    while i < cp_count:
        tag = data[off]
        off += 1
        if tag == 1:  # Utf8
            ln = u2(data, off)
            off += 2
            cp[i] = ("utf8", data[off:off + ln].decode("utf-8", "replace"))
            off += ln
        elif tag in (3, 4):  # Integer, Float
            off += 4
        elif tag in (5, 6):  # Long, Double occupy two constant-pool slots
            off += 8
            i += 1
        elif tag in (7, 8, 16, 19, 20):  # Class, String, MethodType, Module, Package
            cp[i] = ("ref", u2(data, off))
            off += 2
        elif tag in (9, 10, 11, 12, 17, 18):  # refs, NameAndType, Dynamic
            off += 4
        elif tag == 15:  # MethodHandle
            off += 3
        else:
            raise ValueError("unknown constant pool tag %d" % tag)
        i += 1

    def class_name(idx):
        if not idx:
            return None
        entry = cp[idx]
        if entry and entry[0] == "ref":
            utf8 = cp[entry[1]]
            if utf8 and utf8[0] == "utf8":
                return utf8[1]
        return None

    def utf8(idx):
        entry = cp[idx]
        return entry[1] if entry and entry[0] == "utf8" else None

    access = u2(data, off)
    this_name = class_name(u2(data, off + 2))
    super_name = class_name(u2(data, off + 4))
    off += 6

    # interfaces
    iface_count = u2(data, off)
    off += 2 + iface_count * 2

    def skip_attributes(pos):
        count = u2(data, pos)
        pos += 2
        for _ in range(count):
            pos += 2
            length = u4(data, pos)
            pos += 4 + length
        return pos

    # fields
    field_count = u2(data, off)
    off += 2
    for _ in range(field_count):
        off += 6
        off = skip_attributes(off)

    # methods
    public_noarg_ctor = False
    method_count = u2(data, off)
    off += 2
    for _ in range(method_count):
        m_access = u2(data, off)
        m_name = utf8(u2(data, off + 2))
        m_desc = utf8(u2(data, off + 4))
        if m_name == "<init>" and m_desc == "()V" and (m_access & ACC_PUBLIC):
            public_noarg_ctor = True
        off += 6
        off = skip_attributes(off)

    return ClassInfo(this_name, super_name, access, public_noarg_ctor)


def main():
    args = sys.argv[1:]
    if not args:
        print(__doc__)
        return 1
    jar = args[0]
    check = None
    if "--check" in args:
        check = args[args.index("--check") + 1]

    if check:
        with zipfile.ZipFile(jar) as z:
            entry = check + ".class"
            if entry not in z.namelist():
                print("NOT FOUND: " + entry)
                return 2
            info = parse_class(z.read(entry))
        print("class       : " + str(info.name))
        print("super       : " + str(info.super_name))
        print("is Screen   : " + str(info.super_name == SCREEN))
        print("public class: " + str(info.is_public))
        print("public ()V  : " + str(info.has_public_noarg_ctor))
        ok = (info.super_name == SCREEN and info.is_public and info.has_public_noarg_ctor)
        print("USABLE      : " + str(ok))
        return 0 if ok else 3

    hits = []
    with zipfile.ZipFile(jar) as z:
        for name in z.namelist():
            if not name.endswith(".class"):
                continue
            try:
                info = parse_class(z.read(name))
            except ValueError:
                continue
            if info.super_name == SCREEN:
                hits.append((info.name, z.getinfo(name).file_size, info.has_public_noarg_ctor))
    for name, size, ctor in sorted(hits):
        print("%-70s %6d bytes  ctor()V=%s" % (name, size, ctor))
    print("\n%d direct Screen subclasses" % len(hits))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
