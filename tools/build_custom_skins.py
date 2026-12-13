"""Adds NEW skins (new model names + new ids above 311) without touching any existing skin.

Output (OUT):
  texdb/gta3.img        original archive + <name>.dff + <name>.txd for every new skin
  data/peds_add.txt     lines to append to data/peds.ide
  endless_skins.inc     Pawn list (id, name, female) for the gamemode
Textures use rwtools.write_txd (uncompressed 8888, no mipmaps) - the format that shows on every phone.
"""
import os, sys, glob, json
import numpy as np
from PIL import Image
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from rwtools import Img, read_txd, write_txd, dff_info, repair_dff

EX = os.environ.get('SKIN_SRC', 'ex')
IMG_IN = os.environ.get('IMG_IN', 'gta3.img')
OUT = os.environ.get('OUT', 'out/custom_skins')
FIRST_ID = int(os.environ.get('FIRST_ID', '13200'))   # 13200-13699 is free in every .ide of the cache (checked)
MAX_SKIN_TRIS = 100000

# model name (max 20 chars, becomes <name>.dff/.txd), store name, female, dff, txd or png folder, {missing: copy-from}
SKINS = [
 ('es_lisa',     'Doctor Lisa',        1, 'liza-khjemilton-iz-doa5-lr_1683062399_98006/LISA HAMILTON COS 06 DOA5LR-GTA SAN ANDREAS/CON LENTES/-alisacos06.dff', None, {}),
 ('es_khabib',   'Khabib Nurmagomedov',0, '1612890993_khabib/khabib.dff', None, {}),
 ('es_amora',    'Amora',              1, 'amora_1670635316_194523/[ByNatasha]/ByNatasha.dff', None, {}),
 ('es_speed',    'IShowSpeed',         0, 'ishowspeed_1756500043_443000/karakter.dff', None, {}),
 ('es_putin',    'Vladimir Putin',     0, 'vladimir-vladimirovich-putin_1687422469_857952/bmypimp.dff', 'PNG:vladimir-vladimirovich-putin_1687422469_857952', {}),
 ('es_rtruth',   'R-Truth',            0, 'r-trus-iz-wwe2k_1668582549_191015/rtruth.dff', None, {}),
 ('es_copgirl',  'Police Woman',       1, 'skin-feminina-policia_1643570052_129355/ByMalvaDonna3.dff', None, {}),
 ('es_batman',   'Batman',             0, 'bjetmen-arkham-asylum_1728805914_801141/Batman Arkham Asylum By Snadjerx/BatmanAA.dff', None, {}),
 ('es_messi',    'Lionel Messi',       0, 'lionel-messi_1644253911_443186/DFF/Nombre.dff', 'PNG:lionel-messi_1644253911_443186/TEXTURAS', {}),
 ('es_ronaldo',  'Cristiano Ronaldo',  0, '1585142678_1585141827_cristiano-ronaldo/Cristiano Ronaldo/Cristiano_Ronaldo.dff', None, {'lowr': 'lowr_diff_000_a_whi'}),
 ('es_neymar',   'Neymar Jr',          0, '1585318050_1585316643_neymar-jr/Neymar JR/Neymar_JR.dff', None, {}),
 ('es_thor',     'Thor',               0, '1596181714_1589741473_thor-md/Thormd.dff', None, {}),
 ('es_shelby',   'Thomas Shelby',      0, '1638616388_thomas_shelby/thomas_shelby.dff', None, {}),
 ('es_litvin',   'Litvin',             0, '1638617519_litvin/litvin.dff', None, {}),
 ('es_spidey',   'Spider-Man',         0, '1639924806_1639913211_no-way-home-red-blue-suit/NWH-Red-Blue.dff', None, {}),
 ('es_moonk',    'MoonK',              0, '1655667039_MOONK/moonK.dff', None, {}),
 ('es_doom',     'Doctor Doom',        0, '1758134901_Doctor Doom/Doctor Doom.dff', None, {}),
 ('es_akira',    'Akira Nishikiyama',  0, 'akira-nishikijama-yakuza-kiwami_1680642598_375850/smoke.dff', None, {}),
 ('es_deadpool', 'Deadpool',           0, 'djedpul_1643570994_218623/GTA SA PFX2 Deadpool/PFX2Deadpool.dff', None, {}),
 ('es_beckham',  'David Beckham',      0, 'djevid-bekkhjem_1671398943_334127/davidcasi2.dff', None, {'AstroCW': 'AstroCWw'}),
 ('es_jack',     'Jack (Oggy)',        0, 'dzhek-iz-oggi-i-kukarachi_1671142364_711244/Jack from Oggy and the Cockroaches/Jack.dff', None, {}),
 ('es_cena',     'John Cena',          0, 'dzhon-sina-mitb-2024_1722052016_12967/Cena MITB 2024 for GTA SA/JohnCv1.dff', None, {}),
 ('es_doomslay', 'Doom Slayer',        0, 'fortnite-doom_1724603775_392072/doom1.dff', None, {}),
 ('es_frgang',   'French Gangster',    0, 'gangster-iz-francii_1720701340_619697/byShirouZ #101/byShirouZFranca4.dff', None, {}),
 ('es_mrbeast',  'MrBeast',            0, 'jutuber-mrbeast_1706305595_544047/MrBeast/Skin/Mrbeast.dff', None, {}),
 ('es_hasebe',   'Hasebe',             0, 'khasebe-iz-yakuza-3_1679433329_322065/smoke.dff', None, {}),
 ('es_ghost',    'Ghost King',         0, 'korol-prizrak_1676927984_626689/GHOST.dff', 'korol-prizrak_1676927984_626689/ghost.txd',
                 {'tamaulipasbelico10': 'tamaulipasbelico9', 'tamaulipasbelico4': 'tamaulipasbelico9', 'tamaulipasbelico7': 'tamaulipasbelico9'}),
 ('es_luffy',    'Luffy',              0, 'luffywano_1718250766_704335/luffywano/Luffywano.dff', None, {}),
 ('es_mafia',    'Mafia in Black',     0, 'mafiozi-v-chernom_1648501735_862488/207.dff', None, {}),
 ('es_stylish',  'Stylish Gangster',   0, 'modnyjj-gangster_1648501943_434218/118.dff', None, {}),
 ('es_moto',     'Moto Racer',         0, 'motogonshhik_1649668316_24835/1.dff', None, {}),
 ('es_naruto',   'Naruto',             0, 'naruto-uzumaki_1747736053_49865/NarutoBYluui.dff', None, {}),
 ('es_neymar2',  'Neymar (Remake)',    0, 'nejjmar-remejjk_1670593589_521942/Neymar RE.dff', None, {}),
 ('es_swat',     'SWAT Police',        0, 'policija-svjeg-v1_1651266169_307521/Police Swag by TastyPY/lapd1.dff', None, {}),
 ('es_richman',  'Rich Man',           0, 'skin-bogacha_1641205915_503283/311-loodrive.dff', None, {}),
 ('es_gangster', 'Gangster',           0, 'skin-gangstera-1_1721225887_227884/byShirouZ #103/turquia1.dff', None, {}),
 ('es_squid',    'Squid Game Guard',   0, 'skin-iz-igry-v-kalmara-krug_1641204286_730170/skin_kalmara3.dff', None, {}),
 ('es_sonic',    'Sonic',              0, 'sonic-iz-sonic-dream-team_1728989561_745180/Sonic_DreamTeam.dff', None, {}),
 ('es_travis',   'Travis Scott',       0, 'trjevis-skott_1668978299_132827/Travis Scott/Travis_Scott.dff', None, {}),
 ('es_superman', 'Superman',           0, 'SUP:Superman Skin JL 2017 (DCEU)/Superman.dff', None, {}),
 ('es_tina',     'Tina (Summer)',      1, '1638865745_tina_summer/Tina_Summer/tina_sm.dff', None, {}),
 # admin-only (/setskin)
 ('es_yukino',   'Yukino',             1, 'jukino-iz-doaxvv-v-nizhnem-bele_1728839242_898637/YukinoInnocence.dff', None, {}),
 ('es_patty',    'Patty',              1, 'pjetti-iz-doaxvv-v-seksualnom-narjade_1728762482_56716/PattyGORHChanel.dff', None, {}),
]
ADMIN_ONLY = {'es_yukino', 'es_patty'}
# fixed ids (do not change - players own these skins). New skins: add an id here.
SKIN_IDS = {'es_lisa': 13200, 'es_khabib': 13201, 'es_amora': 13202, 'es_speed': 13203, 'es_putin': 13204, 'es_rtruth': 13205, 'es_copgirl': 13207, 'es_batman': 13208, 'es_messi': 13209, 'es_ronaldo': 13210, 'es_neymar': 13211, 'es_thor': 13212, 'es_shelby': 13213, 'es_litvin': 13214, 'es_spidey': 13215, 'es_moonk': 13216, 'es_doom': 13217, 'es_akira': 13218, 'es_deadpool': 13219, 'es_beckham': 13220, 'es_jack': 13221, 'es_cena': 13222, 'es_doomslay': 13223, 'es_frgang': 13224, 'es_mrbeast': 13225, 'es_hasebe': 13226, 'es_ghost': 13227, 'es_luffy': 13228, 'es_mafia': 13229, 'es_stylish': 13230, 'es_moto': 13231, 'es_naruto': 13232, 'es_neymar2': 13233, 'es_swat': 13234, 'es_richman': 13235, 'es_gangster': 13236, 'es_squid': 13237, 'es_sonic': 13238, 'es_travis': 13239, 'es_superman': 13240, 'es_tina': 13241, 'es_yukino': 13242, 'es_patty': 13244}

def src_path(p):
    if p.startswith('SUP:'): return os.path.join(os.environ.get('SUP_SRC', 'superman'), p[4:])
    return os.path.join(EX, p)

def find_txd(dff):
    d = os.path.dirname(dff); base = os.path.splitext(os.path.basename(dff))[0].lower()
    c = glob.glob(os.path.join(glob.escape(d), '*.txd'))
    m = [x for x in c if os.path.splitext(os.path.basename(x))[0].lower() == base]
    if m: return m[0]
    if len(c) == 1: return c[0]
    raise FileNotFoundError('no txd next to ' + dff)

def load_textures(src):
    if src.startswith('PNG:'):
        return [{'name': os.path.splitext(os.path.basename(p))[0], 'mask': '', 'filter': 0x1106,
                 'image': np.asarray(Image.open(p).convert('RGBA'))}
                for p in sorted(glob.glob(os.path.join(glob.escape(os.path.join(EX, src[4:])), '*.png')))]
    return read_txd(open(src, 'rb').read())

def build(name, dff_rel, tex_src, alias):
    dff_path = src_path(dff_rel)
    dff, fixed = repair_dff(open(dff_path, 'rb').read())
    info = dff_info(dff)
    assert info['ok'] and info['tris'] > 0, name + ': model could not be read'
    assert info['tris'] <= MAX_SKIN_TRIS, '%s: %d triangles' % (name, info['tris'])
    if tex_src is None: tex_src = find_txd(dff_path)
    elif not tex_src.startswith('PNG:'): tex_src = os.path.join(EX, tex_src)
    tex = load_textures(tex_src)
    byname = {t['name'].lower(): t for t in tex}
    for miss, frm in alias.items():
        if miss.lower() not in byname and frm.lower() in byname:
            t = dict(byname[frm.lower()]); t['name'] = miss; tex.append(t); byname[miss.lower()] = t
    need = info['textures']
    missing = sorted(t for t in need if t not in byname)
    tex = [t for t in tex if t['name'].lower() in need]
    for m in missing:   # filler in the average colour of the skin's textures, not bright white
        pool = [t['image'] for t in tex] or [np.full((8, 8, 4), 128, np.uint8)]
        avg = np.mean([p[:, :, :3].reshape(-1, 3).mean(0) for p in pool], 0).astype(np.uint8)
        img = np.zeros((8, 8, 4), np.uint8); img[:, :, :3] = avg; img[:, :, 3] = 255
        tex.append({'name': m, 'mask': '', 'filter': 0x1106, 'image': img})
    txd = write_txd(tex, 512, budget=int(1.5 * 1024 * 1024))
    return dff, txd, dict(tris=info['tris'], textures=len(tex), filler=missing, repaired=fixed)

def main():
    assert FIRST_ID > 311, 'set FIRST_ID to the first id of a free range (checked against every .ide)'
    os.makedirs(OUT + '/texdb', exist_ok=True); os.makedirs(OUT + '/data', exist_ok=True)
    img = Img(IMG_IN)
    have = img.names()
    rows, report = [], []
    for i, (name, store, female, dff_rel, tex_src, alias) in enumerate(SKINS):
        assert len(name) <= 20 and name + '.dff' not in have and name + '.txd' not in have, name
        dff, txd, r = build(name, dff_rel, tex_src, alias)
        img.put(name + '.dff', dff); img.put(name + '.txd', txd)
        sid = SKIN_IDS.get(name, FIRST_ID + i)
        rows.append((sid, name, store, female))
        report.append(dict(id=sid, model=name, store=store, female=female, admin_only=name in ADMIN_ONLY,
                           dff_kb=len(dff) // 1024, txd_kb=len(txd) // 1024, **r))
        print('%5d %-12s %-20s tris %6d tex %2d %s%s' % (sid, name, store, r['tris'], r['textures'],
              'filler:' + ','.join(r['filler']) if r['filler'] else '', ' (dff repaired)' if r['repaired'] else ''))
    img.save(OUT + '/texdb/gta3.img')
    with open(OUT + '/data/peds_add.txt', 'w', newline='\r\n') as f:
        f.write('# ENDLESS custom skins (append inside the "peds" section, before "end")\n')
        for sid, name, store, female in rows:
            if female:
                f.write('%d, %s, %s, CIVFEMALE, STAT_PLAYER, woman, 1000, 0, null, 9, 9, PED_TYPE_SPC, 0, 0\n' % (sid, name, name))
            else:
                f.write('%d, %s, %s, CIVMALE, STAT_PLAYER, man, 1000, 0, null, 9, 9, PED_TYPE_SPC, 0, 0\n' % (sid, name, name))
    with open(OUT + '/endless_skins.inc', 'w', newline='\r\n') as f:
        f.write('// generated by tools/build_custom_skins.py\n')
        f.write('#define ESKIN_FIRST (%d)\n#define ESKIN_LAST  (%d)\n' % (rows[0][0], rows[-1][0]))
        f.write('enum E_ESKIN { ES_ID, ES_NAME[24], bool:ES_FEMALE, bool:ES_ADMIN }\n')
        f.write('new const ESkinList[][E_ESKIN] = {\n')
        f.write(',\n'.join('    {%d, "%s", %s, %s}' % (sid, store, 'true' if female else 'false',
                           'true' if name in ADMIN_ONLY else 'false') for sid, name, store, female in rows))
        f.write('\n};\n')
    json.dump(report, open(OUT + '/report.json', 'w'), indent=1)

if __name__ == '__main__':
    main()
