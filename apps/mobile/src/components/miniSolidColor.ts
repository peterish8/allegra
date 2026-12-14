/**
 * Solid mini player (1.74.0, owner's Spotify reference): one opaque colour from the cover, made deep and calm enough
 * that white text reads on it. Orange covers give a burnt orange, blue a muted navy, green a forest green, purple a
 * plum, and black, white or grey covers a charcoal. Pure maths; the colour is cached per cover (useMiniSolidColor).
 */

export interface Hsl { h: number; s: number; l: number }

/** Below this saturation a colour reads as grey, and the cover gets charcoal. */
const GREY_SATURATION = 0.12;
/** Saturation range for a coloured cover: rich, not neon, not washed out. */
const MIN_SATURATION = 0.3;
const MAX_SATURATION = 0.62;
/** Lightness range for the surface. */
const MIN_LIGHTNESS = 0.13;
const MAX_LIGHTNESS = 0.24;
const CHARCOAL = { s: 0.04, l: 0.16 };
/** White text (and the dimmer artist line) needs at least this contrast. */
export const MIN_CONTRAST = 7;

const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v));

const parseHex = (hex: string | null | undefined): [number, number, number] | null => {
  if (typeof hex !== 'string') return null;
  const m = /^#?([0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})$/i.exec(hex.trim());
  if (!m) return null;
  let body = m[1];
  if (body.length === 3) body = body.split('').map(c => c + c).join('');
  return [parseInt(body.slice(0, 2), 16), parseInt(body.slice(2, 4), 16), parseInt(body.slice(4, 6), 16)];
};

export const hexToHsl = (hex: string): Hsl | null => {
  const rgb = parseHex(hex);
  if (!rgb) return null;
  const [r, g, b] = rgb.map(v => v / 255);
  const max = Math.max(r, g, b);
  const min = Math.min(r, g, b);
  const l = (max + min) / 2;
  const d = max - min;
  if (d === 0) return { h: 0, s: 0, l };
  const s = d / (1 - Math.abs(2 * l - 1));
  let h = max === r ? ((g - b) / d) % 6 : max === g ? (b - r) / d + 2 : (r - g) / d + 4;
  h *= 60;
  if (h < 0) h += 360;
  return { h, s, l };
};

const toHex = (v: number) => Math.round(clamp(v, 0, 1) * 255).toString(16).padStart(2, '0');

export const hslToHex = ({ h, s, l }: Hsl): string => {
  const c = (1 - Math.abs(2 * l - 1)) * s;
  const x = c * (1 - Math.abs(((h / 60) % 2) - 1));
  const m = l - c / 2;
  const [r, g, b] = h < 60 ? [c, x, 0] : h < 120 ? [x, c, 0] : h < 180 ? [0, c, x] : h < 240 ? [0, x, c] : h < 300 ? [x, 0, c] : [c, 0, x];
  return `#${toHex(r + m)}${toHex(g + m)}${toHex(b + m)}`.toUpperCase();
};

const channel = (v: number) => {
  const c = v / 255;
  return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
};

/** WCAG contrast ratio between white text and `hex`. */
export const contrastWithWhite = (hex: string): number => {
  const rgb = parseHex(hex);
  if (!rgb) return 1;
  const lum = 0.2126 * channel(rgb[0]) + 0.7152 * channel(rgb[1]) + 0.0722 * channel(rgb[2]);
  return 1.05 / (lum + 0.05);
};

/** The opaque surface colour for a cover colour, or null when there is no usable colour (use the theme surface). */
export const solidMiniColor = (hex: string | null | undefined): string | null => {
  const hsl = hex ? hexToHsl(hex) : null;
  if (!hsl) return null;
  if (hsl.s < GREY_SATURATION || hsl.l < 0.04 || hsl.l > 0.97) return hslToHex({ h: hsl.h, ...CHARCOAL });
  const out: Hsl = {
    h: hsl.h,
    s: clamp(hsl.s, MIN_SATURATION, MAX_SATURATION),
    l: clamp(hsl.l * 0.5, MIN_LIGHTNESS, MAX_LIGHTNESS),
  };
  // Bright hues (yellow, cyan, lime) are light even when dark: step down until white text has its contrast.
  while (contrastWithWhite(hslToHex(out)) < MIN_CONTRAST && out.l > 0.06) out.l -= 0.01;
  return hslToHex(out);
};

interface SwatchLike { color?: string }
export interface PaletteLike {
  dominant?: SwatchLike;
  vibrant?: SwatchLike; darkVibrant?: SwatchLike; lightVibrant?: SwatchLike;
  muted?: SwatchLike; darkMuted?: SwatchLike; lightMuted?: SwatchLike;
}

/** How much colour a swatch carries, or null when it reads as grey, black or white. */
const colourfulness = (hex?: string): number | null => {
  const hsl = hex ? hexToHsl(hex) : null;
  return hsl && hsl.s >= GREY_SATURATION * 1.5 && hsl.l > 0.06 && hsl.l < 0.95 ? hsl.s : null;
};

/**
 * The cover colour the surface is made from: the dominant colour when it has colour in it, else the most colourful
 * swatch (a dark cover with an orange title gives orange, not black), else the dominant grey for a grey cover.
 */
export const pickSolidSource = (palette: PaletteLike | null | undefined): string | null => {
  if (!palette) return null;
  const dominant = palette.dominant?.color;
  if (colourfulness(dominant) !== null) return dominant!;
  // Every swatch competes, light ones included (solidMiniColor darkens them); the most saturated wins, and on a tie
  // the earlier one in this order.
  let best: string | null = null;
  let bestScore = -1;
  for (const swatch of [palette.vibrant, palette.darkVibrant, palette.lightVibrant, palette.muted, palette.darkMuted, palette.lightMuted]) {
    const score = colourfulness(swatch?.color);
    if (score !== null && score > bestScore) {
      best = swatch!.color!;
      bestScore = score;
    }
  }
  return best ?? dominant ?? null;
};
