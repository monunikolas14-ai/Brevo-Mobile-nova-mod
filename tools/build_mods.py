"""Builds the new cache files: texdb/gta3.img, texdb/txd/*, data/{vehicles.ide,handling.cfg,carcols.dat,carmods.dat}."""
import os, re, glob, shutil, sys
sys.path.insert(0, os.path.dirname(__file__))
from rwtools import *

BASE = os.path.dirname(os.path.abspath(__file__))
PACK = BASE + "/src/gta5pack/300+ GTA 5 VEHICLES PACK/com.rockstargames.gtasa/files/"
OUT = BASE + "/out/cache"
EX = BASE + "/ex/"

def pngs(folder): return sorted(glob.glob(folder + '/*.png'))

# id, model to replace (from peds.ide), display name, dff, textures (txd path or png list)
SKINS = [
    (50, 'Khabib Nurmagomedov', EX + '1612890993_khabib/khabib.dff', EX + '1612890993_khabib/khabib.txd'),
    (62, 'IShowSpeed',          EX + 'ishowspeed_1756500043_443000/karakter.dff', EX + 'ishowspeed_1756500043_443000/karakter.txd'),
    (71, 'Vladimir Putin',      EX + 'vladimir-vladimirovich-putin_1687422469_857952/bmypimp.dff', pngs(EX + 'vladimir-vladimirovich-putin_1687422469_857952')),
    (83, 'R-Truth',             EX + 'r-trus-iz-wwe2k_1668582549_191015/rtruth.dff', EX + 'r-trus-iz-wwe2k_1668582549_191015/rtruth.txd'),
    (38, 'Doctor Lisa',         glob.glob(EX + 'liza*/*/SIN LENTES/*.dff')[0], glob.glob(EX + 'liza*/*/SIN LENTES/*.txd')[0]),
    (94, 'Batman',              glob.glob(EX + 'bjetmen*/*/BatmanAA.dff')[0], glob.glob(EX + 'bjetmen*/*/BatmanAA.txd')[0]),
    (99, 'Lionel Messi',        EX + 'lionel-messi_1644253911_443186/DFF/Nombre.dff', pngs(EX + 'lionel-messi_1644253911_443186/TEXTURAS')),
]
# id, display name, dff, textures, handling line (or None)
# target slot (original, unused model), name, dff, textures, handling (None = take from the slot the mod was made for), made-for slot
CARS = [
    (414, 'Alpine A524 F1', EX + '1754162079_A524/A524/hotring.dff', pngs(EX + '1754162079_A524/A524/Texture Mobile (uncompressed 32bpp)'),
     'HOTRING       800.0    1225.3   0.2    0.0 0.0 -0.5  90  0.75 2.0  0.30         5 300.0 40.0 9.0  R P   6.8   0.52 1 30.0       1.2  0.20  0.0   0.18 -0.06 0.5  0.8            0.37 0.72 95000         40002904        00200002 1 1 0', 494),
    (588, 'Batmobile',      glob.glob(EX + 'bjetmen*/*/phoenix.dff')[0], glob.glob(EX + 'bjetmen*/*/phoenix.txd')[0], None, 603),
]
SKINS += [
    (113, 'Cristiano Ronaldo', 'ex/1585142678_1585141827_cristiano-ronaldo/Cristiano Ronaldo/Cristiano_Ronaldo.dff', 'ex/1585142678_1585141827_cristiano-ronaldo/Cristiano Ronaldo/Cristiano_Ronaldo.txd'),
    (117, 'Neymar Jr', 'ex/1585318050_1585316643_neymar-jr/Neymar JR/Neymar_JR.dff', 'ex/1585318050_1585316643_neymar-jr/Neymar JR/Neymar_JR.txd'),
    (118, 'Thor', 'ex/1596181714_1589741473_thor-md/Thormd.dff', 'ex/1596181714_1589741473_thor-md/Thormd.txd'),
    (120, 'Thomas Shelby', 'ex/1638616388_thomas_shelby/thomas_shelby.dff', 'ex/1638616388_thomas_shelby/thomas_shelby.txd'),
    (132, 'Litvin', 'ex/1638617519_litvin/litvin.dff', 'ex/1638617519_litvin/litvin.txd'),
    (137, 'Spider-Man', 'ex/1639924806_1639913211_no-way-home-red-blue-suit/NWH-Red-Blue.dff', 'ex/1639924806_1639913211_no-way-home-red-blue-suit/NWH-Red-Blue.txd'),
    (142, 'MoonK', 'ex/1655667039_MOONK/moonK.dff', 'ex/1655667039_MOONK/moonk.txd'),
    (143, 'Doctor Doom', 'ex/1758134901_Doctor Doom/Doctor Doom.dff', 'ex/1758134901_Doctor Doom/Doctor Doom.txd'),
    (144, 'Akira Nishikiyama', 'ex/akira-nishikijama-yakuza-kiwami_1680642598_375850/smoke.dff', 'ex/akira-nishikijama-yakuza-kiwami_1680642598_375850/smoke.txd'),
    (146, 'Deadpool', 'ex/djedpul_1643570994_218623/GTA SA PFX2 Deadpool/PFX2Deadpool.dff', 'ex/djedpul_1643570994_218623/GTA SA PFX2 Deadpool/PFX2Deadpool.txd'),
    (147, 'David Beckham', 'ex/djevid-bekkhjem_1671398943_334127/davidcasi2.dff', 'ex/djevid-bekkhjem_1671398943_334127/davidcasi2.txd'),
    (153, 'Jack (Oggy)', 'ex/dzhek-iz-oggi-i-kukarachi_1671142364_711244/Jack from Oggy and the Cockroaches/Jack.dff', 'ex/dzhek-iz-oggi-i-kukarachi_1671142364_711244/Jack from Oggy and the Cockroaches/Jack.txd'),
    (156, 'John Cena', 'ex/dzhon-sina-mitb-2024_1722052016_12967/Cena MITB 2024 for GTA SA/JohnCv1.dff', 'ex/dzhon-sina-mitb-2024_1722052016_12967/Cena MITB 2024 for GTA SA/JohnCv1.txd'),
    (158, 'Doom Slayer', 'ex/fortnite-doom_1724603775_392072/doom1.dff', 'ex/fortnite-doom_1724603775_392072/doom1.txd'),
    (159, 'French Gangster', 'ex/gangster-iz-francii_1720701340_619697/byShirouZ #101/byShirouZFranca4.dff', 'ex/gangster-iz-francii_1720701340_619697/byShirouZ #101/byShirouZFranca4.txd'),
    (160, 'MrBeast', 'ex/jutuber-mrbeast_1706305595_544047/MrBeast/Skin/Mrbeast.dff', 'ex/jutuber-mrbeast_1706305595_544047/MrBeast/Skin/Mrbeast.txd'),
    (161, 'Hasebe', 'ex/khasebe-iz-yakuza-3_1679433329_322065/smoke.dff', 'ex/khasebe-iz-yakuza-3_1679433329_322065/smoke.txd'),
    (162, 'Ghost King', 'ex/korol-prizrak_1676927984_626689/GHOST.dff', 'ex/korol-prizrak_1676927984_626689/ghost.txd'),
    (168, 'Luffy', 'ex/luffywano_1718250766_704335/luffywano/Luffywano.dff', 'ex/luffywano_1718250766_704335/luffywano/luffywano.txd'),
    (187, 'Mafia in Black', 'ex/mafiozi-v-chernom_1648501735_862488/207.dff', 'ex/mafiozi-v-chernom_1648501735_862488/207.txd'),
    (206, 'Stylish Gangster', 'ex/modnyjj-gangster_1648501943_434218/118.dff', 'ex/modnyjj-gangster_1648501943_434218/118.txd'),
    (209, 'Moto Racer', 'ex/motogonshhik_1649668316_24835/1.dff', 'ex/motogonshhik_1649668316_24835/1.txd'),
    (212, 'Naruto', 'ex/naruto-uzumaki_1747736053_49865/NarutoBYluui.dff', 'ex/naruto-uzumaki_1747736053_49865/NarutoBYluui.txd'),
    (213, 'Neymar (Remake)', 'ex/nejjmar-remejjk_1670593589_521942/Neymar RE.dff', 'ex/nejjmar-remejjk_1670593589_521942/Neymar RE.txd'),
    (220, 'SWAT Police', 'ex/policija-svjeg-v1_1651266169_307521/Police Swag by TastyPY/lapd1.dff', 'ex/policija-svjeg-v1_1651266169_307521/Police Swag by TastyPY/lapd1.txd'),
    (221, 'Rich Man', 'ex/skin-bogacha_1641205915_503283/311-loodrive.dff', 'ex/skin-bogacha_1641205915_503283/311-loodrive.txd'),
    (222, 'Gangster', 'ex/skin-gangstera-1_1721225887_227884/byShirouZ #103/turquia1.dff', 'ex/skin-gangstera-1_1721225887_227884/byShirouZ #103/turquia1.txd'),
    (223, 'Squid Game Guard', 'ex/skin-iz-igry-v-kalmara-krug_1641204286_730170/skin_kalmara3.dff', 'ex/skin-iz-igry-v-kalmara-krug_1641204286_730170/skin_kalmara3.txd'),
    (228, 'Sonic', 'ex/sonic-iz-sonic-dream-team_1728989561_745180/Sonic_DreamTeam.dff', 'ex/sonic-iz-sonic-dream-team_1728989561_745180/Sonic_DreamTeam.txd'),
    (229, 'Travis Scott', 'ex/trjevis-skott_1668978299_132827/Travis Scott/Travis_Scott.dff', 'ex/trjevis-skott_1668978299_132827/Travis Scott/Travis_Scott.txd'),
    (53, 'Amora', 'ex/amora_1670635316_194523/[ByNatasha]/ByNatasha.dff', 'ex/amora_1670635316_194523/[ByNatasha]/ByNatasha.txd'),
    (85, 'Becca', 'ex/pukhlenkaja-bekka-vullett-iz-resident_1708428043_762216/Becca_CH/Becca_CH.dff', 'ex/pukhlenkaja-bekka-vullett-iz-resident_1708428043_762216/Becca_CH/Becca_CH.txd'),
    (88, 'Police Woman', 'ex/skin-feminina-policia_1643570052_129355/ByMalvaDonna3.dff', 'ex/skin-feminina-policia_1643570052_129355/ByMalvaDonna3.txd'),
]
CARS += [
    (483, 'Ferrari 458 Italia', 'ex/xfCsIPAJ_ferrari_458_italia_custom/blade.dff', 'ex/xfCsIPAJ_ferrari_458_italia_custom/blade.txd', 'FROM:INFERNUS', 536),
    (586, 'HD Shovelhead Chopper', 'ex/1129302667_HDShovelheadChopperv2/freeway.dff', 'ex/1129302667_HDShovelheadChopperv2/freeway.txd', None, 463),
    (581, 'Custom Freeway', 'ex/1689711196_freeway/freeway.dff', 'ex/1689711196_freeway/freeway.txd', None, 463),
    (481, 'Legnano Racing Bike', 'ex/1241607868_Bici da corsa Legnano/Bici turmac legnano v2.5 [www.gta-mod.blogspot.com]/bmx.dff', 'ex/1241607868_Bici da corsa Legnano/Bici turmac legnano v2.5 [www.gta-mod.blogspot.com]/bmx.txd', None, 481),
    (520, 'F-4J Phantom II', 'ex/f-4j-phantom-ii-showtime-100_1792617332_93805/F-4J Phantom II Showtime 100/hydra.dff', 'ex/f-4j-phantom-ii-showtime-100_1792617332_93805/F-4J Phantom II Showtime 100/hydra.txd', None, 520),
]
MAX_SKIN_TRIS, MAX_CAR_TRIS = 100000, 60000

def ide_rows(path, section_ids=True):
    rows = {}
    for l in open(path, encoding='latin-1').read().replace('\r', '').split('\n'):
        p = [x for x in re.split(r'[,\s]+', l.split('#')[0].strip()) if x]
        if len(p) > 3 and p[0].isdigit(): rows[int(p[0])] = p
    return rows

def load_textures(src):
    if isinstance(src, list):
        return [{'name': os.path.splitext(os.path.basename(p))[0], 'mask': '', 'filter': 0x1106,
                 'image': np.asarray(Image.open(p).convert('RGBA'))} for p in src]
    return read_txd(open(src, 'rb').read())

def build_model(label, dff_path, tex_src, max_tris, max_tex):
    dff, fixed = repair_dff(open(dff_path, 'rb').read())
    info = dff_info(dff)
    assert info['ok'] and info['tris'] > 0, label + ': model could not be read'
    assert info['tris'] <= max_tris, '%s: %d triangles (limit %d)' % (label, info['tris'], max_tris)
    tex = load_textures(tex_src)
    have = {t['name'].lower() for t in tex}
    missing = sorted(t for t in info['textures'] if t not in have)
    # textures the model never uses only cost memory
    tex = [t for t in tex if t['name'].lower() in info['textures']]
    heavy = '  HEAVY' if info['tris'] > 40000 else ''
    print('  %-22s tris %6d  textures %2d%s%s' % (label, info['tris'], len(tex),
          '  (protected dff repaired)' if fixed else '', '  filler: ' + ','.join(missing) if missing else '') + heavy)
    for m in missing:   # filler in the average colour of the model's textures (no bright white parts)
        pool = [t['image'] for t in tex] or [np.full((8, 8, 4), 128, np.uint8)]
        avg = np.mean([p[:, :, :3].reshape(-1, 3).mean(0) for p in pool], 0).astype(np.uint8)
        img = np.zeros((8, 8, 4), np.uint8); img[:, :, :3] = avg; img[:, :, 3] = 255
        tex.append({'name': m, 'mask': '', 'filter': 0x1106, 'image': img})
    # no mipmaps + memory budget: skins 1.5 MB, vehicles 3 MB of texture data
    return dff, write_txd(tex, max_tex, budget=int(1.5 * 1024 * 1024) if max_tris == MAX_SKIN_TRIS else 3 * 1024 * 1024)

def main():
    os.makedirs(OUT + '/texdb/txd', exist_ok=True); os.makedirs(OUT + '/data', exist_ok=True)
    img = Img(BASE + '/gta3.img')
    peds = ide_rows(BASE + '/data/peds.ide')
    vehs = ide_rows(BASE + '/data/vehicles.ide')

    changed = []
    # 2) skins
    print('Skins:')
    for sid, name, dff_path, tex in SKINS:
        model, txdname = peds[sid][1], peds[sid][2]
        cur = dff_info(img.read(model.lower() + '.dff'))['tris']
        assert cur < 4500, 'skin slot %d already holds a custom model (%d tris) - choose another slot' % (sid, cur)
        dff, txd = build_model(name, dff_path, tex, MAX_SKIN_TRIS, 512)
        img.put(model.lower() + '.dff', dff)
        img.put(txdname.lower() + '.txd', txd)

    # 3) single cars (override the pack for these ids)
    print('Cars:')
    for vid, name, dff_path, tex, handling, made_for in CARS:
        model, txdname = vehs[vid][1], vehs[vid][2]
        cur = dff_info(img.read(model.lower() + '.dff'))['tris']
        assert cur < 7000, 'vehicle slot %d already holds a custom model (%d tris) - choose another slot' % (vid, cur)
        dff, txd = build_model(name, dff_path, tex, MAX_CAR_TRIS, 512)
        img.put(model.lower() + '.dff', dff)
        img.put(txdname.lower() + '.txd', txd)

    img.save(OUT + '/texdb/gta3.img')

    # 5) data files: the new car gets the vehicles.ide line + handling of the slot it was made for
    ide_lines = open(BASE + '/data/vehicles.ide', encoding='latin-1').read().replace('\r\n', '\n').split('\n')
    raw = {}
    for i, l in enumerate(ide_lines):
        m = re.match(r'\s*(\d+)\s*,', l)
        if m: raw[int(m.group(1))] = i
    hand = open(BASE + '/data/handling.cfg', encoding='latin-1').read().replace('\r\n', '\n').split('\n')
    def hline(key):
        for i, l in enumerate(hand):
            if l.split() and l.split()[0] == key: return i
        raise KeyError(key)
    for vid, name, _, _, handling, made_for in CARS:
        tgt = [x for x in re.split(r'[,\s]+', ide_lines[raw[vid]].strip()) if x]
        src = [x for x in re.split(r'[,\s]+', ide_lines[raw[made_for]].strip()) if x]
        new = src[:]
        new[0], new[1], new[2], new[4], new[5] = tgt[0], tgt[1], tgt[2], tgt[4], tgt[5]   # id, model, txd, handling id, game name
        ide_lines[raw[vid]] = ', '.join(new)
        if handling and handling.startswith('FROM:'): src_h = hand[hline(handling[5:])].split()
        else: src_h = handling.split() if handling else hand[hline(src[4])].split()
        hand[hline(tgt[4])] = '\t'.join([tgt[4]] + src_h[1:])
        print('  slot %d (%s) now uses the settings of %d (%s)' % (vid, tgt[1], made_for, src[1]))
    open(OUT + '/data/vehicles.ide', 'w', encoding='latin-1', newline='\r\n').write('\n'.join(ide_lines))
    open(OUT + '/data/handling.cfg', 'w', encoding='latin-1', newline='\r\n').write('\n'.join(hand))
    return changed

if __name__ == '__main__':
    changed = main()
    open(OUT + '/../changed_vehicles.txt', 'w').write(','.join(map(str, changed)))
