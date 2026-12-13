"""Minimal 7z extractor (LZMA / LZMA2 / Copy, optional BCJ x86), enough for typical mod archives."""
import struct, lzma, os, sys

class R:
    def __init__(self, b): self.b = b; self.p = 0
    def byte(self): v = self.b[self.p]; self.p += 1; return v
    def bytes(self, n): v = self.b[self.p:self.p + n]; self.p += n; return v
    def num(self):
        first = self.byte(); mask = 0x80; val = 0
        for i in range(8):
            if not first & mask:
                hi = first & (mask - 1)
                return val | (hi << (8 * i))
            val |= self.byte() << (8 * i); mask >>= 1
        return val
    def u32(self): return struct.unpack('<I', self.bytes(4))[0]
    def u64(self): return struct.unpack('<Q', self.bytes(8))[0]

def bits(r, n):
    out = []; mask = 0; b = 0
    for i in range(n):
        if mask == 0: b = r.byte(); mask = 0x80
        out.append(bool(b & mask)); mask >>= 1
    return out

def defined_bits(r, n):
    alld = r.byte()
    return [True] * n if alld else bits(r, n)

def read_pack_info(r):
    pack_pos = r.num(); n = r.num(); sizes = []
    while True:
        t = r.byte()
        if t == 0x09: sizes = [r.num() for _ in range(n)]
        elif t == 0x0A:
            d = defined_bits(r, n)
            for x in d:
                if x: r.u32()
        elif t == 0x00: break
    return pack_pos, sizes

def read_folder(r):
    ncoders = r.num(); coders = []
    for _ in range(ncoders):
        flag = r.byte(); idlen = flag & 0xF; cid = r.bytes(idlen)
        nin = nout = 1
        if flag & 0x10: nin = r.num(); nout = r.num()
        props = r.bytes(r.num()) if flag & 0x20 else b''
        coders.append({'id': cid, 'props': props, 'nin': nin, 'nout': nout})
    tot_out = sum(c['nout'] for c in coders); tot_in = sum(c['nin'] for c in coders)
    bonds = [(r.num(), r.num()) for _ in range(tot_out - 1)]
    npacked = tot_in - len(bonds)
    packed = [r.num() for _ in range(npacked)] if npacked > 1 else [0]
    return {'coders': coders, 'bonds': bonds, 'packed': packed}

def read_unpack_info(r):
    assert r.byte() == 0x0B
    nf = r.num(); assert r.byte() == 0  # not external
    folders = [read_folder(r) for _ in range(nf)]
    assert r.byte() == 0x0C
    for f in folders:
        f['sizes'] = [r.num() for _ in range(sum(c['nout'] for c in f['coders']))]
    t = r.byte()
    if t == 0x0A:
        d = defined_bits(r, nf)
        for x in d:
            if x: r.u32()
        t = r.byte()
    assert t == 0
    return folders

def read_substreams(r, folders):
    nums = [1] * len(folders); sizes = []; t = r.byte()
    if t == 0x0D: nums = [r.num() for _ in folders]; t = r.byte()
    have_sizes = t == 0x09
    for f, n in zip(folders, nums):
        if n == 0: continue
        total = unpack_size(f); s = 0
        for i in range(n - 1):
            v = r.num() if have_sizes else 0; sizes.append(v); s += v
        sizes.append(total - s)
    if have_sizes: t = r.byte()
    while t != 0:
        if t == 0x0A:
            cnt = sum(nums)
            d = defined_bits(r, cnt)
            for x in d:
                if x: r.u32()
        t = r.byte()
    return nums, sizes

def unpack_size(f):
    # the final output is the coder output not bound to another coder input
    bound_out = {b[1] for b in f['bonds']}
    for i in range(len(f['sizes'])):
        if i not in bound_out: return f['sizes'][i]
    return f['sizes'][-1]

def read_streams_info(r):
    pack = None; folders = []; sub = None
    while True:
        t = r.byte()
        if t == 0x06: pack = read_pack_info(r)
        elif t == 0x07: folders = read_unpack_info(r)
        elif t == 0x08: sub = read_substreams(r, folders)
        elif t == 0x00: break
    return pack, folders, sub

def lzma_filters(c):
    cid = c['id']; p = c['props']
    if cid == b'\x03\x01\x01':
        d = p[0]; lc = d % 9; d //= 9; lp = d % 5; pb = d // 5
        return {'id': lzma.FILTER_LZMA1, 'lc': lc, 'lp': lp, 'pb': pb, 'dict_size': struct.unpack('<I', p[1:5])[0]}
    if cid == b'\x21':
        b = p[0]; ds = (2 | (b & 1)) << (b // 2 + 11) if b < 40 else 0xFFFFFFFF
        return {'id': lzma.FILTER_LZMA2, 'dict_size': ds}
    if cid == b'\x03\x03\x01\x03': return {'id': lzma.FILTER_X86}
    if cid == b'\x00': return None
    raise ValueError('unsupported 7z coder %s' % cid.hex())

def decode_folder(data, base, pack_sizes, pi, f):
    # supports a chain of single in/out coders (e.g. BCJ <- LZMA)
    packed = data[base:base + pack_sizes[pi]]
    coders = f['coders']
    order = list(range(len(coders)))[::-1] if len(coders) > 1 else [0]
    filt = [lzma_filters(coders[i]) for i in order]
    filt = [x for x in filt if x]
    if not filt: return packed[:unpack_size(f)]
    # lzma module wants the filter chain in "encode" order: BCJ first, compressor last
    filt = sorted(filt, key=lambda x: 0 if x['id'] == lzma.FILTER_X86 else 1)
    dec = lzma.LZMADecompressor(format=lzma.FORMAT_RAW, filters=filt)
    return dec.decompress(packed, max_length=unpack_size(f))

def extract(path, outdir):
    data = open(path, 'rb').read()
    assert data[:6] == b'7z\xbc\xaf\x27\x1c', 'not 7z'
    nh_off, nh_size = struct.unpack_from('<QQ', data, 12)
    hdr = data[32 + nh_off:32 + nh_off + nh_size]
    r = R(hdr); t = r.byte()
    while t == 0x17:  # encoded header
        (pp, ps), folders, _ = read_streams_info(r)
        hdr = decode_folder(data, 32 + pp, ps, 0, folders[0])
        r = R(hdr); t = r.byte()
    assert t == 0x01
    t = r.byte()
    pack = folders = sub = None
    names = []; empty = []
    while t != 0:
        if t == 0x04: (pack, folders, sub) = read_streams_info(r)
        elif t == 0x05:
            nfiles = r.num()
            while True:
                pt = r.byte()
                if pt == 0: break
                sz = r.num(); body = R(r.bytes(sz))
                if pt == 0x0E: empty = bits(body, nfiles)
                elif pt == 0x11:
                    body.byte(); raw = body.b[1:]
                    names = raw.decode('utf-16-le').split('\0')[:nfiles]
        else:
            r.bytes(r.num()) if t not in (0x02, 0x03) else None
        t = r.byte()
    if not empty: empty = [False] * len(names)
    pack_pos, pack_sizes = pack
    nums, sizes = sub if sub else ([1] * len(folders), [unpack_size(f) for f in folders])
    out = []
    base = 32 + pack_pos; si = 0; fi_stream = 0; pi = 0
    streams = []
    for fi, f in enumerate(folders):
        npk = len(f['packed'])
        blob = decode_folder(data, base, pack_sizes, pi, f)
        base += sum(pack_sizes[pi:pi + npk]); pi += npk
        pos = 0
        for k in range(nums[fi]):
            streams.append(blob[pos:pos + sizes[si]]); pos += sizes[si]; si += 1
    k = 0
    for name, e in zip(names, empty):
        p = os.path.join(outdir, name.replace('\\', '/'))
        if e:
            os.makedirs(p, exist_ok=True); continue
        os.makedirs(os.path.dirname(p) or '.', exist_ok=True)
        open(p, 'wb').write(streams[k]); k += 1; out.append(p)
    return out

if __name__ == '__main__':
    for f in extract(sys.argv[1], sys.argv[2]): print(f)
