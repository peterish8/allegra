import React from 'react';
jest.mock('react-native', () => ({ View: 'View', StyleSheet: { create: (s: unknown) => s } }));
jest.mock('../../ui', () => ({
  Button: 'Button', EmptyState: 'EmptyState', GUTTER: 16, ListRow: 'ListRow', RowPlaceholder: 'RowPlaceholder',
  SectionHeading: 'Heading', Space: { sm: 12 }, Text: 'Text',
}));
jest.mock('../library/SavedQuickPicks', () => ({ useSavedQuickPicks: () => ({}) }));
const mockHybrid = jest.fn();
const mockPlaylists: { id: string; name: string }[] = [];
jest.mock('../../hooks/useHybridSearch', () => ({ useHybridSearch: (...args: unknown[]) => mockHybrid(...args) }));
jest.mock('../../store/playlistStore', () => ({ usePlaylistStore: (select: (s: unknown) => unknown) => select({ playlists: mockPlaylists }) }));
jest.mock('../../utils/navigationService', () => ({ navigationRef: { navigate: jest.fn() } }));
import { OnlineResults, SearchCategoryResults, SearchLoading } from './SearchCategoryResults';

/** Renders function components (not host strings) so the tree can be read without a renderer. */
function expand(node: React.ReactNode): React.ReactNode {
  return React.Children.map(node, child => {
    if (!React.isValidElement<{ children?: React.ReactNode }>(child)) return child;
    if (typeof child.type === 'function') return expand((child.type as (p: unknown) => React.ReactNode)(child.props));
    return React.cloneElement(child, undefined, expand(child.props.children));
  });
}
function find(node: React.ReactNode, type: string): Record<string, unknown>[] {
  return (React.Children.toArray(node) as React.ReactNode[]).flatMap(child => {
    if (!React.isValidElement<{ children?: React.ReactNode }>(child)) return [];
    return [...(child.type === type ? [child.props as Record<string, unknown>] : []), ...find(child.props.children, type)];
  });
}
const snapshot = (over: Record<string, unknown>) => ({
  query: 'leo', tab: 'albums', generation: 1, status: 'done', items: [], cache: 'miss', loadingMore: false, moreFailed: false, ...over,
});
const album = (id: string, title: string) => ({ key: `ytmusic:album:${id}`, kind: 'album', provider: 'ytmusic', title, artists: [], browseId: id, rank: 0 });
const hybrid = (over: Record<string, unknown> | null, active = true) =>
  mockHybrid.mockReturnValue({ snapshot: over && snapshot(over), loadMore: jest.fn(), retry: jest.fn(), active });

beforeEach(() => { jest.clearAllMocks(); mockPlaylists.length = 0; });

test('each kind asks YouTube Music for its own tab and draws no heading of its own', () => {
  hybrid({ items: [album('a', 'Leo')] });
  for (const [category, tab] of [['Artists', 'artists'], ['Albums', 'albums'], ['Playlists', 'playlists']] as const) {
    const tree = expand(SearchCategoryResults({ query: 'leo', category }));
    expect(mockHybrid).toHaveBeenLastCalledWith('leo', tab, true, `category-${tab}`);
    expect(find(tree, 'Heading')).toEqual([]);
  }
  expect(SearchCategoryResults({ query: 'leo', category: 'All' })).toBeNull();
});

test('waiting shows one placeholder list, never a spinner', () => {
  hybrid(null);
  const tree = expand(OnlineResults({ query: 'leo', tab: 'albums', enabled: true, empty: 'None' }));
  expect(find(tree, 'View').filter(v => v.accessibilityRole === 'progressbar')).toHaveLength(1);
  expect(find(expand(React.createElement(SearchLoading, { rows: 3 })), 'RowPlaceholder')).toHaveLength(3);
});

test('results show a page at a time, with Load more while there are more', () => {
  hybrid({ items: [album('a', 'Leo'), album('b', 'Leo (Telugu)')], continuation: 'NEXT' });
  const tree = expand(OnlineResults({ query: 'leo', tab: 'albums', enabled: true, empty: 'None' }));
  expect(find(tree, 'ListRow').map(r => r.title)).toEqual(['Leo', 'Leo (Telugu)']);
  expect(find(tree, 'Button').map(b => b.label)).toEqual(['Load more']);
});

test('a failure offers one retry and an empty answer says nothing matched', () => {
  hybrid({ status: 'failed' });
  const failed = find(expand(OnlineResults({ query: 'leo', tab: 'playlists', enabled: true, empty: 'No playlists match' })), 'EmptyState');
  expect(failed).toHaveLength(1);
  expect((failed[0].action as { label: string }).label).toBe('Retry results');
  hybrid({ status: 'done' });
  const empty = find(expand(OnlineResults({ query: 'leo', tab: 'playlists', enabled: true, empty: 'No playlists match' })), 'EmptyState');
  expect(empty.map(e => e.title)).toEqual(['No playlists match']);
});

test('a query too short to search online shows nothing', () => {
  hybrid(null, false);
  expect(OnlineResults({ query: 'l', tab: 'artists', enabled: true, empty: 'None' })).toBeNull();
});

test('Playlists heads your own playlists apart from the online ones only when you have a match', () => {
  mockPlaylists.push({ id: 'p1', name: 'Leo nights' });
  hybrid({ items: [] });
  const tree = expand(SearchCategoryResults({ query: 'leo', category: 'Playlists' }));
  expect(find(tree, 'Heading').map(h => h.title)).toEqual(['Your playlists', 'More playlists']);
  expect(find(tree, 'ListRow').map(r => r.title)).toEqual(['Leo nights']);
});
