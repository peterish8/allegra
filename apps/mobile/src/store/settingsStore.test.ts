jest.mock('react-native', () => ({ AppState: { addEventListener: jest.fn(() => ({ remove: jest.fn() })) } }));

import { DEFAULT_LYRICS_DELAY, DEFAULT_LYRICS_SIZE, dropRetiredSettings, isCardPlayerBackground, lyricsTextStyle, migrateLyricsDelay, normalizeMiniPlayerBackground, normalizePlayerBackground, normalizePlayerLayout, playerBackgroundChange, useSettingsStore } from './settingsStore';

describe('lyrics timing', () => {
  it('starts in sync', () => {
    expect(DEFAULT_LYRICS_DELAY).toBe(0);
  });

  // −1.2 was the old default, so a saved −1.2 was never chosen: it lit every line 1.2 s late.
  it('moves the old untouched default to in sync', () => {
    expect(migrateLyricsDelay(4, -1.2)).toBe(0);
    expect(migrateLyricsDelay(3, -1.2)).toBe(0);
  });

  it('keeps a timing someone set, even the same number once they are on the new version', () => {
    expect(migrateLyricsDelay(4, 0.4)).toBe(0.4);
    expect(migrateLyricsDelay(4, -2)).toBe(-2);
    expect(migrateLyricsDelay(5, -1.2)).toBe(-1.2);
  });

  it('falls back to in sync for a missing or broken value', () => {
    expect(migrateLyricsDelay(4, undefined)).toBe(0);
    expect(migrateLyricsDelay(4, Number.NaN)).toBe(0);
    expect(migrateLyricsDelay(4, 'late')).toBe(0);
  });
});

describe('normalizePlayerBackground', () => {
  it('keeps the two backgrounds that still exist', () => {
    expect(normalizePlayerBackground('apple')).toBe('apple');
    expect(normalizePlayerBackground('blend')).toBe('blend');
  });

  it('keeps the shader wash and YouTube Music', () => {
    expect(normalizePlayerBackground('aura')).toBe('aura');
    expect(normalizePlayerBackground('youtube')).toBe('youtube');
  });

  it('moves the retired glow background to Apple + glow', () => {
    expect(normalizePlayerBackground('glow')).toBe('blend');
  });

  it('falls back to Apple + glow for anything unknown', () => {
    expect(normalizePlayerBackground(undefined)).toBe('blend');
    expect(normalizePlayerBackground(42)).toBe('blend');
  });
});

describe('lyricsTextStyle', () => {
  it('keeps the player default at medium / normal / left', () => {
    expect(lyricsTextStyle(28, 'normal')).toEqual({ fontSize: 28, lineHeight: 34, marginVertical: 16, textAlign: 'left' });
  });

  it('follows text size, line spacing and alignment', () => {
    const style = lyricsTextStyle(34, 'relaxed', 'center');
    expect(style.fontSize).toBeGreaterThan(28);
    expect(style.marginVertical).toBeGreaterThan(16);
    expect(style.textAlign).toBe('center');
    expect(lyricsTextStyle(24, 'compact').fontSize).toBeLessThan(28);
  });

  it('keeps a custom size in range', () => {
    expect(lyricsTextStyle(90, 'normal').fontSize).toBe(44);
    expect(lyricsTextStyle(4, 'normal').fontSize).toBe(20);
    expect(lyricsTextStyle(Number.NaN, 'normal').fontSize).toBe(DEFAULT_LYRICS_SIZE);
  });
});

describe('line spacing', () => {
  // Line spacing is its own setting: it moves lines apart without changing the text size.
  it('changes only the gap between lines, never the text size', () => {
    const compact = lyricsTextStyle(30, 'compact');
    const relaxed = lyricsTextStyle(30, 'relaxed');
    expect(relaxed.fontSize).toBe(compact.fontSize);
    expect(relaxed.lineHeight).toBe(compact.lineHeight);
    expect(relaxed.marginVertical).toBeGreaterThan(compact.marginVertical);
  });

  it('keeps the gap when the text size changes', () => {
    expect(lyricsTextStyle(22, 'relaxed').marginVertical).toBe(lyricsTextStyle(40, 'relaxed').marginVertical);
  });
});

describe('dropRetiredSettings', () => {
  it('drops the removed preview and token settings from a saved copy', () => {
    const saved = { ytVideoPreview: true, youtubeApiKey: 'k', appleMusicToken: 'a', tidalToken: 't', lyricsSize: 30 };
    expect(dropRetiredSettings(saved)).toEqual({ lyricsSize: 30 });
  });

  it('treats a missing or broken saved copy as empty', () => {
    expect(dropRetiredSettings(undefined)).toEqual({});
    expect(dropRetiredSettings('oops')).toEqual({});
  });
});

describe('playerBackgroundChange', () => {
  it('opens Cover glow on its artwork card', () => {
    expect(playerBackgroundChange('aura')).toEqual({ playerBackground: 'aura', playerCoverFull: false });
  });

  it('leaves the cover size alone for the other styles', () => {
    expect(playerBackgroundChange('youtube')).toEqual({ playerBackground: 'youtube' });
    expect(playerBackgroundChange('blend')).toEqual({ playerBackground: 'blend' });
  });
});

describe('isCardPlayerBackground', () => {
  it('is the two styles that show the artwork as a card', () => {
    expect(isCardPlayerBackground('youtube')).toBe(true);
    expect(isCardPlayerBackground('aura')).toBe(true);
    expect(isCardPlayerBackground('apple')).toBe(false);
    expect(isCardPlayerBackground('blend')).toBe(false);
  });
});

describe('normalizeMiniPlayerBackground', () => {
  it('keeps every style the pill has', () => {
    for (const v of ['glow', 'tint', 'glass', 'black'] as const) expect(normalizeMiniPlayerBackground(v)).toBe(v);
  });

  it('falls back to the glow for anything unknown', () => {
    expect(normalizeMiniPlayerBackground(undefined)).toBe('glow');
    expect(normalizeMiniPlayerBackground('neon')).toBe('glow');
  });
});

describe('player layout', () => {
  it('keeps the two layouts and reads anything else as the app\'s own player', () => {
    expect(normalizePlayerLayout('spotify')).toBe('spotify');
    expect(normalizePlayerLayout('luvlyrics')).toBe('luvlyrics');
    expect(normalizePlayerLayout('Spotify')).toBe('luvlyrics');
    expect(normalizePlayerLayout(undefined)).toBe('luvlyrics');
    expect(normalizePlayerLayout(42)).toBe('luvlyrics');
  });

  it('restores a saved layout, repairs a damaged one and keeps the one in memory when none was saved', () => {
    const merge = useSettingsStore.persist.getOptions().merge!;
    const current = useSettingsStore.getState();
    expect(merge({ playerLayout: 'spotify' }, current).playerLayout).toBe('spotify');
    expect(merge({ playerLayout: 'stacked' }, current).playerLayout).toBe('luvlyrics');
    expect(merge({}, { ...current, playerLayout: 'spotify' }).playerLayout).toBe('spotify');
    expect(merge(undefined, current).playerLayout).toBe('luvlyrics');
  });
});

describe('saved ambient settings', () => {
  it('falls back to a valid delay and retains the current toggle for malformed values', () => {
    const merge = useSettingsStore.persist.getOptions().merge!;
    const current = { ...useSettingsStore.getState(), ambientAuto: false, ambientIdleSeconds: 60 as const };
    const restored = merge({ ambientAuto: 'true', ambientIdleSeconds: 17 }, current);
    expect(restored.ambientAuto).toBe(false);
    expect(restored.ambientIdleSeconds).toBe(30);
  });

  it('keeps current settings when a saved copy has no ambient options', () => {
    const merge = useSettingsStore.persist.getOptions().merge!;
    const current = { ...useSettingsStore.getState(), ambientAuto: false, ambientIdleSeconds: 60 as const };
    const restored = merge({}, current);
    expect(restored.ambientAuto).toBe(false);
    expect(restored.ambientIdleSeconds).toBe(60);
  });
});

it('resets existing dynamic headers to solid exactly once, then keeps a manual choice', async () => {
  const options = useSettingsStore.persist.getOptions();
  expect(useSettingsStore.getState().headerGlow).toBe(false);
  expect(await options.migrate!({ headerGlow: true }, 7)).toMatchObject({ headerGlow: false });
  expect(await options.migrate!({ headerGlow: true }, 8)).toMatchObject({ headerGlow: true });
  expect(options.merge!({ headerGlow: true }, useSettingsStore.getState()).headerGlow).toBe(true);
});
