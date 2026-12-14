import { contrastWithWhite, hexToHsl, pickSolidSource, solidMiniColor } from './miniSolidColor';

// 1.74.0, owner's Spotify reference: Solid mode paints the mini player one opaque colour taken from the cover,
// darkened and calmed so white text reads, never the reference song's brown.
const hue = (hex: string) => hexToHsl(hex)!.h;
const sat = (hex: string) => hexToHsl(hex)!.s;
const light = (hex: string) => hexToHsl(hex)!.l;

describe('solidMiniColor', () => {
  it('turns orange artwork into a deep burnt orange', () => {
    const out = solidMiniColor('#F57C1F')!;
    expect(hue(out)).toBeGreaterThan(15);
    expect(hue(out)).toBeLessThan(35);
    expect(light(out)).toBeLessThan(0.3);
    expect(sat(out)).toBeGreaterThan(0.3);
  });

  it('turns blue into a muted navy, green into forest and purple into plum', () => {
    const navy = solidMiniColor('#1E88E5')!;
    expect(hue(navy)).toBeGreaterThan(195);
    expect(hue(navy)).toBeLessThan(225);
    const forest = solidMiniColor('#2ECC71')!;
    expect(hue(forest)).toBeGreaterThan(130);
    expect(hue(forest)).toBeLessThan(160);
    const plum = solidMiniColor('#9B59B6')!;
    expect(hue(plum)).toBeGreaterThan(270);
    expect(hue(plum)).toBeLessThan(300);
    for (const c of [navy, forest, plum]) {
      expect(light(c)).toBeLessThan(0.3);
      // Rich, not neon: saturation is capped.
      expect(sat(c)).toBeLessThanOrEqual(0.66);
    }
  });

  it('turns black, white and grey covers into charcoal', () => {
    for (const grey of ['#000000', '#FFFFFF', '#808080', '#7A7D80']) {
      const out = solidMiniColor(grey)!;
      expect(sat(out)).toBeLessThanOrEqual(0.08);
      expect(light(out)).toBeGreaterThanOrEqual(0.12);
      expect(light(out)).toBeLessThanOrEqual(0.2);
    }
  });

  it('always leaves white text a 7:1 contrast, bright yellow included', () => {
    for (const c of ['#FFEB3B', '#00FFFF', '#76FF03', '#F57C1F', '#E91E63', '#FFFFFF', '#000000', '#1E88E5']) {
      expect(contrastWithWhite(solidMiniColor(c)!)).toBeGreaterThanOrEqual(7);
    }
  });

  it('lifts a near-black colour enough to read as a colour, not a hole', () => {
    expect(light(solidMiniColor('#1A0505')!)).toBeGreaterThanOrEqual(0.12);
  });

  it('gives nothing for a missing or broken colour, so the theme surface is used', () => {
    expect(solidMiniColor(undefined)).toBeNull();
    expect(solidMiniColor('')).toBeNull();
    expect(solidMiniColor('not a colour')).toBeNull();
    expect(solidMiniColor('#12')).toBeNull();
  });

  it('reads #RGB and #RRGGBBAA forms', () => {
    expect(solidMiniColor('#F80')).not.toBeNull();
    expect(solidMiniColor('#FF8800CC')).toBe(solidMiniColor('#FF8800'));
  });
});

describe('pickSolidSource', () => {
  it('uses the dominant colour when it has colour in it', () => {
    expect(pickSolidSource({ dominant: { color: '#C0392B' }, vibrant: { color: '#2ECC71' } })).toBe('#C0392B');
  });

  it('skips a grey or black dominant colour for the cover’s vibrant one', () => {
    expect(pickSolidSource({ dominant: { color: '#101010' }, vibrant: { color: '#F57C1F' } })).toBe('#F57C1F');
    expect(pickSolidSource({ dominant: { color: '#101010' }, darkVibrant: { color: '#5A3404' } })).toBe('#5A3404');
  });

  it('picks the most colourful swatch, not the first one that has some colour', () => {
    // A dull brown is listed before a strong red; the red wins.
    expect(pickSolidSource({ dominant: { color: '#151515' }, vibrant: { color: '#8A6A50' }, darkVibrant: { color: '#777070' }, darkMuted: { color: '#B01818' } })).toBe('#B01818');
  });

  it('uses a light swatch when it is the only colour on a grey cover', () => {
    expect(pickSolidSource({ dominant: { color: '#202020' }, muted: { color: '#333333' }, lightVibrant: { color: '#F5B27A' } })).toBe('#F5B27A');
    expect(pickSolidSource({ dominant: { color: '#202020' }, lightMuted: { color: '#B8C7D9' } })).toBe('#B8C7D9');
  });

  it('falls back to the dominant colour for a truly grey cover, and to nothing without a palette', () => {
    expect(pickSolidSource({ dominant: { color: '#202020' }, muted: { color: '#333333' } })).toBe('#202020');
    expect(pickSolidSource(null)).toBeNull();
    expect(pickSolidSource({})).toBeNull();
  });
});
