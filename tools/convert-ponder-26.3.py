"""Converts Ponder schematics from the 26.2 block state format ({Name, Properties}) to the 26.3 one ({id, properties}).

In the old format a scene loads empty, with nothing in the log. Block states stored by block
entities (a water wheel's Material, a pipe's Bracket) moved too; those only log a warning and fall
back to a default. Every other byte of the NBT, types and order included, is kept. Idempotent.

Usage: python tools/convert-ponder-26.3.py 5023 src/main/resources/assets/create_connected/ponder/*.nbt
"""
import gzip
import struct
import sys


class R:
    def __init__(self, data):
        self.d = data
        self.p = 0

    def u(self, fmt):
        n = struct.calcsize(fmt)
        v = struct.unpack_from(fmt, self.d, self.p)[0]
        self.p += n
        return v

    def string(self):
        n = self.u('>H')
        s = self.d[self.p:self.p + n].decode('utf-8')
        self.p += n
        return s

    def payload(self, t):
        if t == 1:
            return self.u('>b')
        if t == 2:
            return self.u('>h')
        if t == 3:
            return self.u('>i')
        if t == 4:
            return self.u('>q')
        if t == 5:
            return self.u('>f')
        if t == 6:
            return self.u('>d')
        if t == 7:
            n = self.u('>i')
            v = self.d[self.p:self.p + n]
            self.p += n
            return v
        if t == 8:
            return self.string()
        if t == 9:
            it = self.u('>b')
            n = self.u('>i')
            return (it, [self.payload(it) for _ in range(n)])
        if t == 10:
            out = []
            while True:
                tt = self.u('>b')
                if tt == 0:
                    return out
                k = self.string()
                out.append((k, (tt, self.payload(tt))))
        if t == 11:
            n = self.u('>i')
            return [self.u('>i') for _ in range(n)]
        if t == 12:
            n = self.u('>i')
            return [self.u('>q') for _ in range(n)]
        raise ValueError(f'tag {t}')


def w_string(s):
    b = s.encode('utf-8')
    return struct.pack('>H', len(b)) + b


def w_payload(t, v):
    if t == 1:
        return struct.pack('>b', v)
    if t == 2:
        return struct.pack('>h', v)
    if t == 3:
        return struct.pack('>i', v)
    if t == 4:
        return struct.pack('>q', v)
    if t == 5:
        return struct.pack('>f', v)
    if t == 6:
        return struct.pack('>d', v)
    if t == 7:
        return struct.pack('>i', len(v)) + bytes(v)
    if t == 8:
        return w_string(v)
    if t == 9:
        it, items = v
        return struct.pack('>b', it) + struct.pack('>i', len(items)) + b''.join(w_payload(it, x) for x in items)
    if t == 10:
        out = b''
        for k, (tt, vv) in v:
            out += struct.pack('>b', tt) + w_string(k) + w_payload(tt, vv)
        return out + b'\x00'
    if t == 11:
        return struct.pack('>i', len(v)) + b''.join(struct.pack('>i', x) for x in v)
    if t == 12:
        return struct.pack('>i', len(v)) + b''.join(struct.pack('>q', x) for x in v)
    raise ValueError(f'tag {t}')


RENAMES = {'Name': 'id', 'Properties': 'properties'}
# Block entity fields holding a block state, as in Create Fly's V1_21_8 data fixer schema.
STATE_FIELDS = ('Material', 'Bracket')


def rename_state(state):
    return [(RENAMES.get(k, k), v) for k, v in state], sum(k in RENAMES for k, _ in state)


def rename_nested(t, v):
    """Renames the block states inside a block entity's NBT; returns (value, keys renamed)."""
    changed = 0
    if t == 10:
        out = []
        for k, (tt, vv) in v:
            if k in STATE_FIELDS and tt == 10:
                vv, n = rename_state(vv)
            else:
                vv, n = rename_nested(tt, vv)
            changed += n
            out.append((k, (tt, vv)))
        return out, changed
    if t == 9:
        it, items = v
        done = [rename_nested(it, x) for x in items]
        return (it, [x for x, _ in done]), sum(n for _, n in done)
    return v, 0


def convert(path, data_version):
    raw = open(path, 'rb').read()
    gz = raw[:2] == b'\x1f\x8b'
    data = gzip.decompress(raw) if gz else raw
    r = R(data)
    root_t = r.u('>b')
    root_name = r.string()
    root = r.payload(root_t)
    changed = 0
    new_root = []
    for k, (tt, vv) in root:
        if k == 'palette':
            it, entries = vv
            assert it == 10, 'palette is not a list of compounds'
            new_entries = []
            for entry in entries:
                new_entry = []
                for ek, (et, ev) in entry:
                    nk = RENAMES.get(ek, ek)
                    if nk != ek:
                        changed += 1
                    new_entry.append((nk, (et, ev)))
                new_entries.append(new_entry)
            vv = (it, new_entries)
        elif k == 'blocks':
            vv, n = rename_nested(tt, vv)
            changed += n
        elif k == 'DataVersion':
            vv = data_version
        new_root.append((k, (tt, vv)))
    out = struct.pack('>b', root_t) + w_string(root_name) + w_payload(root_t, new_root)
    open(path, 'wb').write(gzip.compress(out, mtime=0) if gz else out)
    return changed


if __name__ == '__main__':
    dv = int(sys.argv[1])
    for f in sys.argv[2:]:
        print(f, 'keys renamed:', convert(f, dv))
