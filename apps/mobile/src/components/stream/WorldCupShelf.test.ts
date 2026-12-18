import { readFileSync } from 'fs';
import { join } from 'path';

const shelf = readFileSync(join(__dirname, 'WorldCupShelf.tsx'), 'utf8');
const stream = readFileSync(join(__dirname, '../../screens/StreamScreen.tsx'), 'utf8');

it('replaces the invitation banner with the feature and keeps its permanent collection below Quick picks', () => {
  expect(stream).toContain("add('quick-picks'");
  expect(stream).toContain("add('made-for-you'");
  expect(stream.indexOf("add('quick-picks'")).toBeLessThan(stream.indexOf("add('made-for-you'"));
  expect(stream.indexOf("add('world-cup-feature'")).toBeLessThan(stream.indexOf("add('jump-back-in'"));
  expect(stream).toContain('<WorldCupFeature');
  expect(shelf).not.toContain('WorldCupInvitations');
  expect(shelf).not.toContain('listCups');
  expect(stream).toContain('<WorldCupMixCard');
  expect(stream).toContain("if (showWorldCupFeature && worldCup?.mix) add('world-cup-feature'");
  expect(stream).toContain('useDailyWorldCupFeature(worldCup?.mix ? worldCup.owner : null)');
  expect(shelf).toContain('world-cup-feature-seen:${owner}');
  expect(shelf).toContain('AsyncStorage.setItem(key, today)');
  expect(shelf).toContain('mix.songs.slice(0, 4)');
  expect(shelf).toContain('[0, 2].map');
});
