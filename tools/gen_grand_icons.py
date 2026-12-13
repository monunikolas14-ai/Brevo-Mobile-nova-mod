#!/usr/bin/env python3
"""
Generates the Grand-Mobile style HUD icons for ENDLESS MOBILE.

  * res/drawable-nodpi/grx_ic_*.png              white icons used by the Java HUD
  * cpp/multiplayer/game/Widgets/GrandWidgetIcons.h   glass buttons (circle + icon)
                                                  embedded as PNG for the native GTA buttons

Run:  python3 tools/gen_grand_icons.py   (needs Pillow)
"""
import os, io, math
from PIL import Image, ImageDraw, ImageFont, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res/drawable-nodpi")
HDR = os.path.join(ROOT, "app/src/main/cpp/multiplayer/game/Widgets/GrandWidgetIcons.h")
S = 512                     # draw size (supersampled)
W = (255, 255, 255, 255)
CLR = (0, 0, 0, 0)

def font(sz):
    for p in ["/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
              "/usr/share/fonts/truetype/google-fonts/Poppins-Bold.ttf"]:
        if os.path.exists(p):
            return ImageFont.truetype(p, sz)
    return ImageFont.load_default()

def canvas():
    im = Image.new("RGBA", (S, S), CLR)
    return im, ImageDraw.Draw(im)

def cut(im, shape_fn):
    """erase (make transparent) with a shape: shape_fn(draw) draws in white on a mask"""
    m = Image.new("L", im.size, 0)
    shape_fn(ImageDraw.Draw(m))
    a = im.getchannel("A")
    a = Image.composite(Image.new("L", im.size, 0), a, m)
    im.putalpha(a)

def text_center(d, txt, sz, y=None, fill=W):
    f = font(sz)
    b = d.textbbox((0, 0), txt, font=f)
    w, h = b[2] - b[0], b[3] - b[1]
    yy = (S - h) / 2 - b[1] if y is None else y
    d.text(((S - w) / 2 - b[0], yy), txt, font=f, fill=fill)

# ----------------------------------------------------------------- icons
def ic_fist():
    im, d = canvas()
    # four fingers
    for i in range(4):
        x = 120 + i * 70
        d.rounded_rectangle([x, 120, x + 62, 260], 30, fill=W)
    # palm
    d.rounded_rectangle([118, 210, 398, 400], 60, fill=W)
    # thumb
    d.rounded_rectangle([60, 230, 250, 300], 34, fill=W)
    # finger gaps
    cut(im, lambda m: [m.line([(120 + i * 70 - 4, 150), (120 + i * 70 - 4, 250)], fill=255, width=10) for i in range(1, 4)])
    cut(im, lambda m: m.line([(110, 312), (260, 312)], fill=255, width=12))
    return im

def ic_target():
    im, d = canvas()
    d.ellipse([110, 110, 402, 402], outline=W, width=34)
    d.ellipse([226, 226, 286, 286], fill=W)
    for (a, b) in [((256, 50), (256, 170)), ((256, 342), (256, 462)), ((50, 256), (170, 256)), ((342, 256), (462, 256))]:
        d.line([a, b], fill=W, width=34)
    return im

def ic_sprint():
    im, d = canvas()
    d.ellipse([300, 50, 380, 130], fill=W)                      # head
    w = 44
    d.line([(300, 160), (240, 290)], fill=W, width=w + 14)       # body
    d.line([(300, 160), (380, 210), (440, 180)], fill=W, width=w, joint="curve")    # front arm
    d.line([(300, 160), (220, 170), (170, 230)], fill=W, width=w, joint="curve")    # back arm
    d.line([(240, 290), (330, 350), (310, 450)], fill=W, width=w, joint="curve")    # front leg
    d.line([(240, 290), (180, 380), (80, 390)], fill=W, width=w, joint="curve")     # back leg
    for p in [(300, 160), (240, 290), (380, 210), (220, 170), (330, 350), (180, 380)]:
        d.ellipse([p[0] - w / 2, p[1] - w / 2, p[0] + w / 2, p[1] + w / 2], fill=W)
    return im

def ic_car_enter():
    im, d = canvas()
    # car front view
    d.polygon([(130, 110), (382, 110), (430, 230), (82, 230)], fill=W)
    d.rounded_rectangle([50, 210, 462, 350], 40, fill=W)
    d.rounded_rectangle([80, 330, 150, 400], 18, fill=W)
    d.rounded_rectangle([362, 330, 432, 400], 18, fill=W)
    cut(im, lambda m: (m.polygon([(160, 140), (352, 140), (385, 215), (127, 215)], fill=255),
                       m.ellipse([90, 250, 160, 310], fill=255), m.ellipse([352, 250, 422, 310], fill=255)))
    # door arrow
    d.polygon([(256, 420), (316, 470), (196, 470)], fill=W)
    return im

def ic_passenger():
    im, d = canvas()
    # seat
    d.rounded_rectangle([170, 80, 280, 330], 40, fill=W)
    d.rounded_rectangle([170, 290, 400, 380], 40, fill=W)
    d.rounded_rectangle([330, 380, 370, 460], 15, fill=W)
    d.ellipse([200, 30, 260, 90], fill=W)
    return im

def ic_pedal(tall=True):
    im, d = canvas()
    if tall:
        box = [176, 50, 336, 462]; n = 7
    else:
        box = [116, 140, 396, 400]; n = 5
    d.rounded_rectangle(box, 40, fill=W)
    x0, y0, x1, y1 = box
    step = (y1 - y0 - 60) / (n - 1)
    def grooves(m):
        for i in range(n):
            y = y0 + 30 + i * step
            m.rounded_rectangle([x0 + 30, y - 9, x1 - 30, y + 9], 9, fill=255)
    cut(im, grooves)
    return im

def ic_handbrake():
    im, d = canvas()
    d.ellipse([136, 136, 376, 376], outline=W, width=30)
    d.arc([50, 70, 220, 440], 120, 240, fill=W, width=30)
    d.arc([292, 70, 462, 440], -60, 60, fill=W, width=30)
    text_center(d, "P", 170)
    return im

def ic_horn():
    im, d = canvas()
    d.polygon([(90, 200), (200, 200), (380, 90), (380, 420), (200, 310), (90, 310)], fill=W)
    d.rounded_rectangle([60, 190, 130, 320], 20, fill=W)
    d.rectangle([170, 310, 230, 420], fill=W)
    return im

def ic_camera():
    im, d = canvas()
    d.rounded_rectangle([60, 150, 452, 410], 50, fill=W)
    d.rounded_rectangle([170, 100, 330, 170], 25, fill=W)
    cut(im, lambda m: m.ellipse([176, 196, 336, 356], fill=255))
    d.ellipse([206, 226, 306, 326], fill=W)
    return im

def ic_swim():
    im, d = canvas()
    for k, y in enumerate([200, 290, 380]):
        pts = [(x, y + 30 * math.sin((x - 60) / 70.0)) for x in range(60, 455, 6)]
        d.line(pts, fill=W, width=34, joint="curve")
    d.ellipse([320, 60, 400, 140], fill=W)
    return im

def ic_dive():
    im, d = canvas()
    pts = [(x, 140 + 26 * math.sin((x - 60) / 60.0)) for x in range(60, 455, 6)]
    d.line(pts, fill=W, width=30, joint="curve")
    d.line([(256, 210), (256, 380)], fill=W, width=40)
    d.polygon([(176, 360), (336, 360), (256, 460)], fill=W)
    return im

def ic_crouch():
    im, d = canvas()
    d.ellipse([220, 60, 300, 140], fill=W)
    w = 46
    d.line([(250, 170), (220, 290)], fill=W, width=w + 10)
    d.line([(220, 290), (330, 330), (300, 440)], fill=W, width=w, joint="curve")
    d.line([(220, 290), (150, 380), (220, 440)], fill=W, width=w, joint="curve")
    d.line([(250, 180), (330, 250)], fill=W, width=w)
    for p in [(250, 170), (220, 290), (330, 330), (150, 380)]:
        d.ellipse([p[0] - w / 2, p[1] - w / 2, p[0] + w / 2, p[1] + w / 2], fill=W)
    return im

def ic_nitro():
    im, d = canvas()
    d.rounded_rectangle([176, 120, 336, 460], 60, fill=W)
    d.rounded_rectangle([216, 60, 296, 130], 20, fill=W)
    cut(im, lambda m: m.text((206, 210), "N", font=font(150), fill=255))
    return im

def ic_swap():
    im, d = canvas()
    d.arc([100, 100, 412, 412], 200, 340, fill=W, width=40)
    d.arc([100, 100, 412, 412], 20, 160, fill=W, width=40)
    d.polygon([(370, 150), (450, 220), (340, 250)], fill=W)
    d.polygon([(142, 362), (62, 292), (172, 262)], fill=W)
    return im

# ---- java HUD icons
def ic_menu():
    im, d = canvas()
    for (x, y) in [(90, 90), (276, 90), (90, 276), (276, 276)]:
        d.rounded_rectangle([x, y, x + 146, y + 146], 34, fill=W)
    return im

def ic_backpack():
    im, d = canvas()
    d.rounded_rectangle([110, 120, 402, 460], 80, fill=W)
    d.rounded_rectangle([190, 50, 322, 150], 40, outline=W, width=30)
    cut(im, lambda m: m.rounded_rectangle([170, 300, 342, 400], 25, fill=255))
    d.rounded_rectangle([200, 325, 312, 375], 15, fill=W)
    cut(im, lambda m: m.line([(150, 260), (362, 260)], fill=255, width=20))
    return im

def ic_bag():
    im, d = canvas()
    d.rounded_rectangle([90, 170, 422, 460], 50, fill=W)
    d.arc([170, 60, 342, 260], 180, 360, fill=W, width=34)
    cut(im, lambda m: (m.ellipse([165, 210, 205, 250], fill=255), m.ellipse([307, 210, 347, 250], fill=255)))
    return im

def ic_star():
    im, d = canvas()
    cx, cy, R, r = 256, 270, 210, 95
    pts = []
    for i in range(10):
        a = -math.pi / 2 + i * math.pi / 5
        rr = R if i % 2 == 0 else r
        pts.append((cx + rr * math.cos(a), cy + rr * math.sin(a)))
    d.polygon(pts, fill=W)
    return im

def ic_help():
    im, d = canvas()
    d.ellipse([60, 60, 452, 452], outline=W, width=34)
    text_center(d, "?", 260)
    return im

def ic_tasks():
    im, d = canvas()
    d.rounded_rectangle([100, 90, 412, 470], 50, fill=W)
    d.rounded_rectangle([180, 50, 332, 130], 25, fill=W)
    def lines(m):
        for y in [210, 290, 370]:
            m.rounded_rectangle([160, y - 14, 352, y + 14], 14, fill=255)
    cut(im, lines)
    return im

def ic_chat():
    im, d = canvas()
    d.rounded_rectangle([60, 80, 452, 370], 90, fill=W)
    d.polygon([(120, 330), (200, 360), (110, 450)], fill=W)
    cut(im, lambda m: [m.ellipse([x - 28, 197, x + 28, 253], fill=255) for x in (160, 256, 352)])
    return im

def ic_send():
    im, d = canvas()
    d.polygon([(70, 80), (460, 256), (70, 432), (130, 256)], fill=W)
    return im

def ic_up():
    im, d = canvas()
    d.polygon([(256, 110), (440, 380), (72, 380)], fill=W)
    return im

def ic_down():
    return ic_up().transpose(Image.FLIP_TOP_BOTTOM)

def ic_turn_left():
    im, d = canvas()
    d.polygon([(60, 256), (250, 90), (250, 190), (450, 190), (450, 322), (250, 322), (250, 422)], fill=W)
    return im

def ic_turn_right():
    return ic_turn_left().transpose(Image.FLIP_LEFT_RIGHT)

def ic_hazard():
    im, d = canvas()
    d.polygon([(256, 60), (470, 440), (42, 440)], fill=W)
    cut(im, lambda m: m.polygon([(256, 170), (380, 390), (132, 390)], fill=255))
    d.polygon([(256, 235), (322, 352), (190, 352)], fill=W)
    return im

def ic_engine():
    im, d = canvas()
    d.arc([90, 100, 422, 432], -55, 235, fill=W, width=42)
    d.rounded_rectangle([235, 50, 277, 250], 21, fill=W)
    return im

def ic_lock():
    im, d = canvas()
    d.rounded_rectangle([110, 220, 402, 460], 50, fill=W)
    d.arc([160, 60, 352, 330], 180, 360, fill=W, width=44)
    d.line([(182, 200), (182, 240)], fill=W, width=44)
    d.line([(330, 200), (330, 240)], fill=W, width=44)
    cut(im, lambda m: (m.ellipse([226, 290, 286, 350], fill=255), m.rectangle([244, 330, 268, 400], fill=255)))
    return im

def ic_unlock():
    im, d = canvas()
    d.rounded_rectangle([110, 220, 402, 460], 50, fill=W)
    d.arc([160, 40, 352, 310], 180, 330, fill=W, width=44)
    d.line([(182, 180), (182, 240)], fill=W, width=44)
    cut(im, lambda m: (m.ellipse([226, 290, 286, 350], fill=255), m.rectangle([244, 330, 268, 400], fill=255)))
    return im

def ic_fm():
    im, d = canvas()
    text_center(d, "FM", 230)
    return im

def ic_light():
    im, d = canvas()
    # "D" shaped lamp with beams on the left (headlights)
    d.pieslice([150, 100, 470, 420], -90, 90, fill=W)
    d.rectangle([250, 100, 312, 420], fill=W)
    cut(im, lambda m: m.pieslice([200, 150, 420, 370], -90, 90, fill=255))
    d.rectangle([250, 100, 290, 420], fill=W)
    for y in [140, 220, 300, 380]:
        d.line([(50, y), (190, y)], fill=W, width=34)
    return im

def ic_fuel():
    im, d = canvas()
    d.rounded_rectangle([90, 70, 320, 460], 30, fill=W)
    cut(im, lambda m: m.rounded_rectangle([130, 110, 280, 220], 15, fill=255))
    d.line([(320, 200), (390, 250), (390, 400), (430, 400), (430, 160), (370, 110)], fill=W, width=28, joint="curve")
    return im

def ic_carhp():
    im, d = canvas()
    # wrench
    d.line([(130, 380), (330, 180)], fill=W, width=70)
    d.ellipse([280, 70, 450, 240], fill=W)
    cut(im, lambda m: m.polygon([(360, 60), (460, 60), (460, 160), (370, 160)], fill=255))
    d.ellipse([90, 340, 170, 420], fill=W)
    return im

def ic_key():
    im, d = canvas()
    d.ellipse([60, 150, 260, 350], fill=W)
    cut(im, lambda m: m.ellipse([120, 210, 200, 290], fill=255))
    d.rectangle([240, 225, 460, 285], fill=W)
    d.rectangle([380, 285, 420, 350], fill=W)
    d.rectangle([320, 285, 355, 330], fill=W)
    return im

def ic_warning():
    im, d = canvas()
    d.ellipse([60, 60, 452, 452], outline=W, width=34)
    d.rounded_rectangle([231, 130, 281, 300], 22, fill=W)
    d.ellipse([228, 330, 284, 386], fill=W)
    return im

def ic_door():
    im, d = canvas()
    d.polygon([(110, 230), (240, 80), (420, 80), (420, 450), (110, 450)], fill=W)
    cut(im, lambda m: m.polygon([(170, 230), (260, 130), (380, 130), (380, 230)], fill=255))
    d.rounded_rectangle([300, 270, 380, 300], 12, fill=(0, 0, 0, 0))
    cut(im, lambda m: m.rounded_rectangle([300, 270, 380, 300], 12, fill=255))
    return im

def ic_steering():
    im, d = canvas()
    d.ellipse([60, 60, 452, 452], outline=W, width=40)
    d.ellipse([206, 206, 306, 306], fill=W)
    d.line([(80, 230), (430, 230)], fill=W, width=40)
    d.line([(256, 256), (256, 440)], fill=W, width=40)
    return im


def ic_fire():
    """ENDLESS: fire button for firearms - a bullet with a muzzle burst"""
    im = Image.new("RGBA", (S, S), CLR)
    b = Image.new("RGBA", (S, S), CLR)
    d = ImageDraw.Draw(b)
    # bullet (vertical), rotated afterwards
    d.rounded_rectangle([206, 200, 306, 430], 14, fill=W)          # case
    d.ellipse([206, 110, 306, 290], fill=W)                         # tip
    d.rectangle([196, 410, 316, 440], fill=W)                       # rim
    cut(b, lambda m: m.line([(206, 300), (306, 300)], fill=255, width=14))
    b = b.rotate(-40, resample=Image.BICUBIC, center=(256, 256))
    im = Image.alpha_composite(im, b)
    d = ImageDraw.Draw(im)
    # burst lines at the tip
    for (a, c) in [((372, 70), (404, 30)), ((420, 132), (476, 120)), ((330, 52), (330, 8))]:
        d.line([a, c], fill=W, width=26)
    return im


# ---- ENDLESS: extra game buttons (premium quick actions)
def ic_phone():
    im, d = canvas()
    d.rounded_rectangle([150, 40, 362, 472], 50, fill=W)
    cut(im, lambda m: m.rounded_rectangle([178, 100, 334, 390], 14, fill=255))
    cut(im, lambda m: m.rounded_rectangle([226, 60, 286, 76], 8, fill=255))
    cut(im, lambda m: m.ellipse([236, 408, 276, 448], fill=255))
    return im

def ic_anim():
    """dancing figure (emotes / animations)"""
    im, d = canvas()
    d.ellipse([216, 40, 296, 120], fill=W)
    w = 44
    d.line([(256, 150), (246, 300)], fill=W, width=w + 12)
    d.line([(256, 160), (360, 110), (420, 50)], fill=W, width=w, joint="curve")
    d.line([(256, 170), (160, 230), (110, 190)], fill=W, width=w, joint="curve")
    d.line([(246, 300), (330, 380), (380, 460)], fill=W, width=w, joint="curve")
    d.line([(246, 300), (190, 390), (120, 430)], fill=W, width=w, joint="curve")
    for p in [(256, 160), (246, 300), (360, 110), (160, 230), (330, 380), (190, 390)]:
        d.ellipse([p[0] - w / 2, p[1] - w / 2, p[0] + w / 2, p[1] + w / 2], fill=W)
    return im

def ic_siren():
    im, d = canvas()
    d.rounded_rectangle([100, 380, 412, 450], 20, fill=W)               # base
    d.pieslice([140, 150, 372, 470], 180, 360, fill=W)                  # dome
    d.rectangle([140, 300, 372, 390], fill=W)
    cut(im, lambda m: m.rounded_rectangle([200, 250, 240, 360], 20, fill=255))   # shine
    for (a, b) in [((256, 120), (256, 40)), ((150, 160), (95, 105)), ((362, 160), (417, 105)),
                   ((100, 260), (30, 250)), ((412, 260), (482, 250))]:
        d.line([a, b], fill=W, width=30)
    return im

def ic_mic():
    im, d = canvas()
    d.rounded_rectangle([186, 40, 326, 310], 70, fill=W)
    d.arc([126, 140, 386, 380], 0, 180, fill=W, width=34)
    d.line([(256, 380), (256, 450)], fill=W, width=34)
    d.rounded_rectangle([166, 434, 346, 468], 17, fill=W)
    return im


# ---- ENDLESS premium: Font Awesome Free solid glyphs (res/font/fa_solid.ttf, SIL OFL 1.1 / CC BY 4.0)
FA_FONT = os.path.join(ROOT, "app/src/main/res/font/fa_solid.ttf")

def fa(cp, scale=0.86):
    """one Font Awesome glyph, white, centred on its ink box in the S x S canvas"""
    def make():
        im, d = canvas()
        f = ImageFont.truetype(FA_FONT, int(S * scale))
        ch = chr(cp)
        b = d.textbbox((0, 0), ch, font=f)
        w, h = b[2] - b[0], b[3] - b[1]
        k = min(1.0, (S * 0.92) / max(w, h))
        if k < 1.0:
            f = ImageFont.truetype(FA_FONT, int(S * scale * k)); b = d.textbbox((0, 0), ch, font=f); w, h = b[2] - b[0], b[3] - b[1]
        d.text(((S - w) / 2 - b[0], (S - h) / 2 - b[1]), ch, font=f, fill=W)
        return im
    return make

FA = {   # icon name -> glyph (anything not listed keeps its hand-drawn version)
    "fist": 0x270a, "target": 0xf05b, "sprint": 0xf70c, "enter_car": 0xf1b9, "passenger": 0xf5e4,
    "handbrake": 0xf540, "horn": 0xf0a1, "camera": 0xf030, "swim": 0xf5c4, "dive": 0xf773,
    "nitro": 0xf7e4, "swap": 0xf021, "fire": 0xe19b, "mic": 0xf130,
    "menu": 0xf58d, "backpack": 0xf290, "bag": 0xf290, "star": 0xf005, "help": 0xf059, "tasks": 0xf46d,
    "chat": 0xf075, "send": 0xf1d8, "up": 0xf0d8, "down": 0xf0d7, "turn_left": 0xf060, "turn_right": 0xf061,
    "hazard": 0xf071, "engine": 0xf011, "lock": 0xf023, "unlock": 0xf09c, "fm": 0xf8d7, "light": 0xf0eb,
    "fuel": 0xf52f, "carhp": 0xf0ad, "key": 0xf084, "warning": 0xf06a, "door": 0xf52b,
    "phone": 0xf3cd, "anim": 0xf630,
}

# ----------------------------------------------------------------- output
def down(im, size):
    return im.resize((size, size), Image.LANCZOS)

# ENDLESS PURPLE THEME: solid dark-violet disc, violet -> fuchsia gradient rim, soft inner glow, bold white icon.
ACCENT_A = (124, 58, 237)    # #7C3AED
ACCENT_B = (224, 75, 240)    # #E04BF0

def _ring_gradient(big, pad, width):
    """ring whose colour runs from ACCENT_A (top-left) to ACCENT_B (bottom-right)"""
    g = Image.new("RGBA", (big, big), CLR)
    px = g.load()
    for y in range(0, big, 2):
        for x in range(0, big, 2):
            t = (x + y) / (2.0 * big)
            c = tuple(int(ACCENT_A[i] * (1 - t) + ACCENT_B[i] * t) for i in range(3)) + (255,)
            px[x, y] = c
            if x + 1 < big: px[x + 1, y] = c
            if y + 1 < big:
                px[x, y + 1] = c
                if x + 1 < big: px[x + 1, y + 1] = c
    m = Image.new("L", (big, big), 0)
    ImageDraw.Draw(m).ellipse([pad, pad, big - pad, big - pad], outline=255, width=width)
    g.putalpha(m)
    return g

def glass_button(icon, size=192, icon_scale=0.50, hot=False):
    big = 4 * size
    base = Image.new("RGBA", (big, big), CLR)
    d = ImageDraw.Draw(base)
    pad = big * 0.045
    # body: dark violet (hot = main action button, e.g. FIRE: brighter violet body)
    body = (70, 28, 128, 215) if hot else (22, 14, 38, 190)
    d.ellipse([pad, pad, big - pad, big - pad], fill=body)
    # inner glow from the bottom
    glow = Image.new("RGBA", (big, big), CLR)
    gd = ImageDraw.Draw(glow)
    gd.ellipse([big * 0.18, big * 0.50, big * 0.82, big * 1.05], fill=ACCENT_B + ((60 if hot else 0),))
    glow = glow.filter(ImageFilter.GaussianBlur(big * 0.08))
    m = Image.new("L", (big, big), 0)
    ImageDraw.Draw(m).ellipse([pad, pad, big - pad, big - pad], fill=255)
    glow.putalpha(Image.composite(glow.getchannel("A"), Image.new("L", (big, big), 0), m))
    base = Image.alpha_composite(base, glow)
    # soft top highlight
    hl = Image.new("RGBA", (big, big), CLR)
    hd = ImageDraw.Draw(hl)
    hd.ellipse([pad * 2.4, pad * 1.5, big - pad * 2.4, big * 0.58], fill=(255, 255, 255, 0))   # flat: no gloss
    hl = hl.filter(ImageFilter.GaussianBlur(big * 0.03))
    hl.putalpha(Image.composite(hl.getchannel("A"), Image.new("L", (big, big), 0), m))
    base = Image.alpha_composite(base, hl)
    # gradient rim
    base = Image.alpha_composite(base, _ring_gradient(big, pad, int(big * (0.030 if hot else 0.022))))
    # icon (with a faint purple shadow so it reads on bright ground)
    isz = int(big * icon_scale)
    ic = icon.resize((isz, isz), Image.LANCZOS)
    off = (big - isz) // 2
    sh = Image.new("RGBA", (big, big), CLR)
    shadow = Image.new("RGBA", ic.size, (40, 10, 70, 255)); shadow.putalpha(ic.getchannel("A").point(lambda a: a * 0.6))
    sh.paste(shadow, (off, off + int(big * 0.012)), shadow)
    sh = sh.filter(ImageFilter.GaussianBlur(big * 0.01))
    base = Image.alpha_composite(base, sh)
    layer = Image.new("RGBA", (big, big), CLR)
    layer.paste(ic, (off, off), ic)
    base = Image.alpha_composite(base, layer)
    return down(base, size)

JAVA_ICONS = {
    "menu": ic_menu, "backpack": ic_backpack, "bag": ic_bag, "star": ic_star, "help": ic_help,
    "tasks": ic_tasks, "chat": ic_chat, "send": ic_send, "up": ic_up, "down": ic_down,
    "turn_left": ic_turn_left, "turn_right": ic_turn_right, "hazard": ic_hazard, "engine": ic_engine,
    "lock": ic_lock, "unlock": ic_unlock, "fm": ic_fm, "light": ic_light, "fuel": ic_fuel,
    "carhp": ic_carhp, "key": ic_key, "warning": ic_warning, "door": ic_door, "fist": ic_fist,
    "phone": ic_phone, "anim": ic_anim, "siren": ic_siren, "mic": ic_mic,
}

NATIVE_ICONS = [  # (C name, draw fn, icon scale)
    ("fist", ic_fist, 0.50), ("target", ic_target, 0.50), ("sprint", ic_sprint, 0.52),
    ("enter_car", ic_car_enter, 0.56), ("passenger", ic_passenger, 0.48),
    ("gas", lambda: ic_pedal(True), 0.56), ("brake", lambda: ic_pedal(False), 0.56),
    ("handbrake", ic_handbrake, 0.54), ("horn", ic_horn, 0.50), ("camera", ic_camera, 0.48),
    ("swim", ic_swim, 0.52), ("dive", ic_dive, 0.52), ("crouch", ic_crouch, 0.52),
    ("nitro", ic_nitro, 0.50), ("swap", ic_swap, 0.50), ("steering", ic_steering, 0.52),
    ("fire", ic_fire, 0.64),   # ENDLESS: appended last so existing ids do not change
    ("mic", ic_mic, 0.50),     # ENDLESS: voice chat push-to-talk (WIDGET_PHONE), appended last
]

NATIVE_SIZE = 256  # must be a power of two: GTA rounds other sizes DOWN (192 -> 128) and the buttons were cut off

def main():
    import sys
    os.makedirs(RES, exist_ok=True)
    if "--native-only" not in sys.argv:
        for name, fn in JAVA_ICONS.items():
            if name in FA: fn = fa(FA[name])
            down(fn(), 96).save(os.path.join(RES, f"grx_ic_{name}.png"), optimize=True)

    out = ["// AUTO-GENERATED by tools/gen_grand_icons.py - do not edit by hand.",
           f"// Grand Mobile style glass buttons ({NATIVE_SIZE}x{NATIVE_SIZE} PNG, power of two) for the native GTA touch widgets.",
           "#pragma once", "#include <cstddef>", ""]
    table = []
    for name, fn, sc in NATIVE_ICONS:
        if name in FA: fn, sc = fa(FA[name]), 0.46
        im = glass_button(fn(), NATIVE_SIZE, min(sc * 1.2, 0.74), hot=(name in ("fire", "target")))
        if "--preview" in sys.argv: im.save(os.path.join(ROOT, f"tools/preview_native_{name}.png"))
        buf = io.BytesIO(); im.save(buf, "PNG", optimize=True)
        data = buf.getvalue()
        hexs = ",".join(f"0x{b:02x}" for b in data)
        lines = [hexs[i:i + 120] for i in range(0, len(hexs), 120)]
        # break on commas
        out.append(f"static const unsigned char grx_png_{name}[] = {{")
        chunk = []
        for i, b in enumerate(data):
            chunk.append(f"0x{b:02x}")
            if len(chunk) == 20:
                out.append("    " + ",".join(chunk) + ","); chunk = []
        if chunk: out.append("    " + ",".join(chunk) + ",")
        out.append("};")
        table.append(name)
        # im.save(f"preview_native_{name}.png")
    out.append("")
    out.append("enum eGrxIcon {")
    for n in table: out.append(f"    GRX_ICON_{n.upper()},")
    out.append("    GRX_ICON_COUNT")
    out.append("};")
    out.append("")
    out.append("struct GrxIconData { const unsigned char* data; size_t size; };")
    out.append("static const GrxIconData g_GrxIconData[GRX_ICON_COUNT] = {")
    for n in table: out.append(f"    {{ grx_png_{n}, sizeof(grx_png_{n}) }},")
    out.append("};")
    with open(HDR, "w") as f: f.write("\n".join(out) + "\n")
    print("ok", len(JAVA_ICONS), "java icons,", len(table), "native buttons")

if __name__ == "__main__":
    main()
