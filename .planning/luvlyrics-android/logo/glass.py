"""Three LuvLyrics hearts as rounded, lit glass. Every surface is a real dome, so its light follows its curves.

Usage: python glass.py <out folder> <pixels> <mark's name, or "sheet" to lay out the ones already drawn>
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont
from scipy.ndimage import distance_transform_edt, gaussian_filter, map_coordinates, zoom
from scipy.sparse import coo_matrix
from scipy.sparse.linalg import spsolve

OUT, N, WHICH = Path(sys.argv[1]), int(sys.argv[2]), sys.argv[3]
OUT.mkdir(parents=True, exist_ok=True)
# "front" and "flat" keep the mark inside the circle every launcher shows; "mark" and "flat-tight" fill their square.
EDGE = {"front": 1.42, "flat": 1.42, "mark": 0.94, "flat-tight": 0.90}.get(WHICH, 0.94 if WHICH.startswith("light") else 1.12)
STEPS = 36
PX = 2 * EDGE / N
axis = (np.arange(N) + 0.5) * PX - EDGE
X, Y = np.meshgrid(axis, -axis)
ROWS, COLS = np.mgrid[0:N, 0:N].astype(float)
WARM = np.array([1.0, 0.975, 0.945])


def smooth(a, b, v):
    t = np.clip((v - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def cover(d):
    return np.clip(0.5 - d / PX, 0, 1)


def soft(v, size):
    return gaussian_filter(v, size / PX) if v.ndim == 2 else np.stack([gaussian_filter(v[..., i], size / PX) for i in range(3)], -1)


def grey(v):
    return np.repeat(np.asarray(v)[..., None], 3, -1)


def over(img, colour, a):
    return img * (1 - a[..., None]) + colour * a[..., None]


# ---------- shapes ----------

def bezier(points, s):
    points = np.array(points, float)
    while len(points) > 1:
        points = points[:-1] * (1 - s) + points[1:] * s
    return points[0]


def ribbon(points, widths, steps=90):
    """Round all along: circles that follow a curve, closer than can be seen."""
    d = np.full((N, N), 9.0)
    for s in np.linspace(0, 1, steps):
        (x, y), r = bezier(points, s), bezier([[w] for w in widths], s)[0]
        d = np.minimum(d, np.hypot(X - x, Y - y) - r)
    return d


def outline(curves):
    """The distance to a closed shape made of cubic curves."""
    k = 3
    dots = [tuple((bezier(c, s) * [1, -1] + EDGE) / PX * k) for c in curves for s in np.linspace(0, 1, 60)]
    big = Image.new("L", (N * k, N * k))
    ImageDraw.Draw(big).polygon(dots, fill=255)
    inside = np.asarray(big) > 127
    d = distance_transform_edt(~inside) - distance_transform_edt(inside)
    return d.reshape(N, k, N, k).mean((1, 3)) / k * PX


def heart(cx=0.0, cy=0.0, size=1.0):
    """Full shoulders, bowed sides, a rounded point and a soft dip. No straight line anywhere."""
    half = [[(0, 0.40), (0.07, 0.60), (0.24, 0.70), (0.42, 0.67)], [(0.42, 0.67), (0.66, 0.63), (0.79, 0.41), (0.75, 0.15)],
            [(0.75, 0.15), (0.69, -0.20), (0.37, -0.44), (0.115, -0.635)], [(0.115, -0.635), (0.045, -0.69), (0.02, -0.69), (0, -0.69)]]
    left = [[(-x, y) for x, y in reversed(c)] for c in reversed(half)]
    d = outline([[(cx + x * size, cy + y * size) for x, y in c] for c in half + left])
    # The dip is rounded too, by letting a little of the space around it in.
    return soft(d, 0.022 * size) - 0.004


# ---------- light ----------

SPECTRUM = np.array([[0.00, 0.00, 0.02], [0.08, 0.10, 0.34], [0.20, 0.46, 0.90], [0.62, 0.95, 1.0], [1.0, 0.98, 0.90], [1.0, 0.66, 0.26], [0.85, 0.24, 0.12], [0.20, 0.03, 0.05], [0.0, 0.0, 0.0]])


def split(t):
    at = np.clip(t, 0, 1) * (len(SPECTRUM) - 1)
    return np.stack([np.interp(at, range(len(SPECTRUM)), SPECTRUM[:, i]) for i in range(3)], -1)


TURN = 0.0  # How far the light has gone round the mark, in radians.
DOMES = {}


def lit_from(x, y):
    """The same directions, seen from where the light is now."""
    return x * np.cos(TURN) + y * np.sin(TURN), y * np.cos(TURN) - x * np.sin(TURN)


def dome(d, flat):
    """Worked out once for each shape: only the light moves."""
    key = (d.tobytes(), flat)
    if key not in DOMES:
        DOMES[key] = surface(d, flat)
    return DOMES[key]


def surface(d, flat):
    """The way each point of the surface faces. The height solves Poisson's equation, which over a circle is exactly a ball."""
    step = max(1, N // 420)
    low = zoom(d, 1 / step, order=1) if step > 1 else d
    inside = low < 0
    at = -np.ones(low.shape, int)
    at[inside] = np.arange(inside.sum())
    r, c = np.nonzero(inside)
    me = at[r, c]
    rows, cols, vals = [me], [me], [np.full(len(me), 4.0)]
    for dr, dc in ((0, 1), (0, -1), (1, 0), (-1, 0)):
        other = at[r + dr, c + dc]
        ok = other >= 0
        rows.append(me[ok]), cols.append(other[ok]), vals.append(np.full(ok.sum(), -1.0))
    size = 2 * EDGE / low.shape[0]
    u = np.zeros(low.shape)
    u[inside] = spsolve(coo_matrix((np.concatenate(vals), (np.concatenate(rows), np.concatenate(cols)))).tocsc(), np.full(len(me), size ** 2))
    u = zoom(u, N / low.shape[0], order=1)[:N, :N]
    u = gaussian_filter(np.pad(u, ((0, N - u.shape[0]), (0, N - u.shape[1]))), step * 0.9)
    uy, ux = np.gradient(u, PX)
    # h = 2 sqrt(u), so its slope is grad(u) / sqrt(u).
    k = flat / np.sqrt(np.maximum(u, 1e-5))
    nx, ny = -ux * k, uy * k
    size = np.sqrt(nx ** 2 + ny ** 2 + 1)
    return nx / size, ny / size, 1 / size


def room(x, y, z):
    """What a polished surface mirrors: a big soft window above to the left, a tall lamp to the right, a low glow."""
    x, y = lit_from(x, y)
    def lamp(centre, wide, high, blur):
        c = np.array(centre) / np.linalg.norm(centre)
        side = np.cross([0, 1, 0], c)
        side /= np.linalg.norm(side)
        up = np.cross(c, side)
        p, q, f = (x * side[0] + y * side[1] + z * side[2]), (x * up[0] + y * up[1] + z * up[2]), (x * c[0] + y * c[1] + z * c[2])
        return smooth(wide + blur, wide - blur, np.abs(p)) * smooth(high + blur, high - blur, np.abs(q)) * smooth(0, 0.3, f)
    return 1.9 * lamp((-0.50, 0.74, 0.42), 0.40, 0.17, 0.10) + 1.0 * lamp((0.90, 0.10, 0.28), 0.10, 0.52, 0.09) + 0.42 * smooth(-0.35, -1.0, y) + 0.10 * smooth(-0.2, 1, y)


def tile():
    d = ((np.abs(X) ** 5 + np.abs(Y) ** 5) ** 0.2 - 1) * 0.9
    sheen = 0.10 * smooth(-0.5, 1.1, Y) + 0.012 + 0.035 * np.exp(-((X + 0.3) ** 2 + (Y - 0.9) ** 2) / 0.5)
    rim = np.exp(-((d + 0.012) / 0.009) ** 2) * (0.12 + 0.44 * smooth(-0.9, 1, Y - 0.25 * X)) + np.exp(-((d + 0.045) / 0.03) ** 2) * 0.035 * smooth(0, 1, Y)
    return grey(sheen + rim), cover(d)


def shadow(img, d, deep=0.55):
    a = np.roll(soft(cover(d), 0.05), int(0.045 / PX), 0)
    return img * (1 - deep * a[..., None])


def glass(img, d, flat=0.62, bend=0.20, frost=0.014, body=0.045, clear=0.95, rainbow=((215, 42, 1.0), (20, 34, 0.75)), shine=0.30):
    """A solid clear piece over img. rainbow: the sides, in degrees, on which its thick edge takes light apart."""
    nx, ny, nz = dome(d, flat)
    img = shadow(img, d)
    behind = soft(img, frost)
    seen = np.stack([map_coordinates(behind[..., i], [ROWS + ny * bend * k / PX, COLS - nx * bend * k / PX], order=1, mode="nearest") for i, k in enumerate((0.80, 1.0, 1.22))], -1)
    fresnel = 0.05 + 0.95 * (1 - nz) ** 3.2
    mirror = np.stack([room(2 * nz * nx * k, 2 * nz * ny * k, 2 * nz * nz - 1) for k in (0.985, 1.0, 1.015)], -1)
    edge = 1 - nz
    # Light that went in above on the left comes out below on the right, and lies there as a bright curve.
    nx, ny = lit_from(nx, ny)
    through = np.clip(nx * 0.52 - ny * 0.80, 0, 1) ** 2.2
    out = seen * clear * (1 - 0.55 * fresnel[..., None]) + grey(body * (0.5 + 0.9 * smooth(-0.7, 0.8, Y - 0.4 * X)))
    out = out + mirror * (fresnel + shine)[..., None] + through[..., None] * np.array([0.34, 0.37, 0.42])
    angle = np.degrees(np.arctan2(ny, nx))
    for side, reach, strength in rainbow:
        off = (angle - side + 180) % 360 - 180
        w = np.exp(-(off / reach) ** 2) * strength * smooth(0.02, 0.16, edge)
        band = split((edge - 0.05) / 0.72 + off / 900)
        out = out * (1 - 0.45 * w[..., None]) + band * w[..., None] * 0.92
    line = np.exp(-((d + 0.007) / 0.0055) ** 2) * (0.22 + 0.68 * np.clip(-nx * 0.5 + ny * 0.8, 0, 1) + 0.45 * np.clip(nx * 0.6 - ny * 0.6, 0, 1))
    return over(img, out + grey(line), cover(d))


def pearl(img, d, flat=0.55, halo=0.45, ramp=None, glow=1.0):
    """A rounded piece that gives light itself, a little quieter towards its edges."""
    nx, ny, nz = dome(d, flat)
    a = cover(d) * (1 if ramp is None else ramp)
    for size, k in ((0.045, 0.45), (0.15, 0.34)):
        img = img + soft(a, size)[..., None] * WARM * halo * k
    light = 0.60 + 0.42 * smooth(-0.55, 0.75, nx * -0.42 + ny * 0.62 + nz * 0.62)
    cool = np.clip(nx * 0.6 - ny * 0.7, 0, 1)[..., None] * np.array([-0.05, 0.0, 0.07])
    out = light[..., None] * WARM * glow + cool + 0.20 * room(2 * nz * nx, 2 * nz * ny, 2 * nz * nz - 1)[..., None]
    return over(img, out, a)


# ---------- marks ----------

def play_mark():
    """A heart of glass with Play alight inside it."""
    img, mask = tile()
    img = shadow(img, heart(0, 0.0, 1.0), 0.3)
    sides = [[(-0.175, 0.205), (-0.165, 0.315), (-0.10, 0.345), (-0.02, 0.292)], [(-0.02, 0.292), (0.10, 0.215), (0.17, 0.175), (0.235, 0.125)], [(0.235, 0.125), (0.305, 0.072), (0.305, 0.008), (0.235, -0.045)],
             [(0.235, -0.045), (0.17, -0.095), (0.10, -0.135), (-0.02, -0.212)], [(-0.02, -0.212), (-0.10, -0.265), (-0.165, -0.235), (-0.175, -0.125)], [(-0.175, -0.125), (-0.185, -0.02), (-0.185, 0.10), (-0.175, 0.205)]]
    d = soft(outline(sides), 0.012)
    img = glass(img, heart(0, 0.0, 1.0), flat=0.60, body=0.055, rainbow=((212, 40, 1.0), (338, 30, 0.85), (95, 22, 0.25)))
    # It lies in the glass: its light fills the inside first, then the piece itself.
    img = img + soft(cover(d), 0.24)[..., None] * WARM * 0.30 * cover(heart(0, 0.0, 1.0))[..., None]
    return pearl(img, d, flat=0.42, halo=0.62), mask


def phones_mark():
    """A heart that listens: lit from inside, in headphones of glass."""
    img, mask = tile()
    img = pearl(img, heart(0, -0.135, 0.735), flat=0.50, halo=0.42)
    band = ribbon([(-0.655, -0.06), (-0.70, 0.90), (0.70, 0.90), (0.655, -0.06)], (0.050, 0.066, 0.066, 0.050), 140)
    img = glass(img, band, flat=0.75, bend=0.07, body=0.16, rainbow=((150, 40, 0.9), (30, 36, 0.7)), shine=0.45)
    for side in (-1, 1):
        pad = ribbon([(side * 0.555, 0.055), (side * 0.515, -0.09), (side * 0.545, -0.235)], (0.062, 0.088, 0.062), 50)
        img = glass(img, pad, flat=0.70, bend=0.05, body=0.34, rainbow=(), shine=0.35)
        cup = ribbon([(side * 0.665, 0.095), (side * 0.725, -0.09), (side * 0.650, -0.275)], (0.088, 0.128, 0.088), 60)
        img = glass(img, cup, flat=0.70, bend=0.09, body=0.10, rainbow=((215, 46, 1.0), (25, 40, 0.8)), shine=0.38)
    return img, mask


def ell_mark():
    """Two petals, one of light and one of glass, that lean on each other and are a heart. The glass one is the L's long stroke."""
    img, mask = tile()
    path, widths = [(-0.345, 0.225), (-0.36, -0.14), (0.018, -0.44)], (0.350, 0.315, 0.165)
    right = ribbon([(-x, y) for x, y in path], widths)
    img = pearl(img, right, flat=0.50, halo=0.50, ramp=0.16 + 0.84 * smooth(-0.55, 0.02, Y + 0.35 * X))
    return glass(img, ribbon(path, widths), flat=0.60, bend=0.26, frost=0.030, body=0.05, rainbow=((205, 44, 1.0), (300, 30, 0.95), (60, 24, 0.5))), mask


def mixed(stops, t):
    """Colours that melt into each other, without a border anywhere."""
    at = np.clip(t, 0, 1) * (len(stops) - 1)
    k = np.exp(-((at[..., None] - np.arange(len(stops))) ** 2) / 0.50)
    return (k / k.sum(-1, keepdims=True)) @ np.array(stops)


def frosted(img, d, tint, flat=0.62, thick=0.50, glow=0.13):
    """Satin glass: what is behind is only a blur, the light spreads over it, and the colour lies inside."""
    nx, ny, nz = dome(d, flat)
    nx, ny = lit_from(nx, ny)
    img = shadow(img, d, 0.45)
    behind = soft(img, 0.030)
    light = 0.50 + 0.62 * smooth(-0.75, 0.95, nx * -0.42 + ny * 0.66 + nz * 0.52)
    deep = thick * (0.62 + 0.60 * smooth(0.25, -0.75, nx * -0.42 + ny * 0.72))
    out = behind * (1.15 - thick) + tint * (light * deep)[..., None]
    # Thicker at the rim, so the colour gathers there, and one wide, quiet sheen on top.
    out = out + tint * ((1 - nz) ** 1.5 * 0.85)[..., None]
    sheen = smooth(0.62, 1.0, nx * -0.40 + ny * 0.72 + nz * 0.56) ** 1.5
    out = out + grey(sheen * 0.30)
    line = np.exp(-((d + 0.008) / 0.008) ** 2) * (0.16 + 0.50 * np.clip(-nx * 0.4 + ny * 0.8, 0, 1))
    a = cover(d)
    for size in (0.05, 0.16):
        img = img + soft(a[..., None] * tint, size) * glow
    return over(img, out + grey(line), a)


SOFT = [[0.50, 0.62, 0.98], [0.74, 0.66, 0.98], [0.98, 0.74, 0.84], [1.0, 0.80, 0.66], [0.99, 0.90, 0.80]]
RICH = [[0.16, 0.34, 0.98], [0.50, 0.30, 0.96], [0.97, 0.36, 0.60], [1.0, 0.54, 0.28], [1.0, 0.80, 0.50]]


def clear_phones(stops, grain=0.0028):
    img, mask = tile()
    body = heart(0, -0.135, 0.735)
    # A little of the headphones' colour reaches the heart between them.
    tint = mixed(stops, 0.50 + 0.46 * X + 0.30 * np.tanh(2.2 * (Y + 0.09)))
    img = img + np.exp(-(X ** 2 + (Y + 0.10) ** 2) / 0.24)[..., None] * tint * 0.075
    img = glass(img, body, flat=0.60, bend=0.18, body=0.15, rainbow=((212, 42, 1.0), (332, 32, 0.9), (110, 40, 0.30)), shine=0.34)
    band = ribbon([(-0.655, -0.06), (-0.70, 0.90), (0.70, 0.90), (0.655, -0.06)], (0.056, 0.074, 0.074, 0.056), 140)
    img = frosted(img, band, tint)
    for side in (-1, 1):
        pad = ribbon([(side * 0.560, 0.055), (side * 0.520, -0.09), (side * 0.550, -0.235)], (0.062, 0.090, 0.062), 50)
        img = frosted(img, pad, tint * 0.55 + 0.42, thick=0.60, glow=0.05)
        cup = ribbon([(side * 0.668, 0.100), (side * 0.728, -0.09), (side * 0.652, -0.280)], (0.092, 0.134, 0.092), 60)
        img = frosted(img, cup, tint)
    # The grain of the frost.
    skin = cover(band) + sum(cover(ribbon([(s * 0.668, 0.100), (s * 0.728, -0.09), (s * 0.652, -0.280)], (0.092, 0.134, 0.092), 60)) for s in (-1, 1))
    noise = soft(np.random.default_rng(3).standard_normal((N, N)), PX * 0.7)
    return img * (1 + (np.clip(skin, 0, 1) * noise * grain * 6)[..., None]), mask


def soft_mark():
    return clear_phones(SOFT)


def rich_mark():
    return clear_phones(RICH)


def finish(img, mask):
    img = img + soft(np.clip(img - 0.8, 0, 1), 0.03) * 0.22
    img = np.clip(img, 0, None)
    img = np.where(img > 0.82, 0.82 + 0.18 * np.tanh((img - 0.82) / 0.18), img)
    img = img + (np.random.default_rng(7).random((N, N, 1)) - 0.5) / 255
    return Image.fromarray((np.concatenate([np.clip(img, 0, 1), mask[..., None]], -1) * 255 + 0.5).astype(np.uint8), "RGBA")


def alone(img):
    """The mark without its tile: light only, so over black it looks exactly as drawn."""
    a = np.clip(img.max(-1), 0, 1)
    return Image.fromarray((np.concatenate([np.clip(img / np.maximum(a, 1e-4)[..., None], 0, 1), a[..., None]], -1) * 255 + 0.5).astype(np.uint8), "RGBA")


def flat_phones():
    """One colour, for themed icons and notifications: the same shapes, with a gap where they meet."""
    band = ribbon([(-0.655, -0.06), (-0.70, 0.90), (0.70, 0.90), (0.655, -0.06)], (0.062, 0.078, 0.078, 0.062), 140)
    cups = np.minimum(*[ribbon([(s * 0.668, 0.100), (s * 0.728, -0.09), (s * 0.652, -0.280)], (0.100, 0.140, 0.100), 60) for s in (-1, 1)])
    a = np.maximum(cover(np.minimum(band, cups)), cover(np.maximum(heart(0, -0.135, 0.735), 0.075 - np.minimum(band, cups))))
    return Image.fromarray((np.stack([np.ones((N, N))] * 3 + [a], -1) * 255 + 0.5).astype(np.uint8), "RGBA")


if WHICH in ("front", "mark", "flat", "flat-tight"):
    if WHICH.startswith("flat"):
        flat_phones().save(OUT / f"{WHICH}.png")
    else:
        tile = lambda: (np.zeros((N, N, 3)), np.ones((N, N)))
        alone(np.asarray(finish(*soft_mark()), float)[..., :3] / 255).save(OUT / f"{WHICH}.png")
    sys.exit()
if WHICH.startswith("light"):
    # "light:0/4" draws every fourth step of the light's way round, from the first. The app blends from one to the next.
    first, every = map(int, WHICH[6:].split("/"))
    tile = lambda: (np.zeros((N, N, 3)), np.ones((N, N)))
    for step in range(first, STEPS, every):
        TURN = -2 * np.pi * step / STEPS
        alone(np.asarray(finish(*soft_mark()), float)[..., :3] / 255).resize((160, 160), Image.LANCZOS).save(OUT / f"light-{step:02}.png")
    sys.exit()
marks = {"play": play_mark, "headphones": phones_mark, "ell": ell_mark, "phones-soft": soft_mark, "phones-rich": rich_mark}
if WHICH != "sheet":
    finish(*marks[WHICH]()).save(OUT / f"{WHICH}.png")
    sys.exit()
shown = {"phones-soft": "A", "phones-rich": "B"}
sheet = Image.new("RGB", (1250, 1010), (0, 0, 0))
for i, (name, label) in enumerate(shown.items()):
    icon = Image.open(OUT / f"{name}.png")
    x = 40 + i * 610
    big = icon.resize((560, 560), Image.LANCZOS)
    sheet.paste(big, (x, 60), big)
    at = x + 90
    for size in (150, 96, 56):
        small = icon.resize((size, size), Image.LANCZOS)
        sheet.paste(small, (at, 790 - size // 2), small)
        at += size + 40
    ImageDraw.Draw(sheet).text((x + 268, 905), label, fill=(150, 150, 150), font=ImageFont.load_default(34))
sheet.save(OUT / "glass-phones.png")
