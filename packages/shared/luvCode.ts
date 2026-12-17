/**
 * LuvLyrics codes (1.44.0, owner): a row of 25 rounded bars beside the LuvLyrics mark, in the spirit of Spotify Codes.
 * Only the LuvLyrics app reads them, and they need no server: the bars carry the share itself.
 *
 *   bars 0, 12 and 24  reference bars: shortest, tallest, shortest. They tell a scanner how tall 0 and 7 are.
 *   the other 22 bars  8 heights each = 3 bits each = 66 bits:
 *                      kind (2) · body (48) · CRC-16/CCITT of kind+body (16), whitened by a fixed sequence so a
 *                      run of zeros never draws a flat row.
 *   a height           is Gray-coded, so a bar misread by one step costs one bit, and the decoder tries every
 *                      single-bar ±1 repair before giving up.
 *
 *   kind 0  a JioSaavn song: its 8-character id, 6 bits a character (A–Z a–z 0–9 - _)
 *   kind 1  a public playlist: the API's 8-character share code, as a base-31 number
 *
 * `luvCodeLayout` draws it in a 400 × 100 box; the website (SVG) and the phone (react-native-svg) both draw from it.
 * `decodeLuvCodeImage` reads one from greyscale pixels (a camera frame or a screenshot). No npm imports.
 */
import { SHARE_CODE_ALPHABET } from './shareLinks.ts';

export const BAR_COUNT = 25;
export const LEVELS = 8;
const REFERENCE: Readonly<Record<number, number>> = { 0: 0, 12: LEVELS - 1, 24: 0 };
const DATA_BARS = BAR_COUNT - Object.keys(REFERENCE).length; // 22
const DATA_BITS = DATA_BARS * 3; // 66
const BODY_BITS = 48;
const ID_ALPHABET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';

export type LuvCodePayload =
  | { readonly kind: 'song'; readonly source: 'saavn'; readonly id: string }
  | { readonly kind: 'playlist'; readonly code: string };

// ── bits ─────────────────────────────────────────────────────────────────────

const pushBits = (out: number[], value: number, count: number): void => {
  for (let i = count - 1; i >= 0; i--) out.push(Math.floor(value / 2 ** i) % 2);
};
const readBits = (bits: readonly number[], from: number, count: number): number => {
  let value = 0;
  for (let i = 0; i < count; i++) value = value * 2 + bits[from + i];
  return value;
};

/** CRC-16/CCITT-FALSE over a bit list. */
export const crc16 = (bits: readonly number[]): number => {
  let crc = 0xffff;
  for (const bit of bits) {
    const top = (crc >> 15) & 1;
    crc = (crc << 1) & 0xffff;
    if (top ^ bit) crc ^= 0x1021;
  }
  return crc;
};

/** The fixed whitening sequence (a 7-bit LFSR, x^7 + x^6 + 1). */
const WHITEN: readonly number[] = (() => {
  const out: number[] = [];
  let state = 0x5d;
  for (let i = 0; i < DATA_BITS; i++) {
    const bit = ((state >> 6) ^ (state >> 5)) & 1;
    out.push(state & 1);
    state = ((state << 1) | bit) & 0x7f;
  }
  return out;
})();

const toGray = (n: number): number => n ^ (n >> 1);
const fromGray = (g: number): number => { let n = g; for (let shift = g >> 1; shift; shift >>= 1) n ^= shift; return n; };

// ── payload ↔ body ───────────────────────────────────────────────────────────

const bodyOf = (payload: LuvCodePayload): { kind: number; body: number[] } | null => {
  const body: number[] = [];
  if (payload.kind === 'song') {
    if (payload.source !== 'saavn' || payload.id.length !== 8) return null;
    for (const ch of payload.id) {
      const at = ID_ALPHABET.indexOf(ch);
      if (at < 0) return null;
      pushBits(body, at, 6);
    }
    return { kind: 0, body };
  }
  const code = payload.code.toLowerCase();
  if (code.length !== 8) return null;
  let value = 0;
  for (const ch of code) {
    const at = SHARE_CODE_ALPHABET.indexOf(ch);
    if (at < 0) return null;
    value = value * SHARE_CODE_ALPHABET.length + at;
  }
  pushBits(body, value, BODY_BITS);
  return { kind: 1, body };
};

const payloadOf = (kind: number, body: readonly number[]): LuvCodePayload | null => {
  if (kind === 0) {
    let id = '';
    for (let i = 0; i < 8; i++) id += ID_ALPHABET[readBits(body, i * 6, 6)];
    return { kind: 'song', source: 'saavn', id };
  }
  if (kind === 1) {
    let value = readBits(body, 0, BODY_BITS);
    const base = SHARE_CODE_ALPHABET.length;
    if (value >= base ** 8) return null;
    let code = '';
    for (let i = 0; i < 8; i++) { code = SHARE_CODE_ALPHABET[value % base] + code; value = Math.floor(value / base); }
    return { kind: 'playlist', code };
  }
  return null;
};

/** Whether this payload can be drawn as a code (a JioSaavn song with an 8-character id, or an 8-character share). */
export const canEncode = (payload: LuvCodePayload): boolean => bodyOf(payload) !== null;

// ── levels ───────────────────────────────────────────────────────────────────

/** The 25 bar heights (0..7) for a payload, or null when it cannot be drawn. */
export function encodeLuvCode(payload: LuvCodePayload): number[] | null {
  const parts = bodyOf(payload);
  if (!parts) return null;
  const message: number[] = [];
  pushBits(message, parts.kind, 2);
  message.push(...parts.body);
  const bits = [...message];
  pushBits(bits, crc16(message), 16);
  const data = bits.map((bit, i) => bit ^ WHITEN[i]);
  const levels: number[] = [];
  let cursor = 0;
  for (let bar = 0; bar < BAR_COUNT; bar++) {
    if (bar in REFERENCE) { levels.push(REFERENCE[bar]); continue; }
    levels.push(fromGray(readBits(data, cursor, 3)));
    cursor += 3;
  }
  return levels;
}

const tryLevels = (levels: readonly number[]): LuvCodePayload | null => {
  const bits: number[] = [];
  for (let bar = 0; bar < BAR_COUNT; bar++) if (!(bar in REFERENCE)) pushBits(bits, toGray(levels[bar]), 3);
  const plain = bits.map((bit, i) => bit ^ WHITEN[i]);
  const message = plain.slice(0, 2 + BODY_BITS);
  if (crc16(message) !== readBits(plain, 2 + BODY_BITS, 16)) return null;
  return payloadOf(readBits(message, 0, 2), message.slice(2));
};

/** 25 levels -> the payload, repairing one bar read a step too high or low. Null when nothing checks out. */
export function decodeLuvLevels(levels: readonly number[]): LuvCodePayload | null {
  if (levels.length !== BAR_COUNT) return null;
  const exact = tryLevels(levels);
  if (exact) return exact;
  const work = [...levels];
  for (let bar = 0; bar < BAR_COUNT; bar++) {
    if (bar in REFERENCE) continue;
    for (const step of [-1, 1]) {
      const original = work[bar];
      const next = original + step;
      if (next < 0 || next >= LEVELS) continue;
      work[bar] = next;
      const repaired = tryLevels(work);
      work[bar] = original;
      if (repaired) return repaired;
    }
  }
  return null;
}

/** Measured bar heights (any unit) -> levels, calibrated by the three reference bars. Null when they make no sense. */
export function levelsFromHeights(heights: readonly number[]): number[] | null {
  if (heights.length !== BAR_COUNT) return null;
  const low = (heights[0] + heights[24]) / 2;
  const high = heights[12];
  if (!(high > low * 1.8)) return null;
  return heights.map(h => Math.min(LEVELS - 1, Math.max(0, Math.round(((h - low) / (high - low)) * (LEVELS - 1)))));
}

// ── drawing ──────────────────────────────────────────────────────────────────

export const CODE_WIDTH = 400;
export const CODE_HEIGHT = 100;
const BARS_FROM = 104;
const BARS_TO = 380;
export const BAR_PITCH = (BARS_TO - BARS_FROM) / BAR_COUNT;
export const BAR_WIDTH = BAR_PITCH * 0.52;
const BAR_MAX = 64;

export interface LuvCodeLayout {
  /** The LuvLyrics mark: the logo (even-odd fill) in a box of radius r around (cx, cy). */
  readonly mark: { readonly cx: number; readonly cy: number; readonly r: number; readonly logo: string };
  /** Each bar as a rounded rectangle (radius = width / 2). */
  readonly bars: readonly { readonly x: number; readonly y: number; readonly width: number; readonly height: number }[];
}

/**
 * The LuvLyrics logo (assets/luvlyrics-logo-white-mark.png, traced): a heart with a music note cut out of it, about 62
 * units wide, centred on the mark. Drawn with the even-odd fill rule so the note shows the card through it.
 */
export const LUV_LOGO_PATH = 'M65.3 23.7C66 23.6 66.5 23.6 67.2 23.6C67.9 23.7 68.9 23.8 69.7 23.9C70.4 24 71 24.2 71.5 24.4C72.1 24.6 72.6 24.8 73.1 25C73.6 25.2 74.1 25.5 74.6 25.8C75.2 26.1 75.9 26.6 76.5 27.1C77.1 27.5 77.7 28.1 78.2 28.6C78.7 29.1 79.1 29.6 79.5 30.2C79.9 30.7 80.3 31.3 80.6 31.9C80.9 32.5 81.2 33.1 81.5 33.7C81.8 34.4 82 35 82.1 35.6C82.3 36.2 82.5 36.7 82.6 37.5C82.7 38.2 82.8 39.3 82.9 39.9C82.9 40.6 82.9 40.8 82.9 41.5C82.8 42.2 82.7 43.4 82.6 44.1C82.5 44.8 82.5 44.9 82.3 45.7C82 46.4 81.6 47.8 81.2 48.8C80.7 49.7 80.3 50.6 79.6 51.6C79 52.5 78.4 53.4 77.5 54.5C76.5 55.6 75.3 56.9 74 58.2C72.7 59.5 71 61.1 69.7 62.3C68.3 63.5 68.4 63.5 66 65.6C63.5 67.6 57.1 72.9 54.9 74.7C52.8 76.4 53.4 75.8 52.9 76.1C52.5 76.4 52.4 76.3 52.2 76.3C51.9 76.3 51.6 76.3 51.4 76.2C51.2 76.2 51.1 76.2 50.9 76.1C50.7 76 51 76.3 50.1 75.6C49.3 75 47.4 73.6 45.8 72.3C44.2 71.1 42.5 69.7 40.7 68.2C38.9 66.7 36.9 65 35.1 63.4C33.3 61.7 31.2 59.6 29.8 58.3C28.5 56.9 27.7 55.9 27 55.1C26.3 54.3 26.1 54 25.6 53.4C25.2 52.8 24.7 52.1 24.2 51.4C23.8 50.7 23.5 50.1 23.1 49.4C22.8 48.7 22.4 47.9 22.2 47.2C21.9 46.5 21.8 46 21.6 45.2C21.4 44.4 21.2 43.3 21.1 42.6C21 41.8 21 41.4 21 40.7C21 40 21 39.3 21.1 38.5C21.2 37.8 21.4 36.9 21.6 36.1C21.8 35.3 22.1 34.4 22.4 33.7C22.6 33.1 22.8 32.7 23.1 32.2C23.4 31.6 23.8 31.1 24.2 30.5C24.6 29.9 25.1 29.3 25.7 28.7C26.2 28.2 26.8 27.6 27.4 27.2C27.9 26.8 28.3 26.5 28.9 26.1C29.5 25.8 30.1 25.5 30.8 25.2C31.4 24.9 32.2 24.6 32.9 24.4C33.7 24.2 34.4 24 35.3 23.9C36.1 23.8 37.2 23.7 38.2 23.8C39.2 23.9 40.3 24 41.3 24.2C42.3 24.5 43.3 24.8 44.1 25.2C44.9 25.5 45.4 25.8 46.1 26.3C46.8 26.7 47.4 27.1 48.1 27.8C48.8 28.4 49.7 29.4 50.3 30.2C50.9 31 51.3 32.5 51.8 32.5C52.3 32.5 52.9 30.8 53.3 30.2C53.8 29.5 54.1 29.2 54.5 28.8C54.9 28.3 55.3 28 55.7 27.5C56.2 27.1 56.9 26.6 57.4 26.3C58 25.9 58.5 25.6 59.1 25.3C59.8 25 60.6 24.6 61.3 24.4C62 24.2 62.5 24.1 63.2 23.9C63.8 23.8 64.6 23.7 65.3 23.7ZM57.8 32.5C57.9 32.4 57.8 32.2 58.2 32.4C58.6 32.6 59.4 33.3 60.1 33.6C60.7 34 61 34.2 62.2 34.6C63.4 35 66.2 35.7 67.3 36C68.5 36.4 68.6 36.4 69.2 36.8C69.8 37.1 70.7 37.7 71.2 38.1C71.6 38.4 71.7 38.6 72 38.9C72.2 39.2 72.5 39.4 72.7 39.8C72.9 40.1 73.1 40.6 73.3 41C73.4 41.4 73.6 41.8 73.6 42.3C73.7 42.8 73.8 43.4 73.8 44C73.8 44.5 73.7 45.1 73.6 45.7C73.5 46.2 73.3 46.8 73.1 47.2C73 47.7 72.9 47.9 72.7 48.3C72.5 48.7 72.3 49.1 72 49.5C71.7 50 71.1 50.9 70.9 51.1C70.7 51.4 70.8 51.3 70.8 51.1C70.7 50.9 70.8 50.1 70.8 49.7C70.8 49.3 70.7 49.1 70.6 48.8C70.5 48.4 70.4 48 70.2 47.5C70 47.1 69.6 46.4 69.3 46C68.9 45.5 68.5 45.1 68.1 44.7C67.7 44.4 67.3 44.1 66.9 43.8C66.4 43.5 66.6 43.5 65.5 43C64.4 42.6 61.1 41.6 60.1 41.2C59 40.8 59.3 40.9 59 40.6C58.6 40.3 58.2 39.9 58 39.6C57.8 39.3 57.7 40 57.7 38.8C57.7 37.7 57.7 33.9 57.7 32.8C57.7 31.7 57.7 32.6 57.8 32.5ZM39.3 32.6C39.9 32.6 40.5 32.5 41.1 32.5C41.8 32.5 42.3 32.5 42.9 32.6C43.4 32.7 44.1 32.9 44.7 33.1C45.4 33.3 46.1 33.6 46.7 34C47.4 34.3 48 34.8 48.6 35.2C49.2 35.7 49.6 36 50.3 36.7C50.9 37.3 52.1 38.5 52.7 39.2C53.3 39.8 53.7 38.4 53.9 40.7C54.1 43 53.9 51 53.9 53.1C53.8 55.2 54 53.3 53.7 53.2C53.4 53.2 52.7 52.8 52.2 52.7C51.6 52.6 50.9 52.5 50.3 52.5C49.7 52.5 49.2 52.5 48.7 52.6C48.3 52.6 48 52.7 47.7 52.8C47.3 52.8 47 52.9 46.6 53.1C46.2 53.2 45.6 53.4 45.2 53.7C44.7 53.9 44.4 54.1 43.9 54.5C43.5 54.8 43 55.3 42.7 55.6C42.4 56 42.1 56.3 41.9 56.7C41.6 57.1 41.4 57.5 41.2 57.9C41.1 58.3 41 58.7 40.9 59.2C40.9 59.6 40.8 60 40.8 60.4C40.9 60.8 41 61.4 41.1 61.8C41.2 62.2 41.4 62.5 41.6 62.9C41.8 63.2 42 63.6 42.3 64C42.7 64.3 43 64.7 43.5 64.9C43.9 65.2 44.4 65.5 44.9 65.7C45.3 65.9 45.8 66.1 46.3 66.2C46.8 66.3 47.4 66.4 48 66.4C48.6 66.4 49.3 66.4 50 66.3C50.6 66.2 51.3 66.1 51.8 65.9C52.4 65.7 53 65.4 53.6 65.1C54.1 64.8 54.6 64.4 55.1 64C55.6 63.6 55.9 63.2 56.3 62.7C56.6 62.2 57.1 61.4 57.3 60.9C57.5 60.3 57.6 61.8 57.7 59.5C57.7 57.1 57.7 49 57.7 46.9C57.8 44.8 57.6 46.8 57.9 46.9C58.2 47 58.5 47.3 59.4 47.6C60.4 47.9 62.7 48.5 63.6 48.8C64.5 49 64.3 48.9 64.7 49.2C65.2 49.5 65.9 50 66.3 50.3C66.7 50.7 66.9 51 67.1 51.2C67.3 51.5 67.3 51.6 67.4 51.9C67.5 52.1 67.6 52.3 67.7 52.6C67.8 53 67.8 53.3 67.8 53.7C67.8 54.1 67.8 54.6 67.7 55.1C67.6 55.6 67.3 56.3 67.1 56.8C66.8 57.4 66.4 57.9 66 58.5C65.5 59.2 65.1 59.7 64.3 60.5C63.5 61.4 62.3 62.6 61.3 63.5C60.3 64.4 59 65.5 58 66.2C57.1 66.9 56.3 67.4 55.6 67.7C54.8 68.1 54.2 68.3 53.6 68.5C52.9 68.7 52.2 68.8 51.4 68.9C50.6 68.9 49.4 68.9 48.6 68.8C47.7 68.7 47.1 68.6 46.3 68.3C45.4 68.1 44.5 67.7 43.6 67.2C42.7 66.8 41.7 66.1 41 65.6C40.3 65 39.8 64.5 39.3 63.9C38.8 63.3 38.4 62.6 38.1 62.1C37.9 61.6 37.8 61.4 37.7 60.9C37.6 60.3 37.5 59.5 37.5 59C37.5 58.5 37.6 58 37.7 57.6C37.8 57.2 37.9 56.8 38 56.5C38.1 56.2 38.4 55.9 38.4 55.7C38.5 55.6 38.7 55.9 38.4 55.6C38 55.3 36.8 54.3 36.2 53.7C35.6 53.1 35.1 52.6 34.6 52.1C34.2 51.6 34 51.4 33.7 50.9C33.3 50.4 32.8 49.7 32.4 49.1C32.1 48.5 31.9 48.1 31.6 47.5C31.4 47 31.2 46.3 31 45.8C30.9 45.3 30.8 45.2 30.7 44.6C30.6 44 30.5 43 30.6 42.4C30.6 41.8 30.6 41.4 30.8 40.9C30.9 40.3 31.1 39.6 31.3 39C31.6 38.4 31.8 37.9 32.1 37.5C32.4 37 32.8 36.5 33.2 36.1C33.6 35.6 34 35.2 34.5 34.8C34.9 34.4 35.4 34.1 35.9 33.9C36.4 33.6 37 33.3 37.6 33.1C38.1 32.9 38.7 32.7 39.3 32.6Z';

export function luvCodeLayout(levels: readonly number[]): LuvCodeLayout {
  const cy = CODE_HEIGHT / 2;
  return {
    mark: { cx: 52, cy, r: 31, logo: LUV_LOGO_PATH },
    bars: levels.map((level, i) => {
      const height = BAR_WIDTH + ((BAR_MAX - BAR_WIDTH) * level) / (LEVELS - 1);
      return { x: BARS_FROM + i * BAR_PITCH + (BAR_PITCH - BAR_WIDTH) / 2, y: cy - height / 2, width: BAR_WIDTH, height };
    }),
  };
}

// ── reading pixels ───────────────────────────────────────────────────────────

export interface GreyImage {
  /** One byte per pixel, row by row (0 black .. 255 white). */
  readonly data: ArrayLike<number>;
  readonly width: number;
  readonly height: number;
}

/** Otsu's threshold for a greyscale image. */
export const otsu = (data: ArrayLike<number>): number => {
  const hist = new Array<number>(256).fill(0);
  for (let i = 0; i < data.length; i++) hist[data[i] | 0]++;
  const total = data.length;
  let sum = 0;
  for (let t = 0; t < 256; t++) sum += t * hist[t];
  let sumB = 0, wB = 0, best = 0, threshold = 127;
  for (let t = 0; t < 256; t++) {
    wB += hist[t];
    if (wB === 0) continue;
    const wF = total - wB;
    if (wF === 0) break;
    sumB += t * hist[t];
    const mB = sumB / wB;
    const mF = (sum - sumB) / wF;
    const between = wB * wF * (mB - mF) ** 2;
    if (between > best) { best = between; threshold = t; }
  }
  return threshold;
};

const transpose = (img: GreyImage): GreyImage => {
  const out = new Uint8Array(img.width * img.height);
  for (let y = 0; y < img.height; y++) for (let x = 0; x < img.width; x++) out[x * img.height + y] = img.data[y * img.width + x];
  return { data: out, width: img.height, height: img.width };
};

/** The row of a line through (mid, y0) with this slope, at column x. */
const lineY = (y0: number, slope: number, mid: number, x: number): number => Math.round(y0 + slope * (x - mid));

/** Runs of "on" pixels along a (slightly sloped) line: [start, end) pairs of columns. */
const runsOnLine = (on: (x: number, y: number) => boolean, img: GreyImage, y0: number, slope: number): [number, number][] => {
  const runs: [number, number][] = [];
  const mid = img.width / 2;
  let start = -1;
  for (let x = 0; x <= img.width; x++) {
    const y = lineY(y0, slope, mid, x);
    const lit = x < img.width && y >= 0 && y < img.height && on(x, y);
    if (lit && start < 0) start = x;
    else if (!lit && start >= 0) { runs.push([start, x]); start = -1; }
  }
  return runs;
};

/** A held phone is rarely level: lines up to about ±4° are tried, level first. */
const SLOPES = [0, 0.018, -0.018, 0.036, -0.036, 0.054, -0.054, 0.072, -0.072];

/** The bar's height through (x, y): walk up and down while it stays lit, following a slight tilt. */
const barExtent = (on: (x: number, y: number) => boolean, width: number, height: number, x0: number, y0: number, reach: number): number => {
  const walk = (dir: number): number => {
    let x = x0, y = y0, steps = 0, misses = 0;
    while (steps < reach) {
      const ny = y + dir;
      if (ny < 0 || ny >= height) break;
      const options = [x, x - 1, x + 1].filter(c => c >= 0 && c < width);
      const hit = options.find(c => on(c, ny));
      if (hit === undefined) { if (++misses > 1) break; y = ny; steps++; continue; }
      misses = 0; x = hit; y = ny; steps++;
    }
    return steps - misses;
  };
  return walk(-1) + walk(1) + 1;
};


/** Try every window of 25 evenly spaced runs on this line. */
const readLine = (on: (x: number, y: number) => boolean, img: GreyImage, y0: number, slope: number): LuvCodePayload | null => {
  const runs = runsOnLine(on, img, y0, slope);
  if (runs.length < BAR_COUNT) return null;
  const allCentres = runs.map(([a, b]) => (a + b) / 2);
  for (let start = 0; start + BAR_COUNT <= runs.length; start++) {
    // Cheap test first, with no allocation: 25 runs evenly spaced and each narrower than its spacing.
    const pitch = (allCentres[start + BAR_COUNT - 1] - allCentres[start]) / (BAR_COUNT - 1);
    if (pitch < 3) continue;
    let even = true;
    for (let i = start; i < start + BAR_COUNT && even; i++) {
      if (runs[i][1] - runs[i][0] > pitch * 0.9) even = false;
      else if (i > start && Math.abs(allCentres[i] - allCentres[i - 1] - pitch) > pitch * 0.35) even = false;
    }
    if (!even) continue;
    const centres = allCentres.slice(start, start + BAR_COUNT);
    const reach = Math.round(pitch * 12);
    const extent = (c: number): number => barExtent(on, img.width, img.height, Math.round(c), lineY(y0, slope, img.width / 2, Math.round(c)), reach);
    // The middle reference bar must stand well above both ends before the rest are measured (or either way round).
    const [first, middle, last] = [extent(centres[0]), extent(centres[12]), extent(centres[24])];
    if (!(middle > first * 1.8 && middle > last * 1.8)) continue;
    const heights = centres.map((c, i) => (i === 0 ? first : i === 12 ? middle : i === 24 ? last : extent(c)));
    for (const order of [heights, [...heights].reverse()]) {
      const levels = levelsFromHeights(order);
      const found = levels ? decodeLuvLevels(levels) : null;
      if (found) return found;
    }
  }
  return null;
};

type Lit = (x: number, y: number) => boolean;

/**
 * "On" against the light right around each pixel instead of against the whole frame. A code on another phone's screen
 * is a lit card in a dark room: one threshold for the frame lands between room and card, so every bar and every gap
 * of the card falls on the same side of it. Against its own neighbourhood a bar is brighter (or darker) than the gaps
 * beside it however bright the card is, and a shadow or glare across the frame no longer matters.
 */
const localMask = (img: GreyImage, window: number, bright: boolean): Uint8Array => {
  const { width, height, data } = img;
  const mask = new Uint8Array(width * height);
  const sums = new Float64Array(width + 1);
  const half = Math.max(2, window >> 1);
  for (let y = 0; y < height; y++) {
    const row = y * width;
    for (let x = 0; x < width; x++) sums[x + 1] = sums[x] + data[row + x];
    for (let x = 0; x < width; x++) {
      const from = x - half < 0 ? 0 : x - half;
      const to = x + half + 1 > width ? width : x + half + 1;
      const mean = (sums[to] - sums[from]) / (to - from);
      const grey = data[row + x];
      mask[row + x] = (bright ? grey > mean + LOCAL_MARGIN : grey < mean - LOCAL_MARGIN) ? 1 : 0;
    }
  }
  return mask;
};

/** Pixels above (or at most) a single threshold for the whole frame. */
const globalMask = (img: GreyImage, threshold: number, bright: boolean): Uint8Array => {
  const mask = new Uint8Array(img.width * img.height);
  for (let i = 0; i < mask.length; i++) mask[i] = (img.data[i] > threshold) === bright ? 1 : 0;
  return mask;
};

/** How far past its neighbourhood's average a pixel must be to count, so sensor noise on flat ground does not. */
const LOCAL_MARGIN = 6;

/**
 * Find and read a LuvLyrics code in a greyscale image: light bars on a darker card or dark bars on a light one, level
 * or upside down, across or along the frame, in a dark room or under uneven light. Null when no code reads.
 */
export function decodeLuvCodeImage(img: GreyImage, budgetMs?: number): LuvCodePayload | null {
  if (img.width < BAR_COUNT * 3 || img.height < 8) return null;
  // A live scanner reads frame after frame on the JavaScript thread: a frame with no code in it must not hold it long.
  const until = budgetMs === undefined ? Infinity : Date.now() + budgetMs;
  for (const view of [img, transpose(img)]) {
    const threshold = otsu(view.data);
    const windows = [Math.max(15, Math.round(view.width / 20)), Math.max(31, Math.round(view.width / 9))];
    // The whole-frame threshold is right for a card filling the frame; the local ones are for the rest. Each mask is
    // built only when the ones before it found nothing.
    const sources: (() => Uint8Array)[] = [
      () => globalMask(view, threshold, true),
      () => globalMask(view, threshold, false),
      ...windows.flatMap(w => [() => localMask(view, w, true), () => localMask(view, w, false)]),
    ];
    const step = Math.max(1, Math.round(view.height / 120));
    // Scan from the middle outwards: a framed code usually sits near the centre.
    const mid = Math.floor(view.height / 2);
    for (const build of sources) {
      const mask = build();
      const on: Lit = (x, y) => mask[y * view.width + x] === 1;
      for (const slope of SLOPES) {
        if (Date.now() > until) return null;
        for (let k = 0; k <= view.height; k += step) {
          for (const y of k === 0 ? [mid] : [mid - k, mid + k]) {
            if (y < 0 || y >= view.height) continue;
            const found = readLine(on, view, y, slope);
            if (found) return found;
          }
        }
      }
    }
  }
  return null;
}
