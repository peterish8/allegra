// The sidebar's eight icons and the listener's own circle, each as a back and a front part so the front can move. Usage: node icons.mjs <out folder>
// Writes <name>-back.png and <name>-front.png as masks for glass_icons.py, and line.json with the line drawings.
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import sharp from 'sharp';

const out = process.argv[2]; mkdirSync(out, { recursive: true });
const s = (d, w) => `<path d="${d}" fill="none" stroke="#fff" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round"/>`;
const f = (d) => `<path d="${d}" fill="#fff"/>`;
const c = (x, y, r) => `<circle cx="${x}" cy="${y}" r="${r}" fill="#fff"/>`;
const r = (x, y, w, h, q) => `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${q}" fill="#fff"/>`;
const body = (x, y, w, h) => f(`M${x - w / 2} ${y + h}C${x - w / 2} ${y + h * 0.35} ${x - w * 0.28} ${y} ${x} ${y}S${x + w / 2} ${y + h * 0.35} ${x + w / 2} ${y + h}Q${x + w / 2} ${y + h + 1.6} ${x + w / 2 - 1.6} ${y + h + 1.6}H${x - w / 2 + 1.6}Q${x - w / 2} ${y + h + 1.6} ${x - w / 2} ${y + h}Z`);

/** Full shapes for the glass: [back, front]. */
export const solid = {
  stats: [r(1.6, 11, 5.6, 11, 2.8) + r(16.8, 7.4, 5.6, 14.6, 2.8), r(9.1, 2, 5.8, 20, 2.9)],
  downloads: [s('M3.4 14.6V17.2A3.4 3.4 0 0 0 6.8 20.6H17.2A3.4 3.4 0 0 0 20.6 17.2V14.6', 3.7), s('M12 3.2V13.4M7.2 9.2L12 14L16.8 9.2', 3.7)],
  import: [c(14.2, 12, 8.4), s('M2.8 12H13.4M9 7.2L13.8 12L9 16.8', 3.5)],
  friends: [c(16.6, 7.6, 3.7) + body(16.6, 12.6, 11, 7.2), c(8.4, 7, 4.4) + body(8.4, 12.8, 13.4, 7.8)],
  scan: [s('M3.2 8.4V6.6A3.4 3.4 0 0 1 6.6 3.2H8.4M15.6 3.2H17.4A3.4 3.4 0 0 1 20.8 6.6V8.4M20.8 15.6V17.4A3.4 3.4 0 0 1 17.4 20.8H15.6M8.4 20.8H6.6A3.4 3.4 0 0 1 3.2 17.4V15.6', 3.3), r(4.6, 10.1, 14.8, 3.8, 1.9)],
  devices: [r(1.6, 3.4, 16.6, 14.6, 3.2), r(13, 8.4, 9.4, 14, 3)],
  settings: [s('M2.9 7.2H21.1M2.9 16.8H21.1', 3.1), c(15.8, 7.2, 4.1) + c(8.2, 16.8, 4.1)],
  about: [c(12, 12, 10.2), c(12, 7.3, 2) + s('M12 11.8V17', 3.5)],
  // The listener's own circle: the clear piece is the whole lens, and a picture or a letter can take the silver one's place.
  you: [c(12, 12, 13), c(12, 8.6, 4) + body(12, 14.2, 13, 6.2)]
};

/** The same eight as quiet lines, 1.7 wide: [back, front]. */
export const line = {
  stats: [s('M4.5 13.5V19.5M19.5 10V19.5', 1.7), s('M12 4.5V19.5', 1.7)],
  downloads: [s('M4 15.2V17A3 3 0 0 0 7 20H17A3 3 0 0 0 20 17V15.2', 1.7), s('M12 4V14.6M7.8 10.6L12 14.8L16.2 10.6', 1.7)],
  import: [s('M9.2 5.9A8 8 0 1 1 9.2 18.1', 1.7), s('M2.8 12H13.6M10 8.2L13.8 12L10 15.8', 1.7)],
  friends: [s('M15.6 4.6A3.4 3.4 0 0 1 15.6 11.2M17.6 14.4C20 15 21.3 16.9 21.3 19.4', 1.7), s('M8.9 11.4A3.5 3.5 0 1 0 8.9 4.4A3.5 3.5 0 0 0 8.9 11.4ZM2.7 19.4C2.7 16.3 5.3 14.4 8.9 14.4S15.1 16.3 15.1 19.4', 1.7)],
  scan: [s('M4 8V7A3 3 0 0 1 7 4H8M16 4H17A3 3 0 0 1 20 7V8M20 16V17A3 3 0 0 1 17 20H16M8 20H7A3 3 0 0 1 4 17V16', 1.7), s('M7 12H17', 1.7)],
  devices: [s('M10.6 17H5.2A2.4 2.4 0 0 1 2.8 14.6V6.9A2.4 2.4 0 0 1 5.2 4.5H15.8A2.4 2.4 0 0 1 18.2 6.9V7.2', 1.7), s('M15.8 10H19.2A2 2 0 0 1 21.2 12V18A2 2 0 0 1 19.2 20H15.8A2 2 0 0 1 13.8 18V12A2 2 0 0 1 15.8 10Z', 1.7)],
  settings: [s('M3.5 7.5H12.8M19.2 7.5H20.5M3.5 16.5H4.8M11.2 16.5H20.5', 1.7), s('M16 10.5A3 3 0 1 0 16 4.5A3 3 0 0 0 16 10.5ZM8 19.5A3 3 0 1 0 8 13.5A3 3 0 0 0 8 19.5Z', 1.7)],
  about: [s('M12 20.5A8.5 8.5 0 1 0 12 3.5A8.5 8.5 0 0 0 12 20.5Z', 1.7), s('M12 11.4V16M12 8V8.05', 1.9)]
};

for (const [name, parts] of Object.entries(solid)) for (const [i, part] of parts.entries()) {
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="-2 -2 28 28" width="960" height="960"><rect x="-2" y="-2" width="28" height="28" fill="#000"/>${part}</svg>`;
  await sharp(Buffer.from(svg)).png().toFile(join(out, `${name}-${i ? 'front' : 'back'}.png`));
}
writeFileSync(join(out, 'line.json'), JSON.stringify(line));
