/** Neutral tones sampled from cover art for backgrounds and accents. */
export interface Palette {
  readonly primary: string;
  readonly secondary: string;
  readonly tertiary: string;
}

export const DEFAULT_PALETTE: Palette = {
  primary: '#777777',
  secondary: '#999999',
  tertiary: '#555555'
};

function grayHex(value: number): string {
  const channel = Math.max(0, Math.min(255, Math.round(value))).toString(16).padStart(2, '0');
  return `#${channel}${channel}${channel}`;
}

/** A dark tint for the background strips only. Transparent pixels do not contribute. */
export function darkStripFromPixels(data: Uint8ClampedArray): string | null {
  let r = 0, g = 0, b = 0, count = 0;
  for (let i = 0; i + 3 < data.length; i += 4) {
    if (data[i + 3]! < 128) continue;
    r += data[i]!;
    g += data[i + 1]!;
    b += data[i + 2]!;
    count++;
  }
  if (!count) return null;
  const channel = (sum: number) => Math.round(14 + (sum / count) * 0.20).toString(16).padStart(2, '0');
  return `#${channel(r)}${channel(g)}${channel(b)}`;
}

export async function extractDarkStrip(src: string, signal?: AbortSignal): Promise<string | null> {
  try {
    const image = new Image();
    image.crossOrigin = 'anonymous';
    image.src = src;
    await image.decode();
    if (signal?.aborted) return null;
    const canvas = document.createElement('canvas');
    canvas.width = canvas.height = 32;
    const context = canvas.getContext('2d', { willReadFrequently: true });
    if (!context) return null;
    context.drawImage(image, 0, 0, 32, 32);
    return darkStripFromPixels(context.getImageData(0, 0, 32, 32).data);
  } catch {
    return null;
  }
}

/** Choose three tonal stops from the image's visible pixels. */
export function paletteFromPixels(data: Uint8ClampedArray): Palette {
  const levels: number[] = [];
  for (let i = 0; i < data.length; i += 4) {
    if ((data[i + 3] ?? 0) < 128) continue;
    levels.push(Math.round(0.2126 * (data[i] ?? 0) + 0.7152 * (data[i + 1] ?? 0) + 0.0722 * (data[i + 2] ?? 0)));
  }
  if (!levels.length) return DEFAULT_PALETTE;
  levels.sort((a, b) => a - b);
  const at = (fraction: number): number => levels[Math.floor((levels.length - 1) * fraction)] ?? 112;
  const bound = (value: number, low: number, high: number): number => Math.max(low, Math.min(high, value));
  return {
    primary: grayHex(bound(at(0.5), 72, 144)),
    secondary: grayHex(bound(at(0.8), 96, 176)),
    tertiary: grayHex(bound(at(0.2), 48, 112))
  };
}

/** Read cover art when available. Cross-origin or unreadable images use the default tones. */
export async function extractPalette(src: string, signal?: AbortSignal): Promise<Palette> {
  if (!src) return DEFAULT_PALETTE;
  try {
    const image = new Image();
    image.crossOrigin = 'anonymous';
    image.src = src;
    await image.decode();
    if (signal?.aborted) return DEFAULT_PALETTE;
    const size = 48;
    const canvas = document.createElement('canvas');
    canvas.width = size;
    canvas.height = size;
    const context = canvas.getContext('2d', { willReadFrequently: true });
    if (!context) return DEFAULT_PALETTE;
    context.drawImage(image, 0, 0, size, size);
    return paletteFromPixels(context.getImageData(0, 0, size, size).data);
  } catch {
    return DEFAULT_PALETTE;
  }
}

/** Scales every stop toward black. */
export function shadePalette(palette: Palette, factor: number): Palette {
  const shade = (hex: string): string => {
    const value = Number.parseInt(hex.slice(1), 16);
    return `#${[((value >> 16) & 255), ((value >> 8) & 255), (value & 255)]
      .map((channel) => Math.max(0, Math.min(255, Math.round(channel * factor))).toString(16).padStart(2, '0')).join('')}`;
  };
  return { primary: shade(palette.primary), secondary: shade(palette.secondary), tertiary: shade(palette.tertiary) };
}

/** WCAG relative luminance of a `#rrggbb` colour (0 black … 1 white); 0 for anything unreadable. */
export function relativeLuminance(hex: string): number {
  const match = /^#?([0-9a-f]{6})$/i.exec(hex.trim());
  if (!match) return 0;
  const value = parseInt(match[1]!, 16);
  const channel = (byte: number): number => {
    const c = byte / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * channel((value >> 16) & 255) + 0.7152 * channel((value >> 8) & 255) + 0.0722 * channel(value & 255);
}

/** How bright the moving background can get: its brightest stop. Above ~0.18, light text needs help. */
export function paletteBrightness(palette: Palette): number {
  return Math.max(relativeLuminance(palette.primary), relativeLuminance(palette.secondary), relativeLuminance(palette.tertiary));
}
