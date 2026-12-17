/**
 * Reading a LuvLyrics code from a photo (a camera frame or a screenshot): Skia decodes the file and scales it down to
 * at most SCAN_MAX pixels a side, its pixels become greyscale, and packages/shared/luvCode finds and reads the bars.
 * Small on purpose: the decoder runs on the JavaScript thread between frames.
 */
import { AlphaType, ColorType, Skia } from '@shopify/react-native-skia';
import { decodeLuvCodeImage, type GreyImage, type LuvCodePayload } from '@shared/luvCode';

/** The longest side a frame is read at: enough for a code across half the frame, quick to scan. */
export const SCAN_MAX = 640;

/** The longest one frame may hold the JavaScript thread; the next frame is read a moment later. */
export const SCAN_BUDGET_MS = 450;

/** RGBA bytes -> one luma byte a pixel (Rec. 601 weights). */
export function toGrey(rgba: ArrayLike<number>, width: number, height: number): GreyImage {
  const data = new Uint8Array(width * height);
  for (let i = 0, p = 0; i < data.length; i++, p += 4) data[i] = (rgba[p] * 299 + rgba[p + 1] * 587 + rgba[p + 2] * 114) / 1000;
  return { data, width, height };
}

/** The size a frame is scaled to, keeping its shape. */
export function scanSize(width: number, height: number, max = SCAN_MAX): { width: number; height: number } {
  const scale = Math.min(1, max / Math.max(width, height));
  return { width: Math.max(1, Math.round(width * scale)), height: Math.max(1, Math.round(height * scale)) };
}

/** A photo on the phone -> the code in it, or null (no code, or the file could not be read). */
export async function readCodeFromPhoto(uri: string, budgetMs?: number, sides: readonly number[] = [SCAN_MAX]): Promise<LuvCodePayload | null> {
  for (const side of sides) {
    const found = await readAtSize(uri, budgetMs, side);
    if (found) return found;
  }
  return null;
}

/** How tall the centre band is, as a share of the upright frame's width: the on-screen frame plus room to aim loosely. */
export const BAND_RATIO = 0.55;

/** The width the centre band is read at: about 8 pixels a bar for a code that fills the on-screen frame. */
export const BAND_WIDTH = 800;

/** Where the centre band sits in a raw still, and the size it is read at. */
export interface BandPlan {
  /** The still is sideways (the camera hands over raw sensor stills): the band is turned upright as it is drawn. */
  turn: boolean;
  /** The band in the still's own pixels. */
  src: { x: number; y: number; width: number; height: number };
  /** The upright band as it is read. */
  out: { width: number; height: number };
}

/**
 * The centre band of a still, upright: the code sits across the frame's middle, so reading just that band at a good
 * size beats reading the whole frame small. A sideways still is turned here rather than left to the decoder, which
 * would otherwise spend its time on the wrong view first. Upside-down needs no turn: the decoder reads both ways.
 */
export function bandPlan(width: number, height: number, outWidth = BAND_WIDTH, ratio = BAND_RATIO): BandPlan {
  const turn = width > height;
  const across = Math.min(width, height);
  const along = Math.max(width, height);
  const band = Math.min(along, Math.max(1, Math.round(across * ratio)));
  const start = Math.round((along - band) / 2);
  const scale = Math.min(1, outWidth / across);
  const out = { width: Math.max(1, Math.round(across * scale)), height: Math.max(1, Math.round(band * scale)) };
  const src = turn ? { x: start, y: 0, width: band, height: across } : { x: 0, y: start, width: across, height: band };
  return { turn, src, out };
}

/** A camera still -> the code across its centre band, or null. The quick read the scanner makes on most stills. */
export async function readCodeFromBand(uri: string, budgetMs?: number): Promise<LuvCodePayload | null> {
  try {
    const image = Skia.Image.MakeImageFromEncoded(await Skia.Data.fromURI(uri));
    if (!image) return null;
    const plan = bandPlan(image.width(), image.height());
    const surface = Skia.Surface.Make(plan.out.width, plan.out.height);
    if (!surface) return null;
    const canvas = surface.getCanvas();
    const { src, out } = plan;
    if (plan.turn) {
      // A quarter turn: the band's height in the still becomes the upright band's width.
      canvas.translate(out.width, 0);
      canvas.rotate(90, 0, 0);
      canvas.drawImageRect(image, Skia.XYWHRect(src.x, src.y, src.width, src.height), Skia.XYWHRect(0, 0, out.height, out.width), Skia.Paint());
    } else {
      canvas.drawImageRect(image, Skia.XYWHRect(src.x, src.y, src.width, src.height), Skia.XYWHRect(0, 0, out.width, out.height), Skia.Paint());
    }
    surface.flush();
    const pixels = surface.makeImageSnapshot().readPixels(0, 0, { width: out.width, height: out.height, colorType: ColorType.RGBA_8888, alphaType: AlphaType.Unpremul });
    if (!pixels) return null;
    return decodeLuvCodeImage(toGrey(pixels, out.width, out.height), budgetMs);
  } catch {
    return null;
  }
}

/** The sizes a picked photo is tried at: the quick one first, then larger, for a code that is small in the picture. */
export const PHOTO_SIDES: readonly number[] = [SCAN_MAX, 1280, 1920];

async function readAtSize(uri: string, budgetMs: number | undefined, side: number): Promise<LuvCodePayload | null> {
  try {
    const data = await Skia.Data.fromURI(uri);
    const image = Skia.Image.MakeImageFromEncoded(data);
    if (!image) return null;
    const size = scanSize(image.width(), image.height(), side);
    const surface = Skia.Surface.Make(size.width, size.height);
    if (!surface) return null;
    surface.getCanvas().drawImageRect(image, Skia.XYWHRect(0, 0, image.width(), image.height()), Skia.XYWHRect(0, 0, size.width, size.height), Skia.Paint());
    surface.flush();
    const pixels = surface.makeImageSnapshot().readPixels(0, 0, { width: size.width, height: size.height, colorType: ColorType.RGBA_8888, alphaType: AlphaType.Unpremul });
    if (!pixels) return null;
    return decodeLuvCodeImage(toGrey(pixels, size.width, size.height), budgetMs);
  } catch {
    return null;
  }
}

/** The still size the scanner asks for: long enough that a code across the frame reads, small enough to stay quick. */
const PICTURE_LONG = { min: 1600, max: 2600, ideal: 2048 } as const;

/**
 * From the camera's offered still sizes ("4032x3024", …), the one the scanner should take: 4:3 (the whole sensor) with
 * the long side nearest 2048, or any shape in range, or undefined to leave the camera's own choice. The phone's full
 * size is slow to save and read; its smallest leaves the bars a few pixels wide.
 */
export function pickPictureSize(sizes: readonly string[]): string | undefined {
  const parsed = sizes.flatMap(size => {
    const match = /^(\d+)x(\d+)$/.exec(size);
    if (!match) return [];
    const a = Number(match[1]);
    const b = Number(match[2]);
    const long = Math.max(a, b);
    if (long < PICTURE_LONG.min || long > PICTURE_LONG.max) return [];
    return [{ size, long, fourThree: Math.abs(long / Math.min(a, b) - 4 / 3) < 0.02 }];
  });
  const pool = parsed.some(p => p.fourThree) ? parsed.filter(p => p.fourThree) : parsed;
  pool.sort((p, q) => Math.abs(p.long - PICTURE_LONG.ideal) - Math.abs(q.long - PICTURE_LONG.ideal));
  return pool[0]?.size;
}
