import { readFileSync } from 'fs';
import { join } from 'path';

const shelf = readFileSync(join(__dirname, 'WorldCupShelf.tsx'), 'utf8');
const stream = readFileSync(join(__dirname, '../../screens/StreamScreen.tsx'), 'utf8');

it('keeps recommendations below Quick picks, with a permanent collection independent of the dismissible feature', () => {
  expect(stream).toContain("add('quick-picks'");
  expect(stream).toContain("add('made-for-you'");
  expect(stream.indexOf("add('quick-picks'")).toBeLessThan(stream.indexOf("add('made-for-you'"));
  expect(stream).toContain('<WorldCupFeature');
  expect(stream).toContain('<WorldCupMixCard');
  expect(shelf).toContain("AsyncStorage.setItem(key, 'dismissed')");
  expect(shelf).toContain('world-cup-feature:${owner}');
  expect(shelf).toContain('mix.songs.slice(0, 4)');
  expect(shelf).toContain('[0, 2].map');
});
