/**
 * Which version of a song a weak connection gets. The choice is made once, when the song is loaded, and kept for all of
 * it: versions are separate files whose bytes do not line up, so changing one mid-song could be heard and breaks seeking.
 * A connection the browser says nothing about keeps the best version until the music has had to wait for it.
 */
export interface LinkFacts {
  readonly saveData?: boolean;
  readonly effectiveType?: string;
  /** Megabits a second, as the browser estimates it. */
  readonly downlink?: number;
}

const STALL_WINDOW_MS = 180_000;
/** A chosen version is remembered for the songs that can still be asked for again. */
const REMEMBERED = 50;

/** Null means the best version. `stalls` counts recent waits for the network. */
export function pickStreamKbps(link: LinkFacts, stalls: number): 64 | 128 | null {
  if (link.saveData || link.effectiveType === 'slow-2g' || link.effectiveType === '2g' || stalls >= 2) return 64;
  if (stalls > 0 || link.effectiveType === '3g' || (link.downlink !== undefined && link.downlink > 0 && link.downlink < 1)) return 128;
  return null;
}

export class StreamQuality {
  private readonly chosen = new Map<string, string>();
  private stalls: number[] = [];

  public constructor(private readonly link: () => LinkFacts, private readonly now: () => number = Date.now) {}

  /** The music had to wait for the network. The next song starts lighter; this one keeps its file. */
  public stalled(): void {
    this.stalls = [...this.stalls.filter((at) => this.now() - at < STALL_WINDOW_MS), this.now()];
  }

  /** The address to play for this song. The same song answers the same until it is forgotten. */
  public urlFor(streamUrl: string): string {
    if (!streamUrl.includes('/api/stream/') || streamUrl.includes('?')) return streamUrl;
    const known = this.chosen.get(streamUrl);
    if (known) return known;
    const kbps = pickStreamKbps(this.link(), this.stalls.filter((at) => this.now() - at < STALL_WINDOW_MS).length);
    const url = kbps === null ? streamUrl : `${streamUrl}?quality=${kbps}`;
    this.chosen.set(streamUrl, url);
    const oldest = this.chosen.keys().next();
    if (this.chosen.size > REMEMBERED && !oldest.done) this.chosen.delete(oldest.value);
    return url;
  }
}

/** The one the player and Connect share, so both name the same file. */
export const streamQuality = new StreamQuality(() => {
  if (typeof navigator === 'undefined') return {};
  return (navigator as Navigator & { readonly connection?: LinkFacts }).connection ?? {};
});
