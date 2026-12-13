import numpy as np
from PIL import Image, ImageFilter, ImageDraw
src = Image.open('/mnt/user-data/uploads/1793653876511.jpg').convert('RGB')
A = np.asarray(src).astype(np.float32)
CX, CY, R = 512.5, 512.0, 424.0   # inside the grey rim of the original circle

def compose(size, radius_frac):
    """square image: the circle artwork with radius = radius_frac*size, area outside it continued
    radially from the circle edge (blurred + slightly darkened) so the square has no empty corners"""
    n = size
    yy, xx = np.mgrid[0:n, 0:n].astype(np.float32)
    c = (n - 1) / 2.0
    dx, dy = xx - c, yy - c
    dist = np.sqrt(dx * dx + dy * dy) + 1e-6
    rpx = radius_frac * n
    s = R / rpx                                  # output px -> source px
    inside = dist <= rpx
    # inside: plain scale; outside: clamp to the circle edge (radial continuation)
    k = np.where(inside, 1.0, np.maximum(2 * rpx - dist, rpx * 0.55) / dist) * s   # mirror across the circle edge
    sx = np.clip(CX + dx * k, 0, 1023); sy = np.clip(CY + dy * k, 0, 1023)
    out = A[sy.astype(int), sx.astype(int)]
    img = Image.fromarray(out.astype(np.uint8))
    # smooth the continued part
    blur = img.filter(ImageFilter.GaussianBlur(n * 0.012))
    shade = np.clip((dist - rpx) / (n * 0.35), 0, 1)[..., None]
    heavy = np.asarray(img.filter(ImageFilter.GaussianBlur(n * 0.04))).astype(np.float32)
    b = np.asarray(blur).astype(np.float32) * (1 - shade) + heavy * shade
    b = b * (1 - 0.30 * shade)
    m = np.clip((dist - rpx + n * 0.004) / (n * 0.03), 0, 1)[..., None]   # soft seam
    sharp = np.asarray(src.resize((1, 1))).astype(np.float32)  # unused
    o = np.asarray(img).astype(np.float32) * (1 - m) + b * m
    return Image.fromarray(o.astype(np.uint8)).convert('RGBA')

if __name__ == '__main__':
    # 1) square icon (circle touches the square edges, corners filled)
    sq = compose(2048, 0.5)
    sq.save('square_2048.png')
    # 2) adaptive foreground: circle = 72dp visible area of the 108dp canvas
    compose(2048, 0.345).save('adaptive_fg_2048.png')
    # 3) round
    sq.resize((512, 512), Image.LANCZOS).save('/tmp/sq_prev.png')
