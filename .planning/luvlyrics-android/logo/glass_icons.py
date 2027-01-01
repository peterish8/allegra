"""The sidebar's icons in the app icon's own glass: a clear piece behind, a frosted coloured one before it.

Usage: python glass_icons.py <folder from icons.mjs> <pixels> <names, comma separated> [pixels of one step, 96]
"""
import sys
from pathlib import Path

folder, pixels, names = Path(sys.argv[1]), sys.argv[2], sys.argv[3].split(",")
source = (Path(__file__).parent / "glass.py").read_text(encoding="utf8").split('if WHICH in ("front"')[0]
CELL = int(sys.argv[4]) if len(sys.argv) > 4 else 96
sys.argv = ["glass.py", str(folder), pixels, "icon"]
exec(source)


def part(name):
    a = np.asarray(Image.open(folder / f"{name}.png").convert("L").resize((N, N), Image.LANCZOS)) / 255
    d = (distance_transform_edt(a <= 0.5) - distance_transform_edt(a > 0.5)) * PX
    return soft(d, 0.022)


def satin(img, d, flat=0.50):
    """Milky silver glass, brightest towards the light, with a thin line of colour only where its edge turns away below."""
    nx, ny, nz = dome(d, flat)
    nx, ny = lit_from(nx, ny)
    x, y = lit_from(X, Y)
    lie = 0.5 + 0.34 * y - 0.26 * x
    light = 0.60 + 0.36 * smooth(0.0, 1.0, lie) + 0.16 * smooth(-0.6, 0.9, nx * -0.42 + ny * 0.72)
    out = light[..., None] * np.array([0.955, 0.965, 1.0])
    out = out - ((1 - nz) ** 2 * 0.30)[..., None] * np.clip(nx * 0.5 - ny * 0.8, 0, 1)[..., None]
    angle = np.degrees(np.arctan2(ny, nx))
    off = (angle - 222 + 180) % 360 - 180
    w = np.exp(-(off / 30) ** 2) * smooth(0.10, 0.42, 1 - nz) * 0.62
    out = out * (1 - w[..., None]) + split(0.16 + 0.62 * (1 - nz)) * w[..., None]
    line = np.exp(-((d + 0.010) / 0.010) ** 2) * (0.06 + 0.26 * np.clip(-nx * 0.4 + ny * 0.8, 0, 1))
    return over(img, out + grey(line), cover(d))


black = np.zeros((N, N, 3))
done = lambda img: np.clip(np.where(img > 0.86, 0.86 + 0.14 * np.tanh((img - 0.86) / 0.14), img), 0, 1)
STEPS = 18
small = lambda img: Image.fromarray((np.clip(img, 0, 1) * 255 + 0.5).astype(np.uint8)).resize((CELL, CELL), Image.LANCZOS)
for name in names:
    back, front = part(f"{name}-back"), part(f"{name}-front")
    behind, before = [], []
    for step in range(STEPS):
        TURN = -2 * np.pi * step / STEPS
        behind.append(done(glass(black, back, flat=0.58, bend=0.10, body=0.26, rainbow=((205, 34, 1.0), (318, 26, 0.9), (100, 16, 0.35)), shine=0.50)))
        before.append(done(satin(black, front)))
    # The front piece hides what is behind it, so it is one picture with its own shape: what it always has of the light. The
    # rest of its light, and all of the clear piece, only ever adds: three rows of six steps each, the clear piece first.
    always = np.min(before, 0)
    sheet = Image.new("RGB", (CELL * 6, CELL * 6))
    for i in range(STEPS):
        sheet.paste(small(behind[i]), (i % 6 * CELL, i // 6 * CELL))
        sheet.paste(small(before[i] - always), (i % 6 * CELL, (i // 6 + 3) * CELL))
    sheet.save(folder / f"glass_{name}_light.webp", quality=86, method=6)
    a = cover(front)[..., None]
    Image.fromarray((np.concatenate([np.clip(always / np.maximum(a, 1e-3), 0, 1), a], -1) * 255 + 0.5).astype(np.uint8), "RGBA").resize((CELL * 11 // 8, CELL * 11 // 8), Image.LANCZOS).save(folder / f"glass_{name}.webp", quality=90, method=6)
