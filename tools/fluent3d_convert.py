#!/usr/bin/env python3
"""
ENDLESS: converts Microsoft Fluent Emoji (3D style, MIT licence) into the app assets.

1. Download https://github.com/microsoft/fluentui-emoji  (Code -> Download ZIP) and unzip it.
2. pip install pillow
3. python3 tools/fluent3d_convert.py <path to fluentui-emoji-main> app/src/main/assets/fluent3d

Output:
  <codepoints>.png   72x72 pictures, name = lower-case hex joined with "_" (FE0F removed)
  index.txt          "<codepoints>\t<name>"   (names are the :codes: sent through the server)
  LICENSE.txt        MIT licence of Fluent Emoji (keep it in the APK)

About 1 900 pictures, ~12 MB. Use --size 56 for a smaller APK.
"""
import argparse, json, os, re, shutil, sys
from PIL import Image

TONES = ["Default", "Light", "Medium-Light", "Medium", "Medium-Dark", "Dark"]


def key_of(unicode_str):
    parts = [p.lower() for p in unicode_str.replace("-", " ").split() if p.lower() != "fe0f"]
    return "_".join(parts)


def name_of(cldr):
    n = re.sub(r"[^a-z0-9+]+", "_", cldr.lower()).strip("_")
    return n[:40]


def find_3d(folder):
    d = os.path.join(folder, "3D")
    if os.path.isdir(d):
        for f in os.listdir(d):
            if f.lower().endswith(".png"):
                return os.path.join(d, f)
    return None


def save(src, dst, size):
    img = Image.open(src).convert("RGBA")
    img.thumbnail((size, size), Image.LANCZOS)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.paste(img, ((size - img.width) // 2, (size - img.height) // 2), img)
    canvas.save(dst, "PNG", optimize=True)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("repo")
    ap.add_argument("out")
    ap.add_argument("--size", type=int, default=72)
    a = ap.parse_args()

    assets = os.path.join(a.repo, "assets")
    if not os.path.isdir(assets):
        sys.exit("assets/ not found in " + a.repo)
    os.makedirs(a.out, exist_ok=True)

    index, count = [], 0
    for name in sorted(os.listdir(assets)):
        folder = os.path.join(assets, name)
        meta_path = os.path.join(folder, "metadata.json")
        if not os.path.isfile(meta_path):
            continue
        meta = json.load(open(meta_path, encoding="utf-8"))
        base = name_of(meta.get("cldr", name))
        uni = meta.get("unicode")
        if not uni:
            continue

        png = find_3d(folder)
        if png:  # emoji without skin tones
            k = key_of(uni)
            save(png, os.path.join(a.out, k + ".png"), a.size)
            index.append((k, base)); count += 1
            continue

        # emoji with skin tones: Default/3D, Light/3D, ...
        tones = meta.get("unicodeSkintones") or []
        for i, tone in enumerate(TONES):
            png = find_3d(os.path.join(folder, tone))
            if not png:
                continue
            k = key_of(uni) if i == 0 else (key_of(tones[i]) if i < len(tones) else None)
            if not k:
                continue
            save(png, os.path.join(a.out, k + ".png"), a.size)
            index.append((k, base if i == 0 else f"{base}_tone{i}")); count += 1

    with open(os.path.join(a.out, "index.txt"), "w", encoding="utf-8") as f:
        for k, n in index:
            f.write(f"{k}\t{n}\n")
    lic = os.path.join(a.repo, "LICENSE")
    if os.path.isfile(lic):
        shutil.copy(lic, os.path.join(a.out, "LICENSE.txt"))
    print(f"done: {count} emoji -> {a.out}")


if __name__ == "__main__":
    main()
