import { luvArtistNames, pickArtistRow } from './luvArtists';

describe('luvArtistNames', () => {
  it('keeps the credit order', () => {
    expect(luvArtistNames('Anirudh Ravichander, Arijit Singh & Shilpa Rao')).toEqual(['Anirudh Ravichander', 'Arijit Singh', 'Shilpa Rao']);
  });
  it('splits features and drops repeats and blanks', () => {
    expect(luvArtistNames('Dua Lipa feat. DaBaby, dua lipa ,  ')).toEqual(['Dua Lipa', 'DaBaby']);
    expect(luvArtistNames('A ft. B')).toEqual(['A', 'B']);
  });
  it('gives nothing for an unknown or missing credit', () => {
    expect(luvArtistNames(undefined)).toEqual([]);
    expect(luvArtistNames('Unknown')).toEqual([]);
  });
  it('splits collaborations written with x, ×, featuring or with', () => {
    expect(luvArtistNames('Ed Sheeran x Taylor Swift')).toEqual(['Ed Sheeran', 'Taylor Swift']);
    expect(luvArtistNames('A × B')).toEqual(['A', 'B']);
    expect(luvArtistNames('A featuring B with C')).toEqual(['A', 'B', 'C']);
  });
  it('keeps names that only contain those letters, and band names with "and"', () => {
    expect(luvArtistNames('Malcolm X')).toEqual(['Malcolm X']);
    expect(luvArtistNames('Withered Hand')).toEqual(['Withered Hand']);
    expect(luvArtistNames('Florence and the Machine')).toEqual(['Florence and the Machine']);
  });
  it('does not split a name that only contains "ft" inside a word', () => {
    expect(luvArtistNames('Daft Punk')).toEqual(['Daft Punk']);
  });
});

describe('pickArtistRow', () => {
  it('prefers the exact name, else the first row', () => {
    const rows = [{ title: 'Arijit Singh Live' }, { title: 'Arijit Singh' }];
    expect(pickArtistRow('arijit singh', rows)).toBe(rows[1]);
    expect(pickArtistRow('Someone', rows)).toBe(rows[0]);
    expect(pickArtistRow('Someone', [])).toBeUndefined();
  });
});
