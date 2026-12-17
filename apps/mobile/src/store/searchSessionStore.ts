import { create } from 'zustand';
/** One row of chips: what kind of result, or only what is on this phone. */
export type SearchCategory = 'All' | 'Songs' | 'Artists' | 'Albums' | 'Playlists' | 'On this phone';
export type SearchOrigin = 'stream' | 'search';
export interface SearchSession { query: string; category: SearchCategory; active: boolean; offset: number }
const empty = (): SearchSession => ({ query: '', category: 'All', active: false, offset: 0 });
export const useSearchSessionStore = create<{
  sessions: Record<SearchOrigin, SearchSession>;
  patch: (origin: SearchOrigin, values: Partial<SearchSession>) => void;
}>((set) => ({
  sessions: { stream: empty(), search: empty() },
  patch: (origin, values) => set(state => ({ sessions: { ...state.sessions, [origin]: { ...state.sessions[origin], ...values } } })),
}));
