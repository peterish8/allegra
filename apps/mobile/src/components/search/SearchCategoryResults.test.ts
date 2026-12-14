import React from 'react';
const mockSlots: unknown[] = [];
let mockCursor = 0;
let mockPending: (() => void)[] = [];
type EffectSlot = { deps: unknown[]; cleanup?: () => void };
jest.mock('react', () => ({ ...jest.requireActual('react'),
  useState: (initial: unknown) => {
    const i = mockCursor++;
    if (!(i in mockSlots)) mockSlots[i] = initial;
    return [mockSlots[i], (next: unknown) => { mockSlots[i] = typeof next === 'function' ? next(mockSlots[i]) : next; }];
  },
  useEffect: (effect: () => (() => void) | undefined, deps: unknown[]) => {
    const i = mockCursor++;
    const old = mockSlots[i] as EffectSlot | undefined;
    if (!old || deps.some((d, j) => d !== old.deps[j])) mockPending.push(() => {
      old?.cleanup?.(); mockSlots[i] = { deps, cleanup: effect() };
    });
  },
}));
jest.mock('react-native', () => ({ ActivityIndicator: 'Spinner', ScrollView: 'Scroll', View: 'View', StyleSheet: { create: (s: unknown) => s } }));
jest.mock('../../ui', () => ({ CollectionCard: 'CollectionCard', Button: 'Button', ListRow: 'ListRow', Text: 'Text', Signal: { ink: 'white' }, Space: { md: 16, sm: 8 } }));
jest.mock('../allegra/home', () => ({ SectionHeading: 'Heading' }));
jest.mock('../library/SavedQuickPicks', () => ({ SavedQuickPicks: 'Saved', useSavedQuickPicks: () => ({}) }));
const mockAlbums = jest.fn();
const mockHybrid = jest.fn();
jest.mock('../../services/search/catalogSearch', () => ({ searchAlbums: (...args: unknown[]) => mockAlbums(...args) }));
jest.mock('../../hooks/useHybridSearch', () => ({ useHybridSearch: (...args: unknown[]) => mockHybrid(...args) }));
jest.mock('../../store/playlistStore', () => ({ usePlaylistStore: (select: (s: unknown) => unknown) => select({ playlists: [] }) }));
jest.mock('../../utils/navigationService', () => ({ navigationRef: { navigate: jest.fn() } }));
import { OnlineResults, SearchCategoryResults } from './SearchCategoryResults';
import type { SearchCategory } from '../../store/searchSessionStore';
function render(query: string, category: SearchCategory) {
  mockCursor = 0;
  const node = SearchCategoryResults({ query, category });
  const pending = mockPending; mockPending = []; pending.forEach(run => run());
  return node;
}
function labels(node: React.ReactNode): string[] {
  return React.Children.toArray(node).flatMap(child => {
    if (typeof child === 'string') return [child];
    if (!React.isValidElement<{ children?: React.ReactNode; title?: string; label?: string }>(child)) return [];
    return [child.props.title ?? '', child.props.label ?? '', ...labels(child.props.children)];
  });
}
/** The YouTube Music lists a node asks for, by tab. */
function onlineTabs(node: React.ReactNode): string[] {
  return React.Children.toArray(node).flatMap(child => {
    if (!React.isValidElement<{ children?: React.ReactNode; tab?: string }>(child)) return [];
    return [...(child.type === OnlineResults && child.props.tab ? [child.props.tab] : []), ...onlineTabs(child.props.children)];
  });
}
beforeEach(() => { jest.useFakeTimers(); mockSlots.length = 0; mockCursor = 0; mockPending = []; jest.clearAllMocks(); });
afterEach(() => { for (const slot of mockSlots) (slot as EffectSlot | undefined)?.cleanup?.(); jest.useRealTimers(); });
test('An older album request cannot replace the selected artist category', async () => {
  let albumArrived!: (value: unknown[]) => void;
  mockAlbums.mockReturnValue(new Promise(resolve => { albumArrived = resolve; }));
  render('old-query', 'Albums');
  await jest.advanceTimersByTimeAsync(350);
  render('new-query', 'Artists');
  await jest.advanceTimersByTimeAsync(350);
  albumArrived([{ id: 'old', name: 'Wrong album', artist: 'Old artist' }]);
  await Promise.resolve(); await Promise.resolve();
  const node = render('new-query', 'Artists');
  expect(onlineTabs(node)).toEqual(['artists']);
  expect(labels(node)).not.toContain('Wrong album');
});
test('Failed album search offers retry and successful empty search has a different message', async () => {
  mockAlbums.mockRejectedValue(new Error('offline'));
  render('failed-query', 'Albums');
  await jest.advanceTimersByTimeAsync(350);
  expect(labels(render('failed-query', 'Albums'))).toContain('Retry results');
  mockAlbums.mockResolvedValue([]);
  render('empty-query', 'Albums');
  await jest.advanceTimersByTimeAsync(350);
  const empty = labels(render('empty-query', 'Albums'));
  expect(empty).toContain('No albums match this search.');
  expect(empty).not.toContain('Retry results');
});
test('a query too short to search online shows nothing, not a spinner that never stops', () => {
  mockHybrid.mockReturnValue({ snapshot: null, loadMore: jest.fn(), retry: jest.fn(), active: false });
  expect(OnlineResults({ query: 'l', tab: 'artists', enabled: true, empty: 'None' })).toBeNull();
});

test('Each category asks YouTube Music for its own kind, and none when searching only this phone', () => {
  mockAlbums.mockReturnValue(new Promise(() => undefined));
  expect(onlineTabs(render('leo', 'Artists'))).toEqual(['artists']);
  expect(onlineTabs(render('leo', 'Albums'))).toEqual(['albums']);
  expect(onlineTabs(render('leo', 'Playlists'))).toEqual(['playlists']);
  expect(onlineTabs(render('leo', 'All'))).toEqual([]);
  mockCursor = 0;
  const phone = SearchCategoryResults({ query: 'leo', category: 'Artists', scope: 'On this phone' });
  const enabled = React.Children.toArray(phone).flatMap(function find(child): boolean[] {
    if (!React.isValidElement<{ children?: React.ReactNode; enabled?: boolean }>(child)) return [];
    return [...(child.type === OnlineResults ? [!!child.props.enabled] : []), ...React.Children.toArray(child.props.children).flatMap(find)];
  });
  expect(enabled).toEqual([false]);
});
const snapshot = (over: Record<string, unknown>) => ({
  query: 'leo', tab: 'albums', generation: 1, status: 'done', items: [], cache: 'miss', loadingMore: false, moreFailed: false, ...over,
});
const album = (id: string, title: string) => ({ key: `ytmusic:album:${id}`, kind: 'album', provider: 'ytmusic', title, artists: [], browseId: id, rank: 0 });
test('YouTube Music results show a page at a time, with Load more while there are more', () => {
  const loadMore = jest.fn();
  mockHybrid.mockReturnValue({ snapshot: snapshot({ items: [album('a', 'Leo'), album('b', 'Leo (Telugu)')], continuation: 'NEXT' }), loadMore, retry: jest.fn(), active: true });
  const shown = labels(OnlineResults({ query: 'leo', tab: 'albums', title: 'More albums', enabled: true, empty: 'None' }));
  expect(shown).toEqual(expect.arrayContaining(['More albums', 'Leo', 'Leo (Telugu)', 'Load more']));
  expect(mockHybrid).toHaveBeenCalledWith('leo', 'albums', true, 'category-albums');
  mockHybrid.mockReturnValue({ snapshot: snapshot({ items: [album('a', 'Leo')] }), loadMore, retry: jest.fn(), active: true });
  expect(labels(OnlineResults({ query: 'leo', tab: 'albums', enabled: true, empty: 'None' }))).not.toContain('Load more');
});
test('YouTube Music results offer a retry when they fail and say so when nothing matches', () => {
  mockHybrid.mockReturnValue({ snapshot: snapshot({ status: 'failed' }), loadMore: jest.fn(), retry: jest.fn(), active: true });
  expect(labels(OnlineResults({ query: 'leo', tab: 'playlists', enabled: true, empty: 'No playlists match this search.' }))).toContain('Retry results');
  mockHybrid.mockReturnValue({ snapshot: snapshot({ status: 'done' }), loadMore: jest.fn(), retry: jest.fn(), active: true });
  const empty = labels(OnlineResults({ query: 'leo', tab: 'playlists', enabled: true, empty: 'No playlists match this search.' }));
  expect(empty).toContain('No playlists match this search.');
  expect(empty).not.toContain('Retry results');
});
test('a query too short to search online shows nothing, not a spinner that never stops', () => {
  mockHybrid.mockReturnValue({ snapshot: null, loadMore: jest.fn(), retry: jest.fn(), active: false });
  expect(OnlineResults({ query: 'l', tab: 'artists', enabled: true, empty: 'None' })).toBeNull();
});
