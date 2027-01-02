"""Check ReflectionProfile method/field targets against the dex files of an APK.

extract_spotify_profile.py rediscovers selected obfuscated names; this checks that every pinned
descriptor is defined in the APK.

Usage: python check_profile_targets.py spotify-base.apk path/to/Profile_x.java
Exit code 1 when any target is missing.
"""
import re, struct, sys, zipfile

def uleb(b, o):
    r = s = 0
    while True:
        x = b[o]; o += 1
        r |= (x & 0x7f) << s
        if not x & 0x80: return r, o
        s += 7

def members(dex):
    u32 = lambda o: struct.unpack_from('<I', dex, o)[0]
    u16 = lambda o: struct.unpack_from('<H', dex, o)[0]
    def string(i):
        o = u32(u32(0x3c) + 4 * i)
        _, o = uleb(dex, o)
        return dex[o:dex.index(b'\0', o)].decode('utf-8', 'replace')
    typ = lambda i: string(u32(u32(0x44) + 4 * i))
    def proto(i):
        o = u32(0x4c) + 12 * i
        ret, params = typ(u32(o + 4)), u32(o + 8)
        args = ''.join(typ(u16(params + 4 + 2 * k)) for k in range(u32(params))) if params else ''
        return '(%s)%s' % (args, ret)
    out = {}
    for c in range(u32(0x60)):
        o = u32(0x64) + 32 * c
        name, data = typ(u32(o)), u32(o + 24)
        methods, fields = set(), {}
        if data:
            p = data; counts = []
            for _ in range(4):
                v, p = uleb(dex, p); counts.append(v)
            for n in counts[:2]:
                idx = 0
                for _ in range(n):
                    d, p = uleb(dex, p); _, p = uleb(dex, p); idx += d
                    f = u32(0x54) + 8 * idx
                    fields[string(u32(f + 4))] = typ(u16(f + 2))
            for n in counts[2:]:
                idx = 0
                for _ in range(n):
                    d, p = uleb(dex, p); _, p = uleb(dex, p); _, p = uleb(dex, p); idx += d
                    m = u32(0x5c) + 8 * idx
                    methods.add(string(u32(m + 4)) + proto(u16(m + 2)))
        out[name] = (methods, fields)
    return out

PRIMITIVES = {'boolean': 'Z', 'byte': 'B', 'int': 'I', 'long': 'J', 'float': 'F', 'double': 'D'}
apk, profile = sys.argv[1], open(sys.argv[2], encoding='utf-8').read()
classes = {}
with zipfile.ZipFile(apk) as z:
    for n in z.namelist():
        if re.fullmatch(r'classes\d*\.dex', n):
            classes.update(members(z.read(n)))
ok = bad = 0
for key, desc in re.findall(r'putMethod\(m,\s*"([^"]+)",\s*"([^"]+)"\)', profile):
    cls, member = desc.split('->')
    found = member in classes.get(cls, (set(), {}))[0]
    ok += found; bad += not found
    if not found: print('MISSING method', key, desc)
for key, cls, name, ftype in re.findall(r'putField\(f,\s*"([^"]+)",\s*"([^"]+)",\s*"([^"]+)",\s*"([^"]+)"', profile):
    got = classes.get('L%s;' % cls.replace('.', '/'), (set(), {}))[1].get(name)
    found = got == PRIMITIVES.get(ftype, 'L%s;' % ftype.replace('.', '/'))
    ok += found; bad += not found
    if not found: print('MISSING field', key, cls, name, got)
print('%d found, %d missing, %d classes' % (ok, bad, len(classes)))
sys.exit(1 if bad or not ok else 0)
