import { cupTrack } from './worldCup';
import { streamIdFor } from './stream/streamSong';

it('plays Gaana tracks with the same identity from a battle or a recommendation', () => {
  for (const id of ['g1', 'gaana:g1']) {
    const track = cupTrack({ id, title: 'Gaana track', artist: 'Artist', artwork: '', duration: 90, source: 'Gaana' });
    expect(track.streamUrl).toMatch(/\/api\/stream\/gaana%3Ag1$/);
    expect(streamIdFor(track)).toBe('stream:gaana:g1');
  }
});
