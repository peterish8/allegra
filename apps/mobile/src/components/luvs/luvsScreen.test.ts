import { readFileSync } from 'fs';
import { join } from 'path';

const read = (rel: string) => readFileSync(join(__dirname, '..', '..', rel), 'utf8');

// Owner, 1.76.0: Luvs shows only the song's name; the artists are behind an (i) that lists each one with a photo,
// in credit order. Swipes land without swinging past the card, and the cards don't flicker over each other.
describe('Luvs', () => {
  const screen = read('screens/LuvsScreen.tsx');
  it('shows the song name only, with an info button for the artists', () => {
    expect(screen).not.toMatch(/styles\.songArtist/);
    expect(screen).toMatch(/onPress=\{\(\) => setShowArtists\(true\)\}/);
    expect(screen).toMatch(/<LuvArtistsSheet visible=\{showArtists\}/);
    // A blank as wide as the (i) sits before the name, so the name stays centred on the card.
    expect(screen).toMatch(/<View style=\{styles\.meta\}>[\s\S]{0,160}<View style=\{styles\.info\} \/>[\s\S]{0,80}<SwapText style=\{styles\.songTitle\}/);
  });
  it('lists every credited artist with a photo and opens their page', () => {
    const sheet = read('components/luvs/LuvArtistsSheet.tsx');
    expect(sheet).toMatch(/luvArtistNames\(credit\)/);
    expect(sheet).toMatch(/artwork=\{\{ uri: face\.photo, title: name, round: true \}\}/);
    expect(sheet).toMatch(/navigation\.navigate\('Browse', \{ screen: 'Artist'/);
  });
  it('keeps the name rising with the card on a deeper swipe', () => {
    expect(screen).toMatch(/nextDepth === \(fromDepths\[fromLane\] \?\? 0\) \? prev : 0/);
  });
  it('settles the camera without overshoot and stacks cards in steps', () => {
    expect(read('constants/allegraTheme.ts')).toMatch(/luvsCamera: criticallyDamped\(230\)/);
    expect(read('components/luvs/TasteExplorer.tsx')).toMatch(/200 - Math\.round\(side\) \* 50 - Math\.round\(z\) \* 20/);
  });
});
