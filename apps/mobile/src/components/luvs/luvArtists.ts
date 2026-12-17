/**
 * The artists credited on a Luvs song, in the order the credit line names them (1.76.0, owner: the artist moves off
 * the Luvs screen into an info sheet that lists each one). Pure, so the rule is tested.
 */
/** Splits on , & · x × feat. ft. featuring and with. Not on "and", which is part of many band names. */
const CREDIT_SPLIT = /\s*(?:,|&|·|\s[x×]\s|\bfeat\.?\s|\bft\.?\s|\bfeaturing\s|\bwith\s)\s*/i;

export function luvArtistNames(credit: string | undefined): string[] {
  const seen = new Set<string>();
  const names: string[] = [];
  for (const part of (credit ?? '').split(CREDIT_SPLIT)) {
    const name = part.replace(/\s+/g, ' ').trim();
    const key = name.toLowerCase();
    if (!name || key === 'unknown' || seen.has(key)) continue;
    seen.add(key);
    names.push(name);
  }
  return names;
}

/** The search row that is this artist: an exact name first, else the first row. */
export function pickArtistRow<T extends { title: string }>(name: string, rows: readonly T[]): T | undefined {
  const want = name.trim().toLowerCase();
  return rows.find(r => r.title.trim().toLowerCase() === want) ?? rows[0];
}
