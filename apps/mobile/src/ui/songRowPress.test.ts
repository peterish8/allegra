import { readFileSync } from 'fs';
import { join } from 'path';

const read = (rel: string) => readFileSync(join(__dirname, '..', rel), 'utf8');

// Owner, 1.76.0: tapping a song just plays it. No bounce and no grey box, including on rows the finger lands on
// as a scroll starts.
describe('song rows have no press feedback', () => {
  it('turns it off on every song list row', () => {
    expect(read('ui/SongRow.tsx')).toMatch(/<TactileRow [^>]*feedback=\{false\}/);
    expect(read('ui/SongRow.tsx')).not.toMatch(/withSpring|styles\.pressed/);
    expect(read('components/PlaylistItem.tsx')).toMatch(/feedback=\{false\}/);
    expect(read('components/player/UpNextPanel.tsx')).toMatch(/feedback=\{false\}/);
  });
  it.each([
    ['song versions', 'components/SongVersionSearchModal.tsx'],
    ['voice search alternatives', 'components/VoiceSearchCard.tsx'],
    ['the remote queue', 'components/connect/ConnectRemotePlayer.tsx'],
  ])('keeps %s quiet too', (_name, file) => {
    expect(read(file)).toMatch(/<TactileRow\s+feedback=\{false\}/);
  });
  it('lets TactileRow skip both the sink and the lit surface', () => {
    const motion = read('components/allegra/motion.tsx');
    expect(motion).toMatch(/if \(feedback\) pressed\.value = withSpring\(1, Motion\.spring\.tactile\)/);
    expect(motion).toMatch(/\{feedback \? <Animated\.View pointerEvents="none"/);
  });
  it('draws no grey box behind a native song row', () => {
    const kotlin = readFileSync(join(__dirname, '..', '..', 'android', 'app', 'src', 'main', 'java', 'com', 'lyricflow', 'app', 'views', 'NativeTrackRowView.kt'), 'utf8');
    // The whole draw pass, up to the first helper. The pressed colour may only tint a download's track, in drawProgress.
    const onDraw = kotlin.slice(kotlin.indexOf('override fun onDraw('), kotlin.indexOf('private fun drawPlayingDisc('));
    expect(onDraw.length).toBeGreaterThan(200);
    expect(onDraw).not.toMatch(/colors\.pressed/);
    expect(onDraw).not.toMatch(/target == ROW/);
    expect(onDraw).not.toMatch(/\balive\b/);
  });
});
