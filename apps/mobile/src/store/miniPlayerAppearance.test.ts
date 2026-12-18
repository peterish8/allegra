/**
 * 1.74.0, Settings → Player → Mini-player appearance: Animated Glow (the default, the existing glow) or Solid (one
 * opaque colour from the cover). The choice survives a restart and adding it changes no other saved setting.
 */
import { readFileSync } from 'fs';
import { join } from 'path';
import { DEFAULT_MINI_PLAYER_APPEARANCE, MINI_PLAYER_APPEARANCES, normalizeMiniPlayerAppearance } from './miniPlayerAppearance';

const mockSaved = new Map<string, string>();
jest.mock('./debouncedStorage', () => ({
  createDebouncedStorage: () => ({
    getItem: (key: string) => mockSaved.get(key) ?? null,
    setItem: (key: string, value: string) => { mockSaved.set(key, value); },
    removeItem: (key: string) => { mockSaved.delete(key); },
    flush: async () => undefined,
  }),
}));

type Store = typeof import('./settingsStore').useSettingsStore;
/** A fresh copy of the settings store, as after an app restart, read from what was saved. */
const restart = async (): Promise<Store> => {
  let store: Store | undefined;
  jest.isolateModules(() => { store = (require('./settingsStore') as typeof import('./settingsStore')).useSettingsStore; });
  await store!.persist.rehydrate();
  return store!;
};

beforeEach(() => mockSaved.clear());

describe('mini player appearance values', () => {
  it('offers Animated Glow and Solid, Animated Glow first and by default', () => {
    expect(MINI_PLAYER_APPEARANCES.map(a => a.value)).toEqual(['animated-glow', 'solid']);
    expect(MINI_PLAYER_APPEARANCES.map(a => a.label)).toEqual(['Animated Glow', 'Solid']);
    expect(DEFAULT_MINI_PLAYER_APPEARANCE).toBe('animated-glow');
  });

  it('reads anything unknown as Animated Glow', () => {
    expect(normalizeMiniPlayerAppearance('solid')).toBe('solid');
    expect(normalizeMiniPlayerAppearance('animated-glow')).toBe('animated-glow');
    for (const odd of [undefined, null, '', 'glow', 'SOLID', 3]) expect(normalizeMiniPlayerAppearance(odd)).toBe('animated-glow');
  });
});

describe('mini player appearance is saved', () => {
  it('starts on Animated Glow for a new install', async () => {
    const store = await restart();
    expect(store.getState().miniPlayerAppearance).toBe('animated-glow');
  });

  it('keeps Solid across a restart', async () => {
    const first = await restart();
    first.getState().setMiniPlayerAppearance('solid');
    expect(first.getState().miniPlayerAppearance).toBe('solid');
    const second = await restart();
    expect(second.getState().miniPlayerAppearance).toBe('solid');
  });

  it('gives an existing user Animated Glow and leaves every other saved setting as it was', async () => {
    const first = await restart();
    const version = first.persist.getOptions().version ?? 0;
    // Settings saved by the release before this one: no appearance key at all.
    mockSaved.set('lyricflow-settings', JSON.stringify({ state: { lyricsSize: 31, canvasEnabled: false, keepScreenOn: true, playerBackground: 'aura' }, version }));
    const store = await restart();
    const state = store.getState();
    expect(state.miniPlayerAppearance).toBe('animated-glow');
    expect(state.lyricsSize).toBe(31);
    expect(state.canvasEnabled).toBe(false);
    expect(state.keepScreenOn).toBe(true);
    expect(state.playerBackground).toBe('aura');
  });

  it('keeps a choice made before the saved settings were read when they hold none', async () => {
    const store = await restart();
    const merge = store.persist.getOptions().merge!;
    const current = { ...store.getState(), miniPlayerAppearance: 'solid' as const };
    expect((merge({ lyricsSize: 31 }, current) as typeof current).miniPlayerAppearance).toBe('solid');
    expect((merge({ miniPlayerAppearance: 'sparkly' }, current) as typeof current).miniPlayerAppearance).toBe('animated-glow');
  });

  it('refuses an unknown value from the setter', async () => {
    const first = await restart();
    first.getState().setMiniPlayerAppearance('solid');
    first.getState().setMiniPlayerAppearance('sparkly' as never);
    expect(first.getState().miniPlayerAppearance).toBe('animated-glow');
  });

  it('reads a damaged saved value as Animated Glow after a restart and keeps the other settings', async () => {
    const first = await restart();
    const version = first.persist.getOptions().version ?? 0;
    // Saved at the current version, so no migration runs: the value is checked as it is read back.
    mockSaved.set('lyricflow-settings', JSON.stringify({ state: { miniPlayerAppearance: 'sparkly', lyricsSize: 31, keepScreenOn: true }, version }));
    const state = (await restart()).getState();
    expect(state.miniPlayerAppearance).toBe('animated-glow');
    expect(state.lyricsSize).toBe(31);
    expect(state.keepScreenOn).toBe(true);
  });

  it('reads a saved Solid back as Solid at the current version', async () => {
    const first = await restart();
    const version = first.persist.getOptions().version ?? 0;
    mockSaved.set('lyricflow-settings', JSON.stringify({ state: { miniPlayerAppearance: 'solid' }, version }));
    expect((await restart()).getState().miniPlayerAppearance).toBe('solid');
  });
});

describe('the setting reaches the mini player and Settings', () => {
  const read = (...parts: string[]) => readFileSync(join(__dirname, '..', ...parts), 'utf8');

  it('is offered under Settings → Player with its own name', () => {
    const settings = read('screens', 'SettingsScreen.tsx');
    expect(settings).toMatch(/label="Mini-player appearance"/);
    expect(settings).toMatch(/settings\.setMiniPlayerAppearance/);
    expect(settings).toMatch(/MINI_PLAYER_APPEARANCES/);
  });

  it('switches the background only, so playback never restarts', () => {
    const background = read('components', 'MiniPlayerBackground.tsx');
    expect(background).toMatch(/useSettingsStore\(s => s\.miniPlayerAppearance\)/);
    expect(background).toMatch(/<MiniPlayerGlow /);
    expect(background).toMatch(/<MiniPlayerSolid /);
    expect(background).not.toMatch(/playerStore|TrackPlayer|play\(|seekTo/);
  });
});


describe('solid header upgrade', () => {
  it('defaults to solid on a new install and resets existing dynamic headers once', async () => {
    expect((await restart()).getState().headerGlow).toBe(false);
    mockSaved.set('lyricflow-settings', JSON.stringify({ state: { headerGlow: true, lyricsSize: 30 }, version: 7 }));
    const upgraded = await restart();
    expect(upgraded.getState().headerGlow).toBe(false);
    expect(upgraded.getState().lyricsSize).toBe(30);
    upgraded.getState().setHeaderGlow(true);
    expect((await restart()).getState().headerGlow).toBe(true);
  });
});
