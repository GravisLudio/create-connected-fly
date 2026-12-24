#!/usr/bin/env python3
"""Will this mod jar link against an older (or newer) Create Fly jar?

Reads every class in MOD_JAR, collects each reference into Create Fly's packages (classes, fields,
methods, with their exact descriptors -- what the JVM resolves at run time), and checks that each
one resolves in CREATE_FLY_JAR, walking superclasses and interfaces the way the JVM does. Members
inherited from Minecraft or the JDK cannot be seen from here and are reported as "unverified",
not as missing.

A reference that does not resolve is only a crash if the code holding it runs: the report names
the class that holds it, so each one can be judged (e.g. a method only the newer Create Fly calls).

Usage: python tools/check-binary-compat.py MOD_JAR CREATE_FLY_JAR [--prefix com/zurrtum/]
No third-party dependencies.
"""
import struct
import sys
import zipfile

PREFIX = "com/zurrtum/"


class ClassInfo:
    def __init__(self, name, super_name, interfaces, fields, methods, refs):
        self.name = name
        self.super_name = super_name
        self.interfaces = interfaces
        self.fields = fields      # set of (name, desc)
        self.methods = methods    # set of (name, desc)
        self.refs = refs          # list of (kind, owner, name, desc, where)


def parse_class(data):
    if data[:4] != b"\xca\xfe\xba\xbe":
        raise ValueError("not a class file")
    pos = 8
    count = struct.unpack_from(">H", data, pos)[0]
    pos += 2
    cp = [None] * count
    i = 1
    while i < count:
        tag = data[pos]
        pos += 1
        if tag == 1:
            length = struct.unpack_from(">H", data, pos)[0]
            pos += 2
            cp[i] = ("utf8", data[pos:pos + length].decode("utf-8", "replace"))
            pos += length
        elif tag in (3, 4):
            pos += 4
        elif tag in (5, 6):
            pos += 8
            i += 1
        elif tag == 7:
            cp[i] = ("class", struct.unpack_from(">H", data, pos)[0])
            pos += 2
        elif tag in (8, 16, 19, 20):
            pos += 2
        elif tag in (9, 10, 11):
            cp[i] = ({9: "field", 10: "method", 11: "imethod"}[tag],) + struct.unpack_from(">HH", data, pos)
            pos += 4
        elif tag == 12:
            cp[i] = ("nat",) + struct.unpack_from(">HH", data, pos)
            pos += 4
        elif tag == 15:
            pos += 3
        elif tag in (17, 18):
            pos += 4
        else:
            raise ValueError(f"unknown constant tag {tag}")
        i += 1

    def utf(idx):
        return cp[idx][1]

    def cls(idx):
        return utf(cp[idx][1])

    pos += 2  # access
    this_name = cls(struct.unpack_from(">H", data, pos)[0])
    super_idx = struct.unpack_from(">H", data, pos + 2)[0]
    super_name = cls(super_idx) if super_idx else None
    pos += 4
    n_if = struct.unpack_from(">H", data, pos)[0]
    pos += 2
    interfaces = [cls(struct.unpack_from(">H", data, pos + 2 * k)[0]) for k in range(n_if)]
    pos += 2 * n_if

    def members(pos):
        n = struct.unpack_from(">H", data, pos)[0]
        pos += 2
        out = set()
        for _ in range(n):
            _, name_idx, desc_idx, n_attr = struct.unpack_from(">HHHH", data, pos)
            pos += 8
            for _ in range(n_attr):
                length = struct.unpack_from(">I", data, pos + 2)[0]
                pos += 6 + length
            out.add((utf(name_idx), utf(desc_idx)))
        return out, pos

    fields, pos = members(pos)
    methods, pos = members(pos)

    refs = []
    for entry in cp:
        if entry and entry[0] in ("field", "method", "imethod"):
            owner = cls(entry[1])
            nat = cp[entry[2]]
            refs.append((entry[0], owner, utf(nat[1]), utf(nat[2]), this_name))
        elif entry and entry[0] == "class":
            name = utf(entry[1])
            refs.append(("class", name.lstrip("["), "", "", this_name))
    return ClassInfo(this_name, super_name, interfaces, fields, methods, refs)


def load_jar(path, only_prefix=None):
    classes = {}
    with zipfile.ZipFile(path) as z:
        for entry in z.namelist():
            if not entry.endswith(".class") or entry.startswith("META-INF/"):
                continue
            if only_prefix and not entry.startswith(only_prefix):
                continue
            try:
                info = parse_class(z.read(entry))
            except Exception as e:  # noqa: BLE001 -- report and go on
                print(f"  (could not parse {entry}: {e})")
                continue
            classes[info.name] = info
    return classes


def resolve(classes, owner, kind, name, desc, seen=None):
    """True if found, None if the chain leaves the jar (cannot tell), False if missing."""
    seen = seen or set()
    if owner in seen:
        return False
    seen.add(owner)
    info = classes.get(owner)
    if info is None:
        return None
    members = info.fields if kind == "field" else info.methods
    if (name, desc) in members:
        return True
    unknown = False
    for parent in ([info.super_name] if info.super_name else []) + info.interfaces:
        r = resolve(classes, parent, kind, name, desc, seen)
        if r:
            return True
        if r is None:
            unknown = True
    return None if unknown else False


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2
    mod_jar, fly_jar = argv[1], argv[2]
    prefix = argv[argv.index("--prefix") + 1] if "--prefix" in argv else PREFIX
    mod = load_jar(mod_jar)
    fly = load_jar(fly_jar, only_prefix=prefix)
    # The JVM resolves a member through the class named in the reference, and javac names the class
    # it was accessed through -- often the mod's own subclass (this.dropItem, an inherited call). So
    # resolution runs over the mod and Create Fly together, starting from the mod's own classes too.
    merged = {}
    # --also JAR (repeatable): more classes to resolve through, e.g. Minecraft's merged jar, so
    # members inherited from vanilla are checked instead of reported as unverified.
    for k, arg in enumerate(argv):
        if arg == "--also":
            merged.update(load_jar(argv[k + 1]))
    merged.update(fly)
    merged.update(mod)
    # java/lang/Object ends every chain: no fields, and these methods.
    merged.setdefault("java/lang/Object", ClassInfo("java/lang/Object", None, [], set(), {
        ("<init>", "()V"), ("toString", "()Ljava/lang/String;"), ("hashCode", "()I"),
        ("equals", "(Ljava/lang/Object;)Z"), ("getClass", "()Ljava/lang/Class;"),
        ("clone", "()Ljava/lang/Object;"), ("notify", "()V"), ("notifyAll", "()V"),
        ("wait", "()V"), ("wait", "(J)V"), ("wait", "(JI)V"), ("finalize", "()V")}, []))
    missing, unverified, checked = [], set(), 0
    for info in mod.values():
        for kind, owner, name, desc, where in info.refs:
            if owner.startswith("L") and owner.endswith(";"):
                owner = owner[1:-1]
            if kind == "class":
                if owner.startswith(prefix) and owner not in merged:
                    checked += 1
                    missing.append(f"class   {owner}   <- {where}")
                continue
            if not owner.startswith(prefix) and owner not in mod:
                continue
            checked += 1
            r = resolve(merged, owner, "field" if kind == "field" else "method", name, desc)
            if r is False:
                missing.append(f"{kind:7} {owner}.{name}{desc}   <- {where}")
            elif r is None:
                unverified.add(f"{owner}.{name}{desc}")
    print(f"{mod_jar}\n  against {fly_jar}\n  {checked} references into {prefix}, "
          f"{len(set(missing))} unresolved, {len(unverified)} unverified (inherited from outside the jar)")
    for line in sorted(set(missing)):
        print("  MISSING " + line)
    return 1 if missing else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
