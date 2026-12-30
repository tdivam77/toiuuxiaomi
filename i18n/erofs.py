"""Copies the APKs out of an Android EROFS system image (LZ4, 4 KB clusters), checking every zip.

Usage: python -I erofs.py <image> <output folder> [name part ...]
"""
import mmap, os, struct, sys, zipfile

B = 4096


def lz4(s, want):
    """Decodes one LZ4 block, stopping at the wanted length."""
    o, i, n = bytearray(), 0, len(s)
    while i < n:
        t = s[i]; i += 1
        k = t >> 4
        if k == 15:
            while True:
                c = s[i]; i += 1; k += c
                if c != 255: break
        o += s[i:i + k]; i += k
        if i >= n or len(o) >= want: break
        back = s[i] | s[i + 1] << 8; i += 2
        k = (t & 15) + 4
        if k == 19:
            while True:
                c = s[i]; i += 1; k += c
                if c != 255: break
        p = len(o) - back
        if p < 0 or not back: raise ValueError('bad LZ4 offset')
        if back >= k: o += o[p:p + k]
        else: o += (o[p:] * (k // back + 1))[:k]
        if len(o) >= want: break
    return o[:want]


class Image:
    def __init__(self, path):
        self.f = open(path, 'rb')
        self.m = mmap.mmap(self.f.fileno(), 0, access=mmap.ACCESS_READ)
        s = self.m[1024:1152]
        if s[:4] != b'\xe2\xe1\xf5\xe0':
            raise ValueError('not EROFS')
        self.root = struct.unpack('<H', s[14:16])[0]
        self.meta = struct.unpack('<I', s[40:44])[0] * B

    def inode(self, nid):
        o = self.meta + nid * 32
        fmt, xc, mode = struct.unpack('<HHH', self.m[o:o + 6])
        if fmt & 1:
            size, u = struct.unpack('<QI', self.m[o + 8:o + 20]); n = 64
        else:
            size, _, u = struct.unpack('<III', self.m[o + 8:o + 20]); n = 32
        return mode, size, u, (fmt >> 1) & 7, o + n + (12 + 4 * (xc - 1) if xc else 0)

    def read(self, nid):
        _, size, u, layout, end = self.inode(nid)
        if layout == 0:
            return self.m[u * B:u * B + size]
        if layout == 2:
            head = size // B * B
            return self.m[u * B:u * B + head] + self.m[end:end + size - head]
        if layout in (1, 3):
            return self.packed(size, layout, end)
        raise ValueError(f'layout {layout}')

    def heads(self, size, layout, end):
        """(logical start, block, is plain) for each compressed cluster."""
        base = (end + 7) // 8 * 8
        advise = struct.unpack('<H', self.m[base + 4:base + 6])[0]
        if self.m[base + 7] & 7 or advise & 6:
            raise ValueError('big clusters')
        total, base = (size + B - 1) // B, base + 8
        if layout == 1:
            base += 8
            for l in range(total):
                t, ofs, blk = struct.unpack('<HHI', self.m[base + l * 8:base + l * 8 + 8])
                if t & 3 != 2:
                    yield l * B + ofs, blk, t & 3 == 0
            return
        first = (32 - base % 32) // 4 % 8
        two = (total - first) // 16 * 16 if advise & 1 and first < total else 0
        packs, at, l = [], base, 0
        while l < total:
            if first <= l < first + two:
                packs.append((at, 16, 32, 14)); at += 32; l += 16
            else:
                packs.append((at, 2, 8, 16)); at += 8; l += 2
        l = 0
        for at, cnt, n, bits in packs:
            v = int.from_bytes(self.m[at:at + n - 4], 'little')
            blk = struct.unpack('<I', self.m[at + n - 4:at + n])[0]
            e = [(v >> bits * i) & 0x3fff for i in range(cnt)]
            for i in range(cnt):
                if e[i] >> 12 != 2 and l + i < total:
                    k, nb = i, 1
                    while k > 0:
                        k -= 1
                        if e[k] >> 12 == 2: k -= e[k] & 4095
                        if k >= 0: nb += 1
                    yield (l + i) * B + (e[i] & 4095), blk + nb, e[i] >> 12 == 0
            l += cnt

    def packed(self, size, layout, end):
        h, out = list(self.heads(size, layout, end)), bytearray(size)
        for i, (la, blk, plain) in enumerate(h):
            n = (h[i + 1][0] if i + 1 < len(h) else size) - la
            if n <= 0:
                continue
            c = self.m[blk * B:blk * B + B]
            if plain:
                out[la:la + n] = c[:n]
                continue
            c = c.lstrip(b'\0')
            d = lz4(c, n)
            if len(d) != n:
                raise ValueError(f'damaged cluster at {la}')
            out[la:la + n] = d
        return bytes(out)

    def walk(self, nid, path=''):
        d = self.read(nid)
        for b in range(0, len(d), B):
            p = d[b:b + B]
            cnt = struct.unpack('<H', p[8:10])[0] // 12
            ents = [struct.unpack('<QHB', p[i * 12:i * 12 + 11]) for i in range(cnt)]
            for i, (n, o, t) in enumerate(ents):
                name = p[o:ents[i + 1][1] if i + 1 < cnt else len(p)].split(b'\0')[0].decode()
                if name in ('.', '..'):
                    continue
                if t == 2:
                    yield from self.walk(n, f'{path}/{name}')
                elif t == 1:
                    yield f'{path}/{name}', n


def main():
    img, dst, *want = sys.argv[1:]
    im, ok, bad = Image(img), 0, []
    os.makedirs(dst, exist_ok=True)
    for path, nid in im.walk(im.root):
        if not path.endswith('.apk') or want and not any(w in path for w in want):
            continue
        out = os.path.join(dst, os.path.basename(path))
        try:
            with open(out, 'wb') as f:
                f.write(im.read(nid))
            with zipfile.ZipFile(out) as z:
                names = [n for n in z.namelist() if n in ('resources.arsc', 'AndroidManifest.xml')]
                for n in names:
                    z.read(n)
            ok += 1
        except Exception as e:
            bad.append(f'{path}: {e}')
    print(os.path.basename(img), 'apks', ok, 'bad', len(bad), bad[:5])


main()