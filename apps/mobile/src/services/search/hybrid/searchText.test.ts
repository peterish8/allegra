import { foldText, phoneticKey, romanize, scriptOf, tokens } from './searchText';

describe('scriptOf', () => {
  it('tells Tamil, Devanagari, Latin and mixed text apart', () => {
    expect(scriptOf('கனிமா')).toBe('tamil');
    expect(scriptOf('तुम ही हो')).toBe('devanagari');
    expect(scriptOf('Kanimaa')).toBe('latin');
    expect(scriptOf('Leo கனிமா')).toBe('mixed');
    expect(scriptOf('2024')).toBe('none');
  });
});

describe('romanize', () => {
  it('writes Tamil in Latin letters with the inherent vowel and vowel signs', () => {
    expect(romanize('கனிமா')).toBe('kanimaa');
    expect(romanize('காதல்')).toBe('kaathal');
    expect(romanize('அன்பே')).toBe('anpee');
  });

  it('writes Hindi in Latin letters and drops the final inherent vowel', () => {
    expect(romanize('दिल')).toBe('dil');
    expect(romanize('तुम ही हो')).toBe('tum hii ho');
    expect(romanize('केसरिया')).toBe('kesariyaa');
  });

  it('handles nukta letters and the nasal mark', () => {
    expect(romanize('ज़िंदगी')).toBe('zindagii');
  });

  it('leaves Latin text and digits alone', () => {
    expect(romanize('Leo 2')).toBe('Leo 2');
  });
});

describe('foldText', () => {
  it('lowercases, removes accents and punctuation and squeezes spaces', () => {
    expect(foldText('  Café — Déjà   Vu! ')).toBe('cafe deja vu');
  });

  it('drops the bits of a title that name a film or a guest, not the song', () => {
    expect(foldText('Kanimaa (From "Retro")')).toBe('kanimaa');
    expect(foldText('Naa Ready (feat. Anirudh)')).toBe('naa ready');
    expect(foldText('Hukum - Thalaivar Alappara')).toBe('hukum thalaivar alappara');
  });

  it('keeps the words in a non-Latin title', () => {
    expect(foldText('கனிமா')).toBe('கனிமா');
  });
});

describe('phoneticKey', () => {
  it('matches the usual spellings of one Tamil or Hindi word', () => {
    expect(phoneticKey('Kanimaa')).toBe(phoneticKey('kanima'));
    expect(phoneticKey('kaadhal')).toBe(phoneticKey('kathal'));
    expect(phoneticKey('Ennai')).toBe(phoneticKey('enai'));
    expect(phoneticKey('zindagi')).toBe(phoneticKey('jindagee'));
    expect(phoneticKey('vaathi')).toBe(phoneticKey('wathi'));
    expect(phoneticKey('Azhagu')).toBe(phoneticKey('alagu'));
  });

  it('matches a native-script query with its Latin spelling', () => {
    expect(phoneticKey('கனிமா')).toBe(phoneticKey('Kanimaa'));
    expect(phoneticKey('काधल')).toBe(phoneticKey('kaadhal'));
    expect(phoneticKey('दिल')).toBe(phoneticKey('Dil'));
  });

  it('reads "chh" like "ch"', () => {
    expect(phoneticKey('chhaiyya')).toBe(phoneticKey('chaiyya'));
    expect(phoneticKey('छैयाँ')).not.toBe('');
  });

  it('keeps different words different', () => {
    expect(phoneticKey('kanimaa')).not.toBe(phoneticKey('kaavaalaa'));
    expect(phoneticKey('tum hi ho')).not.toBe(phoneticKey('tum ho'));
  });
});

describe('foldText credits', () => {
  it('drops a guest credit in brackets but keeps "(With You)" as part of the name', () => {
    expect(foldText('Perfect (with Beyoncé)')).toBe('perfect');
    expect(foldText('Love (With You)')).toBe('love with you');
    expect(foldText('Love (With You)')).not.toBe(foldText('Love (With Me)'));
  });
});

describe('tokens', () => {
  it('splits a phonetic key into words', () => {
    expect(tokens('Tum Hi Ho')).toEqual(['tum', 'hi', 'ho']);
    expect(tokens('')).toEqual([]);
  });
});
