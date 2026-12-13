"""Builds the /az admin room for the phone client from the source OBJ + PNG textures.

    python3 tools/build_admin_zone.py <admin_zone folder with admin_zone.obj + texture/> <out folder> [gta_int.img]

Output:
  admin_zone.dff   one object, origin = centre of the floor (game Z-up), collision INSIDE the dff (COL3:
                   floor / ceiling / walls / reception counter / desks / plant pots as boxes)
  admin_zone.txd   textures sized for phones (max 1024 px, ~11 MB instead of ~40 MB), uncompressed 8888, no mipmaps
  gta_int.img      (only when an input IMG is given) the same archive + both files (replaced if they exist)

IDE line (SAMP/ENDLESS_OBJECTS.IDE, objs section):   13260, admin_zone, admin_zone, 300, 0
"""
import os, sys, struct, math, collections
import numpy as np
from PIL import Image
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from rwtools import write_txd, Img

RWV = 0x1803FFFF
MODEL_ID = 13260
NAME = 'admin_zone'
DOUBLE_SIDED = True   # like the old admin_zone.dff: every triangle also drawn from the back (thin panels never vanish)

# largest size per texture (the rest keep their size, everything stays power of two)
TEX_LIMIT = {'az_floor': (1024, 1024), 'az_logo': (1024, 512), 'az_cams': (1024, 512),
             'az_reports': (1024, 256), 'az_duty': (1024, 128)}


def chunk(t, payload, ver=RWV):
    return struct.pack('<III', t, len(payload), ver) + payload


def rw_string(s):
    b = s.encode('latin-1') + b'\0'
    b += b'\0' * ((4 - len(b) % 4) % 4)
    return chunk(0x02, b)


# ------------------------------------------------------------------ OBJ
def load_obj(folder):
    V, VT, VN, faces = [], [], [], []
    mats, cur = [], None
    for line in open(os.path.join(folder, NAME + '.obj'), encoding='latin-1'):
        p = line.split()
        if not p: continue
        if p[0] == 'v': V.append([float(x) for x in p[1:4]])
        elif p[0] == 'vt': VT.append([float(x) for x in p[1:3]])
        elif p[0] == 'vn': VN.append([float(x) for x in p[1:4]])
        elif p[0] == 'usemtl':
            cur = p[1]
            if cur not in mats: mats.append(cur)
        elif p[0] == 'f':
            cs = []
            for q in p[1:]:
                a = (q.split('/') + ['', ''])[:3]
                cs.append(tuple(int(x) - 1 if x else -1 for x in a))
            for k in range(1, len(cs) - 1):   # fan -> triangles
                faces.append((mats.index(cur), cs[0], cs[k], cs[k + 1]))
    V = np.array(V, np.float32)
    # OBJ is Y-up (Blender import convention) -> game Z-up: (x, y, z) -> (x, -z, y)  (rotation, winding unchanged)
    V = np.stack([V[:, 0], -V[:, 2], V[:, 1]], 1)
    VN = np.array(VN, np.float32)
    VN = np.stack([VN[:, 0], -VN[:, 2], VN[:, 1]], 1) if len(VN) else VN
    return V, np.array(VT, np.float32), VN, faces, mats


def build_mesh(V, VT, VN, faces):
    """unique (v, vt, vn) -> RW vertices; triangle winding made to agree with the authored normals"""
    index, pos, uv, nrm, tris = {}, [], [], [], []
    flipped = 0
    for m, *cs in faces:
        ids = []
        for c in cs:
            if c not in index:
                index[c] = len(pos)
                pos.append(V[c[0]])
                uv.append(VT[c[1]] if c[1] >= 0 else (0.0, 0.0))
                nrm.append(VN[c[2]] if c[2] >= 0 and len(VN) else (0.0, 0.0, 1.0))
            ids.append(index[c])
        a, b, c = ids
        n_geo = np.cross(np.array(pos[b]) - pos[a], np.array(pos[c]) - pos[a])
        n_auth = np.array(nrm[a]) + nrm[b] + nrm[c]
        if np.dot(n_geo, n_auth) < 0:
            b, c = c, b; flipped += 1
        tris.append((a, b, c, m))
    if DOUBLE_SIDED:
        tris += [(a, c, b, m) for a, b, c, m in tris]
    pos = np.array(pos, np.float32); uv = np.array(uv, np.float32); nrm = np.array(nrm, np.float32)
    ln = np.linalg.norm(nrm, axis=1, keepdims=True); ln[ln == 0] = 1; nrm /= ln
    uv[:, 1] = 1.0 - uv[:, 1]          # OBJ v goes up, RenderWare v goes down
    assert len(pos) < 65536, 'too many vertices for one geometry'
    return pos, uv, nrm, tris, flipped


# ------------------------------------------------------------------ collision (COL3)
def col3(boxes, bmin, bmax):
    center = (bmin + bmax) / 2
    radius = float(np.linalg.norm(bmax - center))
    hdr_bounds = struct.pack('<10f', *bmin, *bmax, *center, radius)
    box_data = b''.join(struct.pack('<6f4B', *mn, *mx, 0, 0, 0, 0) for mn, mx in boxes)
    # layout after fourcc+size: name(22) id(2) bounds(40) counts(8) flags(4) 6 offsets(24) shadow(12) = 112
    head_len = 22 + 2 + 40 + 8 + 4 + 24 + 12
    boxes_at = 8 + head_len                      # absolute position in the block (from the fourcc)
    off = lambda absolute: absolute - 4          # COL2/3 offsets count from the size field
    body = NAME.encode()[:21].ljust(22, b'\0') + struct.pack('<H', MODEL_ID) + hdr_bounds
    body += struct.pack('<HHHBB', 0, len(boxes), 0, 0, 0)          # spheres, boxes, faces, lines, pad
    body += struct.pack('<I', 2)                                    # flags: not empty
    body += struct.pack('<6I', 0, off(boxes_at), 0, 0, 0, 0)        # spheres, boxes, lines, verts, faces, planes
    body += struct.pack('<3I', 0, 0, 0)                             # COL3 shadow mesh: none
    assert len(body) == head_len
    body += box_data
    return b'COL3' + struct.pack('<I', len(body)) + body


def collision_boxes(pos, tris, mats):
    mn, mx = pos.min(0), pos.max(0)
    W = 0.5   # wall / slab thickness
    boxes = [
        ((mn[0] - W, mn[1] - W, mn[2] - 1.0), (mx[0] + W, mx[1] + W, mn[2])),            # floor
        ((mn[0] - W, mn[1] - W, mx[2]), (mx[0] + W, mx[1] + W, mx[2] + W)),              # ceiling
        ((mn[0] - W, mn[1] - W, mn[2]), (mn[0], mx[1] + W, mx[2])),                      # west wall
        ((mx[0], mn[1] - W, mn[2]), (mx[0] + W, mx[1] + W, mx[2])),                      # east wall
        ((mn[0], mn[1] - W, mn[2]), (mx[0], mn[1], mx[2])),                              # south wall (door)
        ((mn[0], mx[1], mn[2]), (mx[0], mx[1] + W, mx[2])),                              # north wall (logo)
    ]
    # furniture: one box per connected piece of these materials
    solid = {'az_counter', 'az_countertop', 'az_deskbody', 'az_desk', 'az_pot'}
    ids = [mats.index(m) for m in solid if m in mats]
    parent = {}
    def find(x):
        while parent.setdefault(x, x) != x:
            parent[x] = parent[parent[x]]; x = parent[x]
        return x
    key = lambda v: tuple(np.round(pos[v], 3))
    for a, b, c, m in tris:
        if m in ids:
            ka, kb, kc = key(a), key(b), key(c)
            parent[find(kb)] = find(ka); parent[find(kc)] = find(ka)
    groups = collections.defaultdict(list)
    for a, b, c, m in tris:
        if m in ids:
            groups[find(key(a))] += [a, b, c]
    # merge pieces whose boxes overlap (desk top + desk body = one box)
    rects = [[pos[v].min(0), pos[v].max(0)] for v in (np.array(g) for g in groups.values())]
    merged = True
    while merged:
        merged = False
        for i in range(len(rects)):
            for j in range(i + 1, len(rects)):
                a, b = rects[i], rects[j]
                if np.all(a[0] <= b[1] + 0.02) and np.all(b[0] <= a[1] + 0.02):
                    rects[i] = [np.minimum(a[0], b[0]), np.maximum(a[1], b[1])]
                    del rects[j]; merged = True; break
            if merged: break
    for lo, hi in rects:
        if (hi - lo).max() >= 0.3:
            boxes.append((tuple(lo), tuple(hi)))
    allb = np.array([b for bx in boxes for b in bx], np.float32)
    return boxes, allb.min(0), allb.max(0)


# ------------------------------------------------------------------ DFF
def build_dff(pos, uv, nrm, tris, mats, colblock):
    nv, nt = len(pos), len(tris)
    flags = 0x02 | 0x04 | 0x08 | 0x10 | 0x20 | 0x40     # positions, textured, prelit, normals, light, modulate
    g = struct.pack('<IIII', flags | (1 << 16), nt, nv, 1)
    g += b'\xff\xff\xff\xff' * nv                       # prelit white: lighting is baked into the textures
    g += uv.astype('<f4').tobytes()
    g += b''.join(struct.pack('<4H', b, a, m, c) for a, b, c, m in tris)   # RW order: v2, v1, mat, v3
    center = (pos.min(0) + pos.max(0)) / 2
    radius = float(np.linalg.norm(pos - center, axis=1).max())
    g += struct.pack('<4fII', *center, radius, 1, 1)
    g += pos.astype('<f4').tobytes() + nrm.astype('<f4').tobytes()

    mat_chunks = []
    for name in mats:
        tex = chunk(0x06, chunk(0x01, struct.pack('<I', 0x02 | (1 << 8) | (1 << 12))) +   # linear, wrap u/v
                    rw_string(name) + rw_string('') + chunk(0x03, b''))
        ms = struct.pack('<I4BIi3f', 0, 255, 255, 255, 255, 0, 1, 1.0, 1.0, 1.0)
        mat_chunks.append(chunk(0x07, chunk(0x01, ms) + tex + chunk(0x03, b'')))
    matlist = chunk(0x08, chunk(0x01, struct.pack('<I', len(mats)) + struct.pack('<i', -1) * len(mats)) +
                    b''.join(mat_chunks))

    by_mat = collections.defaultdict(list)
    for a, b, c, m in tris: by_mat[m] += [a, b, c]
    bm = struct.pack('<III', 0, len(by_mat), sum(len(v) for v in by_mat.values()))
    for m in sorted(by_mat):
        bm += struct.pack('<II', len(by_mat[m]), m) + np.array(by_mat[m], '<u4').tobytes()
    geom = chunk(0x0F, chunk(0x01, g) + matlist + chunk(0x03, chunk(0x50E, bm)))
    geomlist = chunk(0x1A, chunk(0x01, struct.pack('<I', 1)) + geom)

    frame = struct.pack('<9f3fiI', 1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, -1, 0)
    framelist = chunk(0x0E, chunk(0x01, struct.pack('<I', 1) + frame) +
                      chunk(0x03, chunk(0x253F2FE, NAME.encode())))
    atomic = chunk(0x14, chunk(0x01, struct.pack('<IIII', 0, 0, 5, 0)) + chunk(0x03, b''))
    clump_ext = chunk(0x03, chunk(0x253F2FA, colblock))
    return chunk(0x10, chunk(0x01, struct.pack('<III', 1, 0, 0)) + framelist + geomlist + atomic + clump_ext)


# ------------------------------------------------------------------ TXD
def build_txd(folder, mats):
    tex = []
    for name in mats:
        img = Image.open(os.path.join(folder, 'texture', name + '.png')).convert('RGBA')
        lw, lh = TEX_LIMIT.get(name, (1024, 1024))
        w, h = img.size
        while w > lw: w //= 2
        while h > lh: h //= 2
        if (w, h) != img.size: img = img.resize((w, h), Image.LANCZOS)
        tex.append({'name': name, 'mask': '', 'filter': 0x1106, 'image': np.asarray(img)})
    return write_txd(tex, max_size=1024, small_max=1024)


def main():
    src, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    V, VT, VN, faces, mats = load_obj(src)
    pos, uv, nrm, tris, flipped = build_mesh(V, VT, VN, faces)
    boxes, bmin, bmax = collision_boxes(pos, tris, mats)
    dff = build_dff(pos, uv, nrm, tris, mats, col3(boxes, bmin, bmax))
    txd = build_txd(src, mats)
    open(os.path.join(out, NAME + '.dff'), 'wb').write(dff)
    open(os.path.join(out, NAME + '.txd'), 'wb').write(txd)
    print('vertices %d, triangles %d, materials %d, winding fixed on %d triangles' % (len(pos), len(tris), len(mats), flipped))
    print('collision boxes %d, bounds %s .. %s' % (len(boxes), np.round(bmin, 2), np.round(bmax, 2)))
    print('admin_zone.dff %.2f MB, admin_zone.txd %.2f MB' % (len(dff) / 1e6, len(txd) / 1e6))
    if len(sys.argv) > 3:
        img = Img(sys.argv[3])
        img.put(NAME + '.dff', dff); img.put(NAME + '.txd', txd)
        img.save(os.path.join(out, os.path.basename(sys.argv[3])))
        print('written', os.path.join(out, os.path.basename(sys.argv[3])))


if __name__ == '__main__':
    main()
