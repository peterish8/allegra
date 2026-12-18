import * as fs from 'fs';
import * as path from 'path';

const source = fs.readFileSync(path.join(__dirname, 'PlaylistDetailScreen.tsx'), 'utf8');
const searchInput = source.match(/<TextInput\b[\s\S]*?\/>/)?.[0];

describe('Find within a playlist', () => {
  it('hides the pull-down search launcher while the header input is visible', () => {
    expect(source).toMatch(/!isEditMode && !isSearchActive \? \(\s*<Tactile[^>]*onPress=\{\(\) => setIsSearchActive\(true\)\}/);
    expect(source).toContain('!isEditMode && isSearchActive ? <View style={styles.findTarget} />');
    expect(source).toMatch(/!isSearchActive \? \([\s\S]*?\) : \(\s*<View style=\{styles\.searchRow\}>\s*<View style=\{styles\.search\}>\s*<Ionicons[^\n]+\n\s*<TextInput/);
  });

  it('opens search without bringing up the keyboard until the field is tapped', () => {
    expect(searchInput).toContain('accessibilityLabel="Find in playlist"');
    expect(searchInput).not.toMatch(/\bautoFocus\b/);
    expect(source).not.toMatch(/\.focus\s*\(/);
  });
});
