/* eslint-disable react-hooks/rules-of-hooks -- inspect the feature through deterministic hook adapters. */
import React from 'react';
import type { UnifiedSong } from '../../types/song';

jest.mock('@react-navigation/native', () => ({ useFocusEffect: jest.fn() }));
const mockStorage = {
  getItem: jest.fn(async (_key: string): Promise<string | null> => null),
  setItem: jest.fn(async (_key: string, _value: string): Promise<void> => undefined),
};
jest.mock('@react-native-async-storage/async-storage', () => ({ __esModule: true, default: mockStorage }));
jest.mock('react', () => ({
  ...jest.requireActual('react'),
  useEffect: (effect: () => void | (() => void)) => effect(),
  useState: jest.fn(),
}));
jest.mock('react-native', () => ({ AppState: {}, View: 'View', StyleSheet: { absoluteFill: {}, create: (s: unknown) => s }, useWindowDimensions: () => ({ width: 360 }) }));
jest.mock('expo-linear-gradient', () => ({ LinearGradient: 'LinearGradient' }));
jest.mock('../../services/account/AccountProvider', () => ({ useAccount: jest.fn() }));
jest.mock('../../services/worldCup', () => ({ cupMix: jest.fn(), cupTrack: jest.fn() }));
jest.mock('../../ui', () => ({ CollectionCard: 'CollectionCard', IconButton: 'IconButton', ListRow: 'ListRow', Panel: 'Panel', Radius: { well: 12 }, Space: { md: 16, sm: 8, xs: 4, xxl: 48 }, Surface: { raised: '#17191e' }, Tactile: 'Tactile', Text: 'Text' }));
jest.mock('../allegra/Artwork', () => ({ __esModule: true, default: 'Artwork' }));
jest.mock('../allegra/useArtworkPalette', () => ({ useArtworkPalette: () => ({ primary: '#44aaff', secondary: '#fff000', tertiary: '#ffffff' }) }));
jest.mock('./StreamHome', () => ({ GUTTER: 16 }));

import { WorldCupFeature, WorldCupMixCard } from './WorldCupShelf';

type Element = React.ReactElement<Record<string, unknown>>;
const mix = {
  title: 'Inspired by your World Cup', kind: 'stream' as const,
  songs: Array.from({ length: 6 }, (_, i) => ({ id: String(i), title: `Song ${i}`, artist: 'Artist', highResArt: `https://example.com/${i}.jpg` } as UnifiedSong)),
};
const children = (el: Element) => React.Children.toArray(el.props.children as React.ReactNode) as Element[];
const flushMicrotasks = async () => { await Promise.resolve(); await Promise.resolve(); };

it('renders the first four real covers as four equally sized cells in its permanent collection', () => {
  const card = WorldCupMixCard({ mix, openMix: jest.fn() }) as Element;
  const art = card.props.artwork as Element;
  const mosaic = (art.type as (props: Record<string, unknown>) => Element)(art.props);
  const cells = children(mosaic).flatMap(children);
  expect(cells.map(cell => cell.props.uri)).toEqual(mix.songs.slice(0, 4).map(song => song.highResArt));
  expect(cells.map(cell => cell.props.style)).toEqual(Array(4).fill({ width: 74, height: 74 }));
});

it('loads saved visibility and shows the feature if storage cannot be read', async () => {
  const setVisibility = jest.fn();
  jest.mocked(React.useState).mockReturnValue([null, setVisibility]);
  mockStorage.getItem.mockResolvedValueOnce('dismissed');
  WorldCupFeature({ mix, owner: 'owner', openMix: jest.fn() });
  await flushMicrotasks();
  expect(setVisibility).toHaveBeenCalledWith({ key: 'world-cup-feature:owner', show: false });

  mockStorage.getItem.mockRejectedValueOnce(new Error('storage unavailable'));
  WorldCupFeature({ mix, owner: 'owner', openMix: jest.fn() });
  await flushMicrotasks();
  expect(setVisibility).toHaveBeenLastCalledWith({ key: 'world-cup-feature:owner', show: true });
});

it('dismissing the feature saves the listener choice and leaves the collection playable', async () => {
  const setVisibility = jest.fn();
  jest.mocked(React.useState).mockReturnValue([{ key: 'world-cup-feature:owner', show: true }, setVisibility]);
  const openMix = jest.fn();
  const feature = WorldCupFeature({ mix, owner: 'owner', openMix }) as Element;
  await Promise.resolve();
  setVisibility.mockClear();
  const [cardPress, dismiss] = children(feature);
  (cardPress.props.onPress as () => void)();
  expect(openMix).toHaveBeenCalledWith(mix);
  const close = children(dismiss)[0];
  expect(close.props.icon).toBe('close');
  openMix.mockClear();
  (close.props.onPress as () => void)();
  expect(openMix).not.toHaveBeenCalled();
  expect(setVisibility).toHaveBeenCalledWith({ key: 'world-cup-feature:owner', show: false });
  expect(mockStorage.setItem).toHaveBeenCalledWith('world-cup-feature:owner', 'dismissed');
  jest.mocked(React.useState).mockReturnValue([{ key: 'world-cup-feature:owner', show: false }, setVisibility]);
  expect(WorldCupFeature({ mix, owner: 'owner', openMix })).toBeNull();
  const card = WorldCupMixCard({ mix, openMix }) as Element;
  (card.props.onPress as () => void)();
  expect(openMix).toHaveBeenCalledWith(mix);
});
