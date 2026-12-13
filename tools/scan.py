import os, sys, glob, json; sys.path.insert(0, '.')
from rwtools import *
def scan(folder):
    dffs = [p for p in glob.glob(folder + '/**/*', recursive=True) if p.lower().endswith('.dff')]
    res = []
    for d in dffs:
        base = os.path.splitext(d)[0]
        txd = next((p for p in glob.glob(os.path.dirname(d) + '/*') if p.lower() == (base + '.txd').lower()), None)
        if not txd:
            t = [p for p in glob.glob(os.path.dirname(d) + '/*') if p.lower().endswith('.txd')]
            if len(t) == 1: txd = t[0]
        if not txd:
            t = [p for p in glob.glob(folder + '/**/*.txd', recursive=True)]
            if len(t) == 1: txd = t[0]
        pngs = sorted(p for p in glob.glob(folder + '/**/*', recursive=True) if p.lower().endswith('.png'))
        try:
            data, fixed = repair_dff(open(d, 'rb').read()); i = dff_info(data)
        except Exception as e:
            res.append({'dff': d, 'err': str(e)}); continue
        names = set()
        src = None
        if txd:
            try: names = {x['name'].lower() for x in read_txd(open(txd, 'rb').read())}; src = txd
            except Exception as e: src = 'TXDERR:' + str(e)[:40]
        if (not names) and pngs:
            names = {os.path.splitext(os.path.basename(p))[0].lower() for p in pngs}; src = 'png'
        miss = sorted(t for t in i['textures'] if t not in names)
        res.append({'dff': d, 'tris': i['tris'], 'tex': src, 'missing': miss, 'fixed': fixed})
    return res
if __name__ == '__main__':
    out = {}
    for f in sorted(glob.glob(sys.argv[1])):
        out[f] = scan(f)
        for r in out[f]:
            print('%-60s %-40s tris %-7s miss %s %s' % (os.path.basename(f)[:60], os.path.basename(r['dff'])[:40], r.get('tris'), len(r.get('missing', [])), r.get('err', '') or (str(r['tex'])[:30] if not r['tex'] or str(r['tex']).startswith('TXDERR') else '')))
    json.dump(out, open('/tmp/scan.json', 'w'))
