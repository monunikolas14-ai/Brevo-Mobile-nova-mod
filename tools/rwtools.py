"""
ENDLESS mod pipeline: RenderWare DFF analysis, TXD decode/re-encode, IMG (VER2) archive editing.

Textures are written as PC (D3D9 platform) TXDs with UNCOMPRESSED 32-bit textures (8888 + mipmaps).
Uncompressed textures need no GPU texture-compression support, so they show on every phone
(DXT-compressed PC textures are what turn white on Mali / many Adreno GPUs).
"""
import struct, io, os, re
import numpy as np
from PIL import Image

RW_VERSION = 0x1803FFFF  # GTA San Andreas

# ------------------------------------------------------------------ chunks
def chunks(data, off=0, end=None):
    end = len(data) if end is None else end
    while off + 12 <= end:
        t, size, ver = struct.unpack_from('<III', data, off)
        if size > end - off - 12:
            break
        yield t, off + 12, size, ver
        off += 12 + size

def child(data, off, size, ctype):
    for t, o, s, v in chunks(data, off, off + size):
        if t == ctype:
            return o, s
    return None

# ------------------------------------------------------------------ DFF analysis
def dff_info(data):
    """triangles, vertices, texture names, frame names, geometry count"""
    info = {'tris': 0, 'verts': 0, 'textures': set(), 'frames': [], 'geoms': 0, 'ok': False}
    clump = None
    for t, o, s, v in chunks(data):
        if t == 0x10:
            clump = (o, s); break
    if not clump:
        return info
    info['ok'] = True

    def walk(o, s, depth=0):
        for t, co, cs, v in chunks(data, o, o + s):
            if t == 0x0F:  # geometry
                st = child(data, co, cs, 0x01)
                if st:
                    flags, ntex, native, ntris, nverts, nmorph = struct.unpack_from('<HBBIII', data, st[0])
                    info['tris'] += ntris; info['verts'] += nverts; info['geoms'] += 1
                walk(co, cs, depth + 1)
            elif t == 0x06:  # texture
                strings = [ (so, ss) for tt, so, ss, vv in chunks(data, co, co + cs) if tt == 0x02 ]
                if strings:
                    so, ss = strings[0]
                    name = data[so:so + ss].split(b'\0')[0].decode('latin-1').strip()
                    if name: info['textures'].add(name.lower())
            elif t == 0x253F2FE:  # frame name extension
                info['frames'].append(data[co:co + cs].split(b'\0')[0].decode('latin-1'))
            elif t in (0x0E, 0x1A, 0x0F, 0x08, 0x07, 0x03, 0x10, 0x14):
                walk(co, cs, depth + 1)
    walk(*clump)
    return info

# ------------------------------------------------------------------ DXT decode (numpy)
def _565(c):
    r = ((c >> 11) & 31) * 255 // 31; g = ((c >> 5) & 63) * 255 // 63; b = (c & 31) * 255 // 31
    return np.stack([r, g, b], -1).astype(np.int32)

def decode_dxt(buf, w, h, kind):
    bw, bh = max(1, (w + 3) // 4), max(1, (h + 3) // 4)
    n = bw * bh
    bsz = 8 if kind == 1 else 16
    raw = np.frombuffer(buf[:n * bsz], dtype=np.uint8).reshape(n, bsz)
    col = raw[:, bsz - 8:]
    c0 = col[:, 0].astype(np.int32) | (col[:, 1].astype(np.int32) << 8)
    c1 = col[:, 2].astype(np.int32) | (col[:, 3].astype(np.int32) << 8)
    idx = (col[:, 4].astype(np.uint32) | (col[:, 5].astype(np.uint32) << 8) |
           (col[:, 6].astype(np.uint32) << 16) | (col[:, 7].astype(np.uint32) << 24))
    p0, p1 = _565(c0), _565(c1)
    four = (c0 > c1) | (kind != 1)
    p2 = np.where(four[:, None], (2 * p0 + p1) // 3, (p0 + p1) // 2)
    p3 = np.where(four[:, None], (p0 + 2 * p1) // 3, 0)
    pal = np.stack([p0, p1, p2, p3], 1)                      # n,4,3
    sel = np.stack([(idx >> (2 * i)) & 3 for i in range(16)], 1).astype(np.int64)  # n,16
    rgb = np.take_along_axis(pal, sel[:, :, None].repeat(3, 2), 1)                  # n,16,3
    alpha = np.full((n, 16), 255, np.int32)
    if kind == 1:
        alpha = np.where((~four[:, None]) & (sel == 3), 0, 255)
    elif kind == 3:
        a = raw[:, :8]
        nib = np.stack([(a[:, i // 2] >> (4 * (i % 2))) & 15 for i in range(16)], 1).astype(np.int32)
        alpha = nib * 17
    elif kind == 5:
        a0 = raw[:, 0].astype(np.int32); a1 = raw[:, 1].astype(np.int32)
        bits = np.zeros(n, np.uint64)
        for i in range(6): bits |= raw[:, 2 + i].astype(np.uint64) << np.uint64(8 * i)
        ai = np.stack([((bits >> np.uint64(3 * i)) & np.uint64(7)).astype(np.int32) for i in range(16)], 1)
        tab = np.zeros((n, 8), np.int32); tab[:, 0] = a0; tab[:, 1] = a1
        big = a0 > a1
        for i in range(2, 8):
            tab[:, i] = np.where(big, ((8 - i) * a0 + (i - 1) * a1) // 7, 0)
        for i in range(2, 6):
            tab[:, i] = np.where(big, tab[:, i], ((6 - i) * a0 + (i - 1) * a1) // 5)
        tab[:, 6] = np.where(big, tab[:, 6], 0); tab[:, 7] = np.where(big, tab[:, 7], 255)
        alpha = np.take_along_axis(tab, ai, 1)
    px = np.concatenate([rgb, alpha[:, :, None]], 2).astype(np.uint8).reshape(bh, bw, 4, 4, 4)
    img = px.transpose(0, 2, 1, 3, 4).reshape(bh * 4, bw * 4, 4)
    return img[:h, :w]

# ------------------------------------------------------------------ TXD read
D3D_FOURCC = {b'DXT1': 1, b'DXT2': 3, b'DXT3': 3, b'DXT4': 5, b'DXT5': 5}

def _decode_plain(buf, w, h, fmt, depth, palette):
    if palette is not None:
        if depth == 8:
            ix = np.frombuffer(buf[:w * h], np.uint8)
        else:  # 4 bit
            b = np.frombuffer(buf[:(w * h + 1) // 2], np.uint8)
            ix = np.stack([b & 15, b >> 4], 1).reshape(-1)[:w * h]
        return palette[ix].reshape(h, w, 4)
    if fmt == 0x0500 or (fmt == 0x0600 and depth == 32):
        a = np.frombuffer(buf[:w * h * 4], np.uint8).reshape(h, w, 4)[:, :, [2, 1, 0, 3]].copy()
        if fmt == 0x0600: a[:, :, 3] = 255
        return a
    if fmt == 0x0600 and depth == 24:
        a = np.frombuffer(buf[:w * h * 3], np.uint8).reshape(h, w, 3)[:, :, [2, 1, 0]]
        return np.concatenate([a, np.full((h, w, 1), 255, np.uint8)], 2)
    v = np.frombuffer(buf[:w * h * 2], '<u2').astype(np.int32).reshape(h, w)
    if fmt == 0x0200:   # 565
        r, g, b, a = (v >> 11 & 31) * 255 // 31, (v >> 5 & 63) * 255 // 63, (v & 31) * 255 // 31, np.full_like(v, 255)
    elif fmt == 0x0100: # 1555
        r, g, b, a = (v >> 10 & 31) * 255 // 31, (v >> 5 & 31) * 255 // 31, (v & 31) * 255 // 31, (v >> 15) * 255
    elif fmt == 0x0300: # 4444
        r, g, b, a = (v >> 8 & 15) * 17, (v >> 4 & 15) * 17, (v & 15) * 17, (v >> 12 & 15) * 17
    elif fmt == 0x0A00: # 555
        r, g, b, a = (v >> 10 & 31) * 255 // 31, (v >> 5 & 31) * 255 // 31, (v & 31) * 255 // 31, np.full_like(v, 255)
    elif fmt == 0x0400: # LUM8
        l = np.frombuffer(buf[:w * h], np.uint8).reshape(h, w).astype(np.int32)
        r = g = b = l; a = np.full_like(l, 255)
    else:
        raise ValueError('unsupported raster format %x' % fmt)
    return np.stack([r, g, b, a], -1).astype(np.uint8)

def read_txd(data):
    """returns list of dicts: name, mask, filter, image (RGBA ndarray)"""
    out = []
    root = None
    for t, o, s, v in chunks(data):
        if t == 0x16: root = (o, s); break
    if not root: raise ValueError('not a TXD')
    for t, o, s, v in chunks(data, *[root[0], root[0] + root[1]]):
        if t != 0x15: continue
        st = child(data, o, s, 0x01)
        p = st[0]
        platform = struct.unpack_from('<I', data, p)[0]
        if platform not in (8, 9):
            raise ValueError('platform %d (not PC) - convert from PNG instead' % platform)
        filt = struct.unpack_from('<I', data, p + 4)[0]
        name = data[p + 8:p + 40].split(b'\0')[0].decode('latin-1')
        mask = data[p + 40:p + 72].split(b'\0')[0].decode('latin-1')
        rfmt = struct.unpack_from('<I', data, p + 72)[0]
        if platform == 9:
            d3dfmt = data[p + 76:p + 80]
            w, h, depth, levels, rtype, flags = struct.unpack_from('<HHBBBB', data, p + 80)
            kind = D3D_FOURCC.get(d3dfmt, 0) if flags & 8 or d3dfmt in D3D_FOURCC else 0
        else:
            hasalpha = struct.unpack_from('<I', data, p + 76)[0]
            w, h, depth, levels, rtype, comp = struct.unpack_from('<HHBBBB', data, p + 80)
            kind = {1: 1, 2: 3, 3: 3, 4: 5, 5: 5}.get(comp, 0)
        q = p + 88
        palette = None
        base = rfmt & 0x0F00
        if rfmt & 0x2000:
            palette = np.frombuffer(data[q:q + 1024], np.uint8).reshape(256, 4).copy(); q += 1024
        elif rfmt & 0x4000:
            pal_n = 32 if platform == 9 else 16
            palette = np.frombuffer(data[q:q + pal_n * 4], np.uint8).reshape(pal_n, 4).copy(); q += pal_n * 4
        if palette is not None:
            if base == 0x0600: palette[:, 3] = 255  # 888 palette
        lsize = struct.unpack_from('<I', data, q)[0]; q += 4
        buf = data[q:q + lsize]
        if kind:
            img = decode_dxt(buf, w, h, kind)
        else:
            img = _decode_plain(buf, w, h, base, depth, palette)
        out.append({'name': name, 'mask': mask, 'filter': filt, 'image': img})
    return out

# ------------------------------------------------------------------ TXD write (D3D9, 8888, mipmaps)
def _chunk(t, payload):
    return struct.pack('<III', t, len(payload), RW_VERSION) + payload

def _fit(img, max_size):
    h, w = img.shape[:2]
    # power of two, not above max_size (GPUs on old phones need POT)
    def pot(x): return 1 << max(2, min(int(max_size).bit_length() - 1, (x - 1).bit_length()))
    nw, nh = pot(w), pot(h)
    while nw > max_size: nw //= 2
    while nh > max_size: nh //= 2
    if (nw, nh) != (w, h):
        img = np.asarray(Image.fromarray(img, 'RGBA').resize((nw, nh), Image.LANCZOS))
    return img

def write_txd(textures, max_size=512, budget=None, small_max=256):
    """D3D9 TXD, uncompressed 8888, ONE level (no mipmaps).
    Phones (OpenGL ES) treat a texture with an incomplete mip chain as invalid and draw it white/black,
    so mipmaps are not written at all. budget = max bytes of pixel data for the whole TXD."""
    imgs = []
    order = sorted(range(len(textures)), key=lambda i: -textures[i]['image'].shape[0] * textures[i]['image'].shape[1])
    for rank, i in enumerate(order):
        lim = max_size if rank < 2 else min(max_size, small_max)   # 2 biggest keep full size (body, head)
        imgs.append((i, _fit(textures[i]['image'], lim)))
    imgs.sort()
    imgs = [im for _, im in imgs]
    if budget:
        while sum(im.shape[0] * im.shape[1] * 4 for im in imgs) > budget:
            k = max(range(len(imgs)), key=lambda j: imgs[j].shape[0] * imgs[j].shape[1])
            h, w = imgs[k].shape[:2]
            if h <= 64 and w <= 64: break
            imgs[k] = np.asarray(Image.fromarray(imgs[k], 'RGBA').resize((max(4, w // 2), max(4, h // 2)), Image.LANCZOS))
    natives = []
    for tx, img in zip(textures, imgs):
        img = np.ascontiguousarray(img)
        has_alpha = bool((img[:, :, 3] < 250).any())
        h, w = img.shape[:2]
        filt = tx.get('filter', 0x1106) or 0x1106
        filt = (filt & 0xFFFFFF00) | 0x02          # linear, no mipmaps
        head = struct.pack('<II', 9, filt)
        head += tx['name'].encode('latin-1')[:31].ljust(32, b'\0')
        head += tx.get('mask', '').encode('latin-1')[:31].ljust(32, b'\0')
        head += struct.pack('<II', 0x0500, 21)     # 8888, D3DFMT_A8R8G8B8
        head += struct.pack('<HHBBBB', w, h, 32, 1, 4, 1 if has_alpha else 0)
        bgra = img[:, :, [2, 1, 0, 3]].tobytes()
        natives.append(_chunk(0x15, _chunk(0x01, head + struct.pack('<I', len(bgra)) + bgra) + _chunk(0x03, b'')))
    struct_ = _chunk(0x01, struct.pack('<HH', len(natives), 2))  # device 2 = D3D9
    return _chunk(0x16, struct_ + b''.join(natives) + _chunk(0x03, b''))

def txd_from_pngs(paths, max_size=512):
    tex = []
    for p in paths:
        img = np.asarray(Image.open(p).convert('RGBA'))
        tex.append({'name': os.path.splitext(os.path.basename(p))[0], 'mask': '', 'filter': 0x1106, 'image': img})
    return write_txd(tex, max_size)

# ------------------------------------------------------------------ IMG VER2
class Img:
    def __init__(self, path):
        self.path = path
        f = open(path, 'rb')
        assert f.read(4) == b'VER2'
        n = struct.unpack('<I', f.read(4))[0]
        self.entries = []  # [name, offset_sectors, size_sectors]
        for i in range(n):
            e = f.read(32)
            o, s1, s2 = struct.unpack('<IHH', e[:8])
            self.entries.append([e[8:].split(b'\0')[0].decode('latin-1'), o, s1 or s2])
        f.close()
        self.replace = {}  # lower name -> bytes

    def names(self): return {e[0].lower(): e for e in self.entries}

    def read(self, name):
        e = self.names()[name.lower()]
        with open(self.path, 'rb') as f:
            f.seek(e[1] * 2048); return f.read(e[2] * 2048)

    def put(self, name, data):
        self.replace[name.lower()] = (name, data)

    def save(self, out):
        """rewrites the archive: original entries (or their replacement) + new entries, sector aligned"""
        existing = self.names()
        order = [(e[0], e) for e in self.entries] + [(v[0], None) for k, v in self.replace.items() if k not in existing]
        n = len(order)
        dir_sectors = (8 + n * 32 + 2047) // 2048
        src = open(self.path, 'rb')
        tmp = out + '.tmp'
        with open(tmp, 'wb') as f:
            f.write(b'\0' * dir_sectors * 2048)
            dirents = []
            pos = dir_sectors
            for name, e in order:
                k = name.lower()
                if k in self.replace:
                    data = self.replace[k][1]
                else:
                    src.seek(e[1] * 2048); data = src.read(e[2] * 2048)   # duplicates keep their own data
                sec = (len(data) + 2047) // 2048
                f.write(data + b'\0' * (sec * 2048 - len(data)))
                dirents.append(struct.pack('<IHH', pos, sec, 0) + name.encode('latin-1')[:24].ljust(24, b'\0'))
                pos += sec
            f.seek(0)
            f.write(b'VER2' + struct.pack('<I', n) + b''.join(dirents))
        src.close()
        os.replace(tmp, out)

# ------------------------------------------------------------------ "protected" DFF repair
def repair_dff(data):
    """Fixes the common anti-tool trick (impossible size on the clump STRUCT chunk). Returns (data, fixed)."""
    d = bytearray(data)
    fixed = False
    if len(d) >= 24 and struct.unpack_from('<I', d, 0)[0] == 0x10:
        t, s, v = struct.unpack_from('<III', d, 12)
        if t == 0x01 and s > len(d) - 24:
            struct.pack_into('<I', d, 16, 12 if v >= 0x33000 or v == 0x1803FFFF else 4)
            fixed = True
    total = struct.unpack_from('<I', d, 4)[0]
    if total != len(d) - 12 and struct.unpack_from('<I', d, 0)[0] == 0x10:
        # trailing data / wrong root size: trust the file length
        pass
    return bytes(d), fixed
