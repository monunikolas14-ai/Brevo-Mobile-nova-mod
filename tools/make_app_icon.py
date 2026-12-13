from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageChops
import random, math
S = 2048
random.seed(7)
FB = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

def lin_grad(size, c1, c2, vertical=True):
    w, h = size
    g = Image.new("RGBA", size)
    d = ImageDraw.Draw(g)
    n = h if vertical else w
    for i in range(n):
        t = i / max(1, n - 1)
        c = tuple(int(c1[k] + (c2[k] - c1[k]) * t) for k in range(4))
        if vertical: d.line([(0, i), (w, i)], fill=c)
        else: d.line([(i, 0), (i, h)], fill=c)
    return g

def shape(fn):
    m = Image.new("L", (S, S), 0); fn(ImageDraw.Draw(m)); return m

def paint(base, mask, c1, c2, box=None):
    x0, y0, x1, y1 = box or mask.getbbox()
    g = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    g.paste(lin_grad((x1 - x0, y1 - y0), c1, c2), (x0, y0))
    layer = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    layer.paste(g, (0, 0), mask)
    return Image.alpha_composite(base, layer)

def rim(base, mask, color, dx, dy, width=10, blur=6):
    shifted = ImageChops.offset(mask, dx, dy)
    edge = ImageChops.subtract(mask, shifted)
    edge = edge.filter(ImageFilter.MaxFilter(3)).filter(ImageFilter.GaussianBlur(blur))
    layer = Image.new("RGBA", (S, S), color)
    layer.putalpha(edge)
    return Image.alpha_composite(base, layer)

def glow(base, mask, color, blur):
    m = mask.filter(ImageFilter.GaussianBlur(blur))
    layer = Image.new("RGBA", (S, S), color); layer.putalpha(m)
    return Image.alpha_composite(base, layer)

# ---------------- background: purple night sky + city
img = lin_grad((S, S), (24, 8, 52, 255), (76, 29, 149, 255))
# big soft glow behind the characters
gl = shape(lambda d: d.ellipse([480, 380, 1580, 1480], fill=255))
img = glow(img, gl, (168, 85, 247, 170), 160)
# moon-ish halo
img = glow(img, shape(lambda d: d.ellipse([1380, 260, 1640, 520], fill=255)), (233, 213, 255, 110), 60)

# skyline
city = Image.new("RGBA", (S, S), (0, 0, 0, 0)); cd = ImageDraw.Draw(city)
x = 0
while x < S:
    w = random.randint(90, 190); h = random.randint(380, 900)
    top = 1500 - h + random.randint(0, 120)
    cd.rectangle([x, top, x + w, S], fill=(20, 8, 44, 255))
    for wy in range(top + 30, S, 46):
        for wx in range(x + 18, x + w - 18, 38):
            if random.random() < 0.33:
                col = random.choice([(250, 204, 21), (196, 181, 253), (244, 114, 182), (255, 237, 180)])
                cd.rectangle([wx, wy, wx + 16, wy + 22], fill=col + (200,))
    x += w + random.randint(4, 20)
img = Image.alpha_composite(img, city)
# haze over the city so the characters pop
img = Image.alpha_composite(img, lin_grad((S, S), (24, 8, 52, 0), (24, 8, 52, 150)))

# ---------------- GIRL (behind, right)
gx = 1250
hair_back = shape(lambda d: (d.ellipse([gx - 175, 520, gx + 175, 900], fill=255),
                             d.rounded_rectangle([gx - 185, 700, gx + 185, 1260], 140, fill=255)))
img = paint(img, hair_back, (92, 46, 30, 255), (40, 18, 14, 255))
g_torso = shape(lambda d: d.rounded_rectangle([gx - 300, 1000, gx + 300, 2400], 230, fill=255))
img = paint(img, g_torso, (219, 39, 119, 255), (88, 14, 60, 255))
g_neck = shape(lambda d: d.rounded_rectangle([gx - 52, 860, gx + 52, 1060], 40, fill=255))
img = paint(img, g_neck, (226, 170, 140, 255), (150, 98, 78, 255))
g_head = shape(lambda d: d.ellipse([gx - 120, 590, gx + 120, 900], fill=255))
img = paint(img, g_head, (238, 190, 160, 255), (176, 118, 92, 255))
# face shading (light from the left / city glow)
img = paint(img, ImageChops.multiply(shape(lambda d: d.ellipse([gx + 20, 590, gx + 190, 910], fill=255)).filter(ImageFilter.GaussianBlur(40)), g_head), (90, 40, 60, 110), (60, 20, 50, 130), (gx-120, 590, gx+190, 910))
bangs = shape(lambda d: (d.pieslice([gx - 140, 545, gx + 140, 800], 180, 360, fill=255),
                         d.polygon([(gx - 140, 670), (gx - 60, 640), (gx - 150, 900)], fill=255),
                         d.polygon([(gx + 140, 670), (gx + 40, 640), (gx + 160, 960)], fill=255)))
img = paint(img, bangs, (120, 64, 40, 255), (60, 26, 18, 255))
# eyes / lips (simple, stylised)
fd = ImageDraw.Draw(img)
for ex in (gx - 55, gx + 45):
    fd.ellipse([ex - 18, 745, ex + 18, 765], fill=(40, 20, 30, 255))
    fd.ellipse([ex - 6, 748, ex + 4, 756], fill=(255, 255, 255, 200))
fd.chord([gx - 34, 818, gx + 30, 852], 0, 180, fill=(190, 40, 80, 255))
gmask = ImageChops.lighter(ImageChops.lighter(hair_back, g_torso), ImageChops.lighter(g_head, bangs))
img = rim(img, gmask, (244, 114, 182, 255), -14, 0, blur=5)

# ---------------- GUY (front, left)
mx = 820
m_torso = shape(lambda d: d.rounded_rectangle([mx - 390, 960, mx + 390, 2400], 260, fill=255))
img = paint(img, m_torso, (55, 48, 72, 255), (14, 10, 24, 255))
# white t-shirt V
shirt = shape(lambda d: d.polygon([(mx - 120, 1000), (mx + 120, 1000), (mx, 1330)], fill=255))
img = paint(img, shirt, (240, 236, 250, 255), (170, 160, 200, 255))
# jacket lapels
lap = shape(lambda d: (d.polygon([(mx - 130, 995), (mx - 20, 1340), (mx - 240, 1120)], fill=255),
                       d.polygon([(mx + 130, 995), (mx + 20, 1340), (mx + 240, 1120)], fill=255)))
img = paint(img, lap, (80, 70, 104, 255), (30, 24, 48, 255))
m_neck = shape(lambda d: d.rounded_rectangle([mx - 75, 820, mx + 75, 1040], 50, fill=255))
img = paint(img, m_neck, (214, 160, 128, 255), (130, 84, 62, 255))
m_head = shape(lambda d: d.ellipse([mx - 140, 520, mx + 140, 880], fill=255))
img = paint(img, m_head, (228, 176, 142, 255), (160, 104, 78, 255))
# jaw shadow + right side shadow
img = paint(img, ImageChops.multiply(shape(lambda d: d.ellipse([mx + 10, 520, mx + 210, 900], fill=255)).filter(ImageFilter.GaussianBlur(45)), m_head), (70, 30, 60, 110), (40, 14, 40, 140), (mx-140, 520, mx+210, 900))
hair = shape(lambda d: (d.pieslice([mx - 155, 470, mx + 155, 740], 180, 360, fill=255),
                        d.rectangle([mx - 152, 600, mx - 120, 700], fill=255),
                        d.rectangle([mx + 120, 600, mx + 152, 690], fill=255),
                        d.polygon([(mx - 120, 520), (mx + 60, 440), (mx + 150, 560)], fill=255)))
img = paint(img, hair, (40, 30, 30, 255), (12, 8, 10, 255))
fd = ImageDraw.Draw(img)
for ex in (mx - 62, mx + 52):
    fd.rounded_rectangle([ex - 22, 690, ex + 22, 708], 8, fill=(30, 18, 24, 255))
    fd.line([ex - 30, 664, ex + 30, 658], fill=(30, 18, 18, 255), width=12)
fd.line([mx - 30, 815, mx + 30, 812], fill=(120, 60, 60, 255), width=9)
mmask = ImageChops.lighter(ImageChops.lighter(m_torso, m_head), hair)
img = rim(img, mmask, (167, 139, 250, 255), 16, 0, blur=5)
img = rim(img, mmask, (34, 211, 238, 200), -12, 0, blur=6)

# ---------------- bottom fade + branding
img = Image.alpha_composite(img, Image.new("RGBA", (S, S), (0, 0, 0, 0)))
fade = lin_grad((S, 900), (16, 6, 36, 0), (16, 6, 36, 250))
layer = Image.new("RGBA", (S, S), (0, 0, 0, 0)); layer.paste(fade, (0, S - 900)); img = Image.alpha_composite(img, layer)

def text_layer(txt, size, y, fill, spacing):
    f = ImageFont.truetype(FB, size)
    widths = [f.getbbox(ch)[2] - f.getbbox(ch)[0] for ch in txt]
    total = sum(widths) + spacing * (len(txt) - 1)
    x = (S - total) / 2
    m = Image.new("L", (S, S), 0); d = ImageDraw.Draw(m)
    for ch, w in zip(txt, widths):
        d.text((x - f.getbbox(ch)[0], y), ch, font=f, fill=255); x += w + spacing
    return m

title = text_layer("ENDLESS", 230, 1360, None, 14)
img = glow(img, title, (168, 85, 247, 255), 30)
img = paint(img, title, (255, 255, 255, 255), (216, 180, 254, 255), (0, 1380, S, 1620))
sub = text_layer("MOBILE", 110, 1620, None, 40)
img = paint(img, sub, (196, 181, 253, 255), (167, 139, 250, 255), (0, 1630, S, 1760))
d = ImageDraw.Draw(img)
d.line([560, 1690, 690, 1690], fill=(167, 139, 250, 255), width=8)
d.line([1358, 1690, 1488, 1690], fill=(167, 139, 250, 255), width=8)

img.save("full_2048.png")
