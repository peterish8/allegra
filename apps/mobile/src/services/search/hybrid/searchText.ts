/**
 * Text keys for matching songs typed in Tamil, Hindi, English or any mix, with no model and no network.
 *
 * - foldText: what two listings of one song share (case, accents, punctuation, "(From …)", "feat. …" removed).
 *   Used to merge duplicates, so it is deliberately conservative.
 * - romanize: Tamil and Devanagari to plain Latin letters, so "கனிமா" can meet "Kanimaa".
 * - phoneticKey: a loose spelling key for matching what someone typed against a title: long vowels, doubled
 *   letters, aspirates and voiced/unvoiced pairs fold together ("kaadhal" = "kathal", "zindagi" = "jindagee").
 *   Used only to rank, never to merge two songs.
 *
 * The romanization tables are written for this file from the Unicode charts; they are not a full ISO 15919
 * implementation and do not need to be: both sides of a comparison go through the same key.
 */

export type Script = 'tamil' | 'devanagari' | 'latin' | 'mixed' | 'none';

const TAMIL = /[஀-௿]/;
const DEVANAGARI = /[ऀ-ॿ]/;
const LATIN = /[A-Za-zÀ-ɏ]/;

export function scriptOf(text: string): Script {
  const found = [TAMIL.test(text) && 'tamil', DEVANAGARI.test(text) && 'devanagari', LATIN.test(text) && 'latin']
    .filter((s): s is 'tamil' | 'devanagari' | 'latin' => !!s);
  if (found.length === 0) return 'none';
  return found.length === 1 ? found[0] : 'mixed';
}

// ─── Romanization ────────────────────────────────────────────────────────────

interface Table {
  consonants: Record<string, string>;
  vowels: Record<string, string>;
  signs: Record<string, string>;
  virama: string;
  /** Hindi drops the inherent vowel at the end of a word ("दिल" is "dil"); Tamil writes it out. */
  dropFinalSchwa: boolean;
  nasal?: Record<string, string>;
  nukta?: { mark: string; changes: Record<string, string> };
}

const tamil: Table = {
  consonants: {
    'க': 'k', 'ங': 'ng', 'ச': 'ch', 'ஞ': 'nj', 'ட': 't', 'ண': 'n', 'த': 'th', 'ந': 'n', 'ப': 'p', 'ம': 'm',
    'ய': 'y', 'ர': 'r', 'ல': 'l', 'வ': 'v', 'ழ': 'zh', 'ள': 'l', 'ற': 'r', 'ன': 'n',
    'ஜ': 'j', 'ஷ': 'sh', 'ஸ': 's', 'ஹ': 'h',
  },
  vowels: {
    'அ': 'a', 'ஆ': 'aa', 'இ': 'i', 'ஈ': 'ii', 'உ': 'u', 'ஊ': 'uu', 'எ': 'e', 'ஏ': 'ee', 'ஐ': 'ai',
    'ஒ': 'o', 'ஓ': 'oo', 'ஔ': 'au',
  },
  signs: {
    'ா': 'aa', 'ி': 'i', 'ீ': 'ii', 'ு': 'u', 'ூ': 'uu', 'ெ': 'e', 'ே': 'ee',
    'ை': 'ai', 'ொ': 'o', 'ோ': 'oo', 'ௌ': 'au',
  },
  virama: '்',
  dropFinalSchwa: false,
  nasal: { 'ஂ': 'm' },
};

const devanagari: Table = {
  consonants: {
    'क': 'k', 'ख': 'kh', 'ग': 'g', 'घ': 'gh', 'ङ': 'ng', 'च': 'ch', 'छ': 'chh', 'ज': 'j', 'झ': 'jh', 'ञ': 'ny',
    'ट': 't', 'ठ': 'th', 'ड': 'd', 'ढ': 'dh', 'ण': 'n', 'त': 't', 'थ': 'th', 'द': 'd', 'ध': 'dh', 'न': 'n',
    'प': 'p', 'फ': 'ph', 'ब': 'b', 'भ': 'bh', 'म': 'm', 'य': 'y', 'र': 'r', 'ल': 'l', 'व': 'v',
    'श': 'sh', 'ष': 'sh', 'स': 's', 'ह': 'h',
    'क़': 'q', 'ख़': 'kh', 'ग़': 'g', 'ज़': 'z', 'ड़': 'r', 'ढ़': 'rh', 'फ़': 'f', 'य़': 'y',
  },
  vowels: {
    'अ': 'a', 'आ': 'aa', 'इ': 'i', 'ई': 'ii', 'उ': 'u', 'ऊ': 'uu', 'ऋ': 'ri', 'ए': 'e', 'ऐ': 'ai', 'ओ': 'o', 'औ': 'au',
  },
  signs: {
    'ा': 'aa', 'ि': 'i', 'ी': 'ii', 'ु': 'u', 'ू': 'uu', 'ृ': 'ri', 'े': 'e',
    'ै': 'ai', 'ो': 'o', 'ौ': 'au',
  },
  virama: '्',
  dropFinalSchwa: true,
  nasal: { 'ं': 'n', 'ँ': 'n', 'ः': 'h' },
  nukta: { mark: '़', changes: { k: 'q', g: 'g', j: 'z', d: 'r', dh: 'rh', ph: 'f', kh: 'kh', y: 'y' } },
};

const tableFor = (ch: string): Table | null => (TAMIL.test(ch) ? tamil : DEVANAGARI.test(ch) ? devanagari : null);

/** Tamil and Devanagari letters to plain Latin; everything else passes through. */
export function romanize(text: string): string {
  let out = '';
  // The consonant whose inherent "a" is still open, and the table it came from.
  let open: { start: number; consonant: string; table: Table } | null = null;
  let syllables = 0;
  const closeWord = () => {
    if (open && open.table.dropFinalSchwa && syllables > 1 && out.endsWith('a')) out = out.slice(0, -1);
    open = null;
    syllables = 0;
  };
  for (const ch of text.normalize('NFC')) {
    const table = tableFor(ch);
    if (!table) {
      closeWord();
      out += ch;
      continue;
    }
    if (table.consonants[ch] !== undefined) {
      const consonant = table.consonants[ch];
      open = { start: out.length, consonant, table };
      out += `${consonant}a`;
      syllables += 1;
    } else if (table.signs[ch] !== undefined) {
      if (open && out.endsWith('a')) out = out.slice(0, -1);
      out += table.signs[ch];
      open = null;
    } else if (ch === table.virama) {
      if (open && out.endsWith('a')) out = out.slice(0, -1);
      open = null;
    } else if (table.nukta && ch === table.nukta.mark) {
      if (open) {
        const changed: string = table.nukta.changes[open.consonant] ?? open.consonant;
        out = `${out.slice(0, open.start)}${changed}a`;
        open = { start: open.start, consonant: changed, table: open.table };
      }
    } else if (table.nasal?.[ch] !== undefined) {
      out += table.nasal[ch];
      open = null;
    } else if (table.vowels[ch] !== undefined) {
      out += table.vowels[ch];
      open = null;
      syllables += 1;
    }
    // Other marks (accents, digits in the script) add nothing to a match key.
  }
  closeWord();
  return out;
}

// ─── Folding ─────────────────────────────────────────────────────────────────

/** "(From "Retro")", "[feat. X]", "- From X", "feat. X": parts of a listing that are not the song's name. */
const NOT_THE_TITLE = [
  /[([{][^)\]}]*\b(from|feat\.?|ft\.?|featuring|original motion picture soundtrack|ost)\b[^)\]}]*[)\]}]/gi,
  // "(with Ed Sheeran)" credits a guest; "(With You)" is part of the name, so a pronoun after "with" keeps it.
  /[([{]\s*with\s+(?!(?:me|you|u|us|him|her|them|it|my|your|our)\b)[^)\]}]*[)\]}]/gi,
  /\s[-–—]\s*from\s.*$/i,
  /\s(feat\.?|ft\.?|featuring)\s.*$/i,
];

/** Lowercase, Latin accents removed, film and guest credits removed, punctuation to single spaces. */
export function foldText(text: string): string {
  let t = text.normalize('NFC');
  for (const pattern of NOT_THE_TITLE) t = t.replace(pattern, ' ');
  return t
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .normalize('NFC')
    .toLowerCase()
    .replace(/[^\p{L}\p{M}\p{N}]+/gu, ' ')
    .trim();
}

const foldWord = (word: string): string =>
  word
    .replace(/zh/g, 'l')
    .replace(/([kgcjtdpbsr])h+/g, '$1')
    .replace(/x/g, 'ks')
    .replace(/w/g, 'v')
    .replace(/q/g, 'k')
    .replace(/z/g, 'j')
    .replace(/c/g, 's')
    .replace(/f/g, 'p')
    .replace(/ee/g, 'i')
    .replace(/oo/g, 'u')
    .replace(/g/g, 'k')
    .replace(/d/g, 't')
    .replace(/b/g, 'p')
    .replace(/iy(?=[aeiou])/g, 'i')
    .replace(/(.)\1+/g, '$1');

/** A loose spelling key; both sides of a comparison must go through it. */
export function phoneticKey(text: string): string {
  return foldText(romanize(text)).split(' ').filter(Boolean).map(foldWord).join(' ');
}

/** The phonetic key as words. */
export const tokens = (text: string): string[] => phoneticKey(text).split(' ').filter(Boolean);
