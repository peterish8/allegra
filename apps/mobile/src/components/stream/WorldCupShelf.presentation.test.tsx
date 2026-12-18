/* eslint-disable react-hooks/rules-of-hooks -- inspect the feature through deterministic hook adapters. */
import React from 'react';
import { useFocusEffect } from '@react-navigation/native';
import { AppState } from 'react-native';
import type { UnifiedSong } from '../../types/song';

jest.mock('@react-navigation/native', () => ({ useFocusEffect: jest.fn() }));
const mockStorage = {
  getItem: jest.fn(async (_key: string): Promise<string | null> => null),
  setItem: jest.fn(async (_key: string, _value: string): Promise<void> => undefined),
};
jest.mock('@react-native-async-storage/async-storage', () => ({ __esModule: true, default: mockStorage }));
jest.mock('react', () => ({
  ...jest.requireActual('react'),
  useCallback: (callback: unknown) => callback,
  useState: jest.fn(),
}));
jest.mock('react-native', () => ({ AppState: { currentState: 'active', addEventListener: jest.fn(() => ({ remove: jest.fn() })) }, View: 'View', StyleSheet: { absoluteFill: {}, create: (s: unknown) => s }, useWindowDimensions: () => ({ width: 360 }) }));
jest.mock('expo-linear-gradient', () => ({ LinearGradient: 'LinearGradient' }));
jest.mock('../../services/account/AccountProvider', () => ({ useAccount: jest.fn() }));
jest.mock('../../services/worldCup', () => ({ cupMix: jest.fn(), cupTrack: jest.fn() }));
jest.mock('../../ui', () => ({ CollectionCard: 'CollectionCard', IconButton: 'IconButton', Radius: { well: 12 }, Space: { md: 16, sm: 8, xs: 4, xxl: 48 }, Surface: { raised: '#17191e' }, Tactile: 'Tactile', Text: 'Text' }));
jest.mock('../allegra/Artwork', () => ({ __esModule: true, default: 'Artwork' }));
jest.mock('../allegra/useArtworkPalette', () => ({ useArtworkPalette: () => ({ primary: '#44aaff', secondary: '#fff000', tertiary: '#ffffff' }) }));
jest.mock('./StreamHome', () => ({ GUTTER: 16 }));

import { useDailyWorldCupFeature, WorldCupFeature, WorldCupMixCard } from './WorldCupShelf';

type Element = React.ReactElement<Record<string, unknown>>;
const mix = {
  title: 'Inspired by your World Cup', kind: 'stream' as const,
  songs: Array.from({ length: 6 }, (_, i) => ({ id: String(i), title: `Song ${i}`, artist: 'Artist', highResArt: `https://example.com/${i}.jpg` } as UnifiedSong)),
};
const children = (el: Element) => React.Children.toArray(el.props.children as React.ReactNode) as Element[];
const flushMicrotasks = async () => { await Promise.resolve(); await Promise.resolve(); await Promise.resolve(); await Promise.resolve(); };

it('renders the first four real covers as four equally sized cells in its permanent collection', () => {
  const card = WorldCupMixCard({ mix, openMix: jest.fn() }) as Element;
  const art = card.props.artwork as Element;
  const mosaic = (art.type as (props: Record<string, unknown>) => Element)(art.props);
  const cells = children(mosaic).flatMap(children);
  expect(cells.map(cell => cell.props.uri)).toEqual(mix.songs.slice(0, 4).map(song => song.highResArt));
  expect(cells.map(cell => cell.props.style)).toEqual(Array(4).fill({ width: 74, height: 74 }));
});

const recorded = new Map<string, string>();
const today = new Date(2026, 11, 18, 23, 50);
beforeEach(() => {
  jest.clearAllMocks();
  recorded.clear();
  mockStorage.getItem.mockImplementation(async key => recorded.get(key) ?? null);
  mockStorage.setItem.mockImplementation(async (key, value) => { recorded.set(key, value); });
  jest.useFakeTimers();
  jest.setSystemTime(today);
});
afterEach(() => jest.useRealTimers());

function openVisit(owner: string | null) {
  const setShownOwner = jest.fn();
  jest.mocked(React.useState).mockReturnValue([null, setShownOwner]);
  const promo = useDailyWorldCupFeature(owner);
  const effect = jest.mocked(useFocusEffect).mock.lastCall?.[0];
  if (!effect) throw new Error('Expected a focus effect.');
  const clean = effect();
  return { setShownOwner, dismiss: promo.dismiss, clean: () => { if (typeof clean === 'function') clean(); } };
}

it('records the first eligible visit immediately and suppresses later visits until the next local day', async () => {
  const first = openVisit('daily');
  await flushMicrotasks();
  expect(first.setShownOwner).toHaveBeenLastCalledWith('daily');
  expect(recorded.get('world-cup-feature-seen:daily')).toBe(today.toDateString());
  first.clean();

  const second = openVisit('daily');
  await flushMicrotasks();
  expect(second.setShownOwner).not.toHaveBeenCalledWith('daily');
  second.clean();

  const tomorrow = new Date(2026, 11, 19, 0, 5);
  jest.setSystemTime(tomorrow);
  const nextDay = openVisit('daily');
  await flushMicrotasks();
  expect(nextDay.setShownOwner).toHaveBeenLastCalledWith('daily');
  expect(recorded.get('world-cup-feature-seen:daily')).toBe(tomorrow.toDateString());
  nextDay.clean();
});

it('does not show an impression already stored today, but keeps another account eligible', async () => {
  recorded.set('world-cup-feature-seen:previous-process', today.toDateString());
  const old = openVisit('previous-process');
  await flushMicrotasks();
  expect(old.setShownOwner).not.toHaveBeenCalledWith('previous-process');
  old.clean();

  const other = openVisit('other-account');
  await flushMicrotasks();
  expect(other.setShownOwner).toHaveBeenLastCalledWith('other-account');
  other.clean();
});

it('dismisses on background and does not show again on foreground on the same day', async () => {
  const visit = openVisit('foreground');
  await flushMicrotasks();
  expect(visit.setShownOwner).toHaveBeenLastCalledWith('foreground');
  const change = jest.mocked(AppState.addEventListener).mock.lastCall?.[1];
  if (!change) throw new Error('Expected an AppState listener.');
  change('background');
  expect(visit.setShownOwner).toHaveBeenLastCalledWith(null);
  visit.setShownOwner.mockClear();
  change('active');
  await flushMicrotasks();
  expect(visit.setShownOwner).not.toHaveBeenCalledWith('foreground');
  visit.clean();
});

it('does not claim an impression when leaving before storage responds or when no mix is ready', async () => {
  let resolveRead: (value: string | null) => void = () => {};
  mockStorage.getItem.mockImplementationOnce(() => new Promise(resolve => { resolveRead = resolve; }));
  const early = openVisit('not-yet');
  early.clean();
  resolveRead(null);
  await flushMicrotasks();
  expect(early.setShownOwner).not.toHaveBeenCalledWith('not-yet');
  expect(mockStorage.setItem).not.toHaveBeenCalled();
  const empty = openVisit(null);
  expect(mockStorage.getItem).toHaveBeenCalledTimes(1);
  empty.clean();
  const next = openVisit('not-yet');
  await flushMicrotasks();
  expect(next.setShownOwner).toHaveBeenLastCalledWith('not-yet');
  next.clean();
});

it('keeps the once-a-day limit in memory if local storage fails', async () => {
  mockStorage.getItem.mockRejectedValueOnce(new Error('read failed'));
  mockStorage.setItem.mockRejectedValueOnce(new Error('write failed'));
  const first = openVisit('storage-failure');
  await flushMicrotasks();
  expect(first.setShownOwner).toHaveBeenLastCalledWith('storage-failure');
  first.dismiss();
  expect(first.setShownOwner).toHaveBeenLastCalledWith(null);
  first.clean();
  const again = openVisit('storage-failure');
  await flushMicrotasks();
  expect(again.setShownOwner).not.toHaveBeenCalledWith('storage-failure');
  again.clean();
});

it('closes the large card without opening it or removing the permanent collection', () => {
  const openMix = jest.fn();
  const onDismiss = jest.fn();
  const feature = WorldCupFeature({ mix, openMix, onDismiss }) as Element;
  const [cardPress, dismiss] = children(feature);
  (cardPress.props.onPress as () => void)();
  expect(openMix).toHaveBeenCalledWith(mix);
  openMix.mockClear();

  const close = children(dismiss)[0];
  expect(close.props.icon).toBe('close');
  (close.props.onPress as () => void)();
  expect(onDismiss).toHaveBeenCalledTimes(1);
  expect(openMix).not.toHaveBeenCalled();
  const card = WorldCupMixCard({ mix, openMix }) as Element;
  (card.props.onPress as () => void)();
  expect(openMix).toHaveBeenCalledWith(mix);
});
