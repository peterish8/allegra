import * as fs from 'fs';
import * as path from 'path';

const source = fs.readFileSync(path.join(__dirname, 'PlaylistDetailScreen.tsx'), 'utf8');
const searchInput = source.match(/<TextInput\b[\s\S]*?\/>/)?.[0];
const normalHeader = source.match(/\{\s*!isSearchActive \? \(([\s\S]*?)\) : \(/)?.[1] ?? '';

describe('Find within a playlist', () => {
  it('replaces navigation with one opaque search row and hides the cover while searching', () => {
    expect(source).toContain('isSearchActive && styles.searchHeader');
    expect(source).toContain('searchHeader: { backgroundColor: Surface.deep }');
    expect(source).toContain('backgroundColor: Surface.control');
    expect(normalHeader).not.toBe('');
    expect(normalHeader).toContain('label="Find in playlist"');
    expect(normalHeader).toContain('label="Playlist options"');
    expect(source).toContain('isSearchActive ? <View style={{ height: topInset }} />');
    expect(source.match(/<TextInput\b/g)).toHaveLength(1);
    expect(source).toContain('label="Cancel" onPress={closeSearch}');
    expect(source).toMatch(/const closeSearch = useCallback\(\(\) => \{[\s\S]*?setSearchQuery\(''\);[\s\S]*?setIsSearchActive\(false\);/);
    expect(source).not.toMatch(/<Tactile[^>]*accessibilityLabel="Find in playlist"/);
  });

  it('keeps plain back and options controls in the normal header', () => {
    expect(normalHeader).toMatch(/icon="arrow-back" label="Back" variant="plain"/);
    expect(normalHeader).toMatch(/icon="ellipsis-vertical" label="Playlist options" variant="plain"/);
    expect(normalHeader).not.toMatch(/shape="disc"/);
  });

  it('opens search without bringing up the keyboard until the field is tapped', () => {
    expect(searchInput).toContain('accessibilityLabel="Find in playlist"');
    expect(searchInput).not.toMatch(/\bautoFocus\b/);
    expect(source).not.toMatch(/\.focus\s*\(/);
  });
});
