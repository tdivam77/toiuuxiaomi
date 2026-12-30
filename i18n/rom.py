"""Reads one partition out of an official recovery ROM on a web server without downloading the whole file.

Usage: python -I rom.py <rom url> list
       python -I rom.py <rom url> <partition> <output.img>
"""
import bz2, concurrent.futures as cf, hashlib, http.client, lzma, struct, sys, time, urllib.request


def get(url, a, b):
    for n in range(12):
        try:
            q = urllib.request.Request(url, headers={'Range': f'bytes={a}-{b - 1}', 'User-Agent': 'Mozilla/5.0'})
            with urllib.request.urlopen(q, timeout=60) as r:
                if r.status != 206:
                    raise OSError('server ignores ranges')
                d = r.read()
            if len(d) == b - a:
                return d
        except (OSError, http.client.HTTPException) as e:
            err = e
            time.sleep(min(n + 1, 5))
    raise err


def size(url):
    q = urllib.request.Request(url, headers={'Range': 'bytes=0-0', 'User-Agent': 'Mozilla/5.0'})
    with urllib.request.urlopen(q, timeout=60) as r:
        return int(r.headers['Content-Range'].split('/')[1])


def fields(b):
    """Protobuf wire format: yields (field number, value)."""
    i = 0

    def var():
        nonlocal i
        v = s = 0
        while True:
            c = b[i]; i += 1
            v |= (c & 127) << s; s += 7
            if c < 128:
                return v
    while i < len(b):
        k = var(); w = k & 7
        if w == 0: v = var()
        elif w == 2: n = var(); v = b[i:i + n]; i += n
        elif w == 1: v = b[i:i + 8]; i += 8
        elif w == 5: v = b[i:i + 4]; i += 4
        else: raise ValueError('wire type')
        yield k >> 3, v


def payload(url):
    n = size(url)
    tail = get(url, n - 65536, n)
    e = tail.rfind(b'PK\x05\x06')
    cnt, csize, coff = struct.unpack('<H', tail[e + 10:e + 12])[0], *struct.unpack('<II', tail[e + 12:e + 20])
    l = tail.rfind(b'PK\x06\x06')
    if coff == 0xffffffff or l >= 0:
        cnt, _, csize, coff = struct.unpack('<QQQQ', tail[l + 24:l + 56])
    cd, i = get(url, coff, coff + csize), 0
    while i < len(cd):
        m, cs, us, nl, xl, cl, lo = struct.unpack('<H8xIIHHH8xI', cd[i + 10:i + 46])
        name, x = cd[i + 46:i + 46 + nl].decode(), cd[i + 46 + nl:i + 46 + nl + xl]
        if name == 'payload.bin':
            if lo == 0xffffffff or us == 0xffffffff or cs == 0xffffffff:
                j = 0
                while j < len(x):
                    t, s = struct.unpack('<HH', x[j:j + 4])
                    if t == 1:
                        q = list(struct.unpack(f'<{s // 8}Q', x[j + 4:j + 4 + s // 8 * 8]))
                        if us == 0xffffffff: q.pop(0)
                        if cs == 0xffffffff: q.pop(0)
                        if lo == 0xffffffff: lo = q.pop(0)
                    j += 4 + s
            if m:
                raise ValueError('payload.bin is compressed')
            h = get(url, lo, lo + 30)
            return lo + 30 + sum(struct.unpack('<HH', h[26:30]))
        i += 46 + nl + xl + cl
    raise ValueError('no payload.bin')


def manifest(url):
    p = payload(url)
    h = get(url, p, p + 24)
    if h[:4] != b'CrAU':
        raise ValueError('not an update payload')
    ml, sl = struct.unpack('>QI', h[12:24])
    parts = {}
    for k, v in fields(get(url, p + 24, p + 24 + ml)):
        if k == 13:
            ops, name, total, digest = [], '', 0, b''
            for a, b in fields(v):
                if a == 1: name = b.decode()
                elif a == 7:
                    for c, d in fields(b):
                        if c == 1: total = d
                        if c == 2: digest = d
                elif a == 8:
                    o = {'dst': []}
                    for c, d in fields(b):
                        if c in (1, 2, 3): o[c] = d
                        elif c == 6: q = dict(fields(d)); o['dst'].append((q.get(1, 0), q[2]))
                        elif c == 8: o['sha'] = d
                    ops.append(o)
            parts[name] = (total, digest, ops)
    return p + 24 + ml + sl, parts


def unpack(kind, d):
    if kind == 0: return d
    if kind == 1: return bz2.decompress(d)
    if kind == 8: return lzma.decompress(d)
    if kind == 14:
        from compression import zstd
        return zstd.decompress(d)
    raise ValueError(f'operation {kind}')


def main():
    url, what = sys.argv[1:3]
    base, parts = manifest(url)
    if what == 'list':
        for n, (t, _, ops) in sorted(parts.items(), key=lambda x: -x[1][0]):
            print(f'{n:20}{t / 1e6:9.0f} MB, download {sum(o.get(3, 0) for o in ops) / 1e6:7.0f} MB, kinds {sorted({o.get(1, 0) for o in ops})}')
        return
    total, digest, ops = parts[what]
    # Neighbouring operations go in one request.
    groups = [[]]
    for o in ops:
        if o.get(1, 0) in (6, 7):
            continue
        g = groups[-1]
        if g and (g[-1][2] + g[-1][3] != o[2] or o[2] + o[3] - g[0][2] > 16 << 20):
            groups.append([]); g = groups[-1]
        g.append(o)

    def work(g):
        a, b = g[0].get(2, 0), g[-1][2] + g[-1][3]
        d, out = get(url, base + a, base + b), []
        for o in g:
            c = d[o[2] - a:o[2] - a + o[3]]
            if hashlib.sha256(c).digest() != o['sha']:
                raise ValueError('damaged download')
            r, at = unpack(o.get(1, 0), c), 0
            for s, n in o['dst']:
                out.append((s * 4096, r[at:at + n * 4096])); at += n * 4096
        return out
    with open(sys.argv[3], 'wb+') as f, cf.ThreadPoolExecutor(6) as ex:
        f.truncate(total)
        for out in ex.map(work, groups):
            for at, r in out:
                f.seek(at); f.write(r)
        f.seek(0)
        ok = hashlib.file_digest(f, 'sha256').digest() == digest
    print(what, total, 'checksum', 'ok' if ok else 'BAD')
    sys.exit(not ok)


main()