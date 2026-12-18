'use client';

import Image from 'next/image';
import Link from 'next/link';
import { ArrowUpRight, Braces, Check, ChevronDown, Copy, Plug, Sparkles, Trophy } from 'lucide-react';
import { useEffect, useState } from 'react';
import { paths } from '../lib/routes';
import './aiConnect.css';

const connectorIcon = '/Allegra-mcp-logo.png';
const setupSteps = ['Open', 'Configure', 'Try it'] as const;

const clients = {
  ChatGPT: {
    url: 'https://chatgpt.com/plugins',
    guide: 'https://developers.openai.com/api/docs/guides/custom-mcp-server',
    steps: [
      'Open ChatGPT Plugins. Choose +, then Add custom MCP server.',
      'Copy these details into the new server form. Review the permissions, create the plugin, then install it.',
      'Sign in with the Allegra account you play on. In a new chat, type @ and select Allegra.'
    ]
  },
  Claude: {
    url: 'https://claude.ai/settings/connectors',
    guide: 'https://support.claude.com/en/articles/11175166-get-started-with-custom-connectors-using-remote-mcp',
    steps: [
      'Open Claude’s Connectors settings. Choose + Add, then Add custom connector.',
      'Copy these details into the connector form. Use automatic registration if Claude asks, then add the connector.',
      'Sign in with the Allegra account you play on. In a new chat, open the + menu and enable Allegra under Connectors.'
    ]
  }
} as const;

const prompts = [
  { title: 'The soundtrack derby', icon: Trophy, text: 'Set up a private 16-song Anirudh vs A. R. Rahman Music World Cup. Search Allegra for 8 unique tracks by each, pair one from each artist in every opening matchup, and send me the Cup link. Leave it ready for me to play.' },
  { title: 'My taste, on trial', icon: Sparkles, text: 'Read my Allegra taste profile, listening stats and Music World Cup results. Tell me three things my battle picks suggest about my taste, where they agree with my listening, and what you’re still unsure about.' },
  { title: 'The after-hours shelf', icon: Sparkles, text: 'Use my Allegra taste profile and liked songs to find 10 late-night discoveries in the catalog. Leave out songs I already like. Show me the draft with a sentence about why you picked each track, then ask before saving it as a private playlist.' },
  { title: 'One song, two languages', icon: Braces, text: 'Find “Enjoy Enjaami” in Allegra, fetch its synced lyrics if available, and translate them into English. Tell me if the catalog or translation tool couldn’t find anything.' }
] as const;

const tools = [
  [
    "add_song_to_playlist",
    "playlistId, songId",
    "Updated playlist"
  ],
  [
    "add_songs_to_playlist",
    "playlistId, songIds (≤500), position?: 'end' | 'start' | index",
    "One library write; songs already in the playlist and repeated ids are skipped, invalid ids reported. Returns the summary plus requested, added, alreadyInPlaylist, duplicates, invalid, invalidIds?."
  ],
  [
    "add_to_queue",
    "songIds (1–50), position? (next or end, default end)",
    "Resolves the catalog in one batch and sends one command."
  ],
  [
    "clear_queue",
    "No arguments",
    "Clears queued songs. The current song continues."
  ],
  [
    "create_playlist",
    "name, description?, isPublic?, songIds? (≤500), skipInvalid?",
    "Adds a playlist to the caller's library, private unless isPublic: true. With songIds the playlist and its songs are one library write, in the order given, repeats dropped (first kept). Any id that is not a valid song id refuses the whole call (nothing is created) unless skipInvalid. Returns the summary plus path (/playlist/<id>), requested, added, duplicates, invalid, invalidIds?, and totalDurationSeconds/resolvedSongs when the catalog could be read."
  ],
  [
    "create_world_cup",
    "name, description?, songIds, matchupMode: random | ordered, seed?, roundNames?",
    "Ready Cup, opening matchups, and app path"
  ],
  [
    "delete_playlist",
    "playlistId",
    "Mirrors DELETE /api/libraries/:id. Returns { deleted: true, id, name }."
  ],
  [
    "discover_music",
    "category: 'top_songs', country? (two letters, default IN)",
    "{ category, country, source, chartUpdatedAt, fetchedAt, songs[] }: the country's most-played chart (the TopChartService behind GET /api/charts/top, cached an hour). It is the only discovery category with real data behind it, so there are no \"new releases\" or \"trending\" categories."
  ],
  [
    "get_liked_songs",
    "offset?, limit? (≤100, default 50)",
    "{ total, offset, songs, nextOffset? }"
  ],
  [
    "get_listening_stats",
    "No arguments",
    "7-day and 30-day listening stats"
  ],
  [
    "get_lyrics",
    "songId, syncedOnly?",
    "Lyric lines and source"
  ],
  [
    "get_now_playing",
    "No arguments",
    "{ nowPlaying, device }. Now playing includes the track, extrapolated position in seconds, device ID, playing, volume, shuffle and repeat."
  ],
  [
    "get_playlist",
    "playlistId, offset?, limit? (≤100, default 50)",
    "The summary above plus { total, offset, songs, nextOffset? }; a song the catalog can't resolve is { id, unavailable: true }"
  ],
  [
    "get_queue",
    "No arguments",
    "Current track and ordered queue tracks with a zero-based index and cross-device ref."
  ],
  [
    "get_recommendations",
    "No arguments",
    "Tracks and a short explanation"
  ],
  [
    "get_taste_profile",
    "No arguments",
    "{ topArtists, languages, signals, onboarded } plus a private World Cup preference summary when personalization is enabled"
  ],
  [
    "get_world_cup",
    "tournamentId",
    "Cup state and revision"
  ],
  [
    "get_world_cup_results",
    "tournamentId",
    "Top three and completed votes"
  ],
  [
    "list_devices",
    "No arguments",
    "The account's online devices plus the active device, including deviceId, name, kind, online/active status, playback availability and protocol version."
  ],
  [
    "list_playlists",
    "No arguments",
    "{ id, name, description?, isPublic, songCount, createdAt }[] — no song list; use get_playlist"
  ],
  [
    "list_world_cups",
    "archived?, before?",
    "Cup summaries"
  ],
  [
    "log_listen",
    "songId, playedSeconds (0–3600)",
    "Updated taste"
  ],
  [
    "move_in_queue",
    "from, to, ref",
    "Moves the matching item to the destination index."
  ],
  [
    "next_track",
    "No arguments",
    "Confirmed command ID and current playback state."
  ],
  [
    "pause",
    "No arguments",
    "Confirmed command ID and current playback state."
  ],
  [
    "play",
    "No arguments",
    "Confirmed command ID and current playback state."
  ],
  [
    "play_album",
    "albumId, fromSongId?, shuffle?",
    "Plays album tracks or artist top tracks."
  ],
  [
    "play_artist",
    "artist, fromSongId?, shuffle?",
    "Plays album tracks or artist top tracks."
  ],
  [
    "play_liked_songs",
    "fromSongId?, shuffle?",
    "Plays your selection using library order by default."
  ],
  [
    "play_mix",
    "Up to five playlistIds and five artists, optional saveAs",
    "Builds one shuffled selection and optionally saves it privately after the target confirms playback."
  ],
  [
    "play_playlist",
    "playlistId for a playlist, optional fromSongId, shuffle",
    "Plays your selection using library order by default."
  ],
  [
    "play_radio",
    "songId",
    "Starts the seed song and queues radio suggestions."
  ],
  [
    "play_song",
    "One of songId or query, optional artist with a query",
    "Plays a catalog song. Search uses the same version-aware matcher as batch search and asks for an ID if the match is ambiguous."
  ],
  [
    "previous_track",
    "No arguments",
    "Confirmed command ID and current playback state."
  ],
  [
    "record_feedback",
    "songId, action: 'like' | 'unlike' | 'skip'",
    "Recorded feedback"
  ],
  [
    "remove_from_queue",
    "index, ref",
    "Removes the matching item. Read the queue again if it has changed."
  ],
  [
    "remove_song_from_playlist",
    "playlistId, songId",
    "Mirrors DELETE /api/libraries/:id/songs/:songId; refuses a song that isn't in the playlist. Returns the summary."
  ],
  [
    "remove_songs_from_playlist",
    "playlistId, songIds (≤500)",
    "Destructive. One write; removes only listed songs that are in the playlist. Returns the summary plus removed and notFound[]."
  ],
  [
    "rename_playlist",
    "playlistId, name, description?",
    "Mirrors PATCH /api/libraries/:id; an empty description clears it. Returns the summary."
  ],
  [
    "reorder_playlist",
    "playlistId, songIds, expectedSongCount?",
    "songIds must be exactly the current songs, each once; otherwise nothing changes and the error says what differs. One write."
  ],
  [
    "save_queue_as_playlist",
    "name",
    "Copies the current queue into a private playlist through normal library sync and reports unsupported entries."
  ],
  [
    "search_catalog",
    "query, limit? (≤25), artist?, language?, excludeVersions?",
    "{ id, title, artist, album?, duration, language?, artwork, version }[] — no streamUrl, on purpose: an external AI has no reason to hold a playback URL. With only query/limit the provider's order is kept; artist, language or excludeVersions re-rank by the match score and drop excluded versions."
  ],
  [
    "search_catalog_batch",
    "queries (1–50 of { queryId?, query?, title?, artist?, album? }, each needs query or title), language?, releaseYear? (accepted, unused: the catalog has no release years), excludeVersions?, limitPerQuery? (1–5, default 3)",
    "{ total, matched, ambiguous, unmatched, error, results[] }; one result per input query, in order: { queryId, status: 'matched' | 'ambiguous' | 'unmatched' | 'error', best?, alternatives[] }. A song is { id, title, artist, album?, language?, duration (seconds), version, confidence } with no artwork. Identical queries run once; at most 5 searches in flight; a provider failure only marks its own query error. unmatched means nothing scored above 0.62, so the tool never substitutes another song. Scoring and versions: src/mcp/match.ts."
  ],
  [
    "seek",
    "seconds (nonnegative)",
    "Confirmed command ID and current playback state."
  ],
  [
    "set_repeat",
    "mode (off, all, or one)",
    "Confirmed command ID and current playback state."
  ],
  [
    "set_shuffle",
    "enabled (boolean)",
    "Confirmed command ID and current playback state."
  ],
  [
    "set_volume",
    "volume (0–1)",
    "Confirmed command ID and current playback state."
  ],
  [
    "share_playlist",
    "playlistId",
    "Share code and playlist ID"
  ],
  [
    "submit_world_cup_vote",
    "tournamentId, battleId, winningSongId, revision, userConfirmed: true",
    "Updated Cup"
  ],
  [
    "transfer_playback",
    "deviceId",
    "Asks that device to take over through the normal Connect handoff."
  ],
  [
    "translate_lyrics",
    "songId, targetLanguage? (default English)",
    "Translated lines when available"
  ],
  [
    "update_playlist",
    "playlistId, name?, description?, isPublic?",
    "Changes only the fields passed (at least one); an empty description clears it."
  ]
] as const;

export function AiConnectPage({ accountKey }: { accountKey: string }) {
  const setupKey = 'allegra.mcp-setup-completed:' + accountKey;
  const [client, setClient] = useState<keyof typeof clients>('ChatGPT');
  const [step, setStep] = useState(0);
  const [server, setServer] = useState('');
  const [copied, setCopied] = useState('');
  const [status, setStatus] = useState('');
  const [connected, setConnected] = useState(false);
  const active = clients[client];
  const stepTitles = [`Open ${client}`, 'Enter the connection details', 'Try Allegra in a chat'];

  useEffect(() => {
    const origin = (process.env.NEXT_PUBLIC_API_BASE_URL || window.location.origin).replace(/\/+$/, '');
    setServer(`${origin}/api/mcp`);
    try { setConnected(localStorage.getItem(setupKey) === '1'); } catch { /* Storage is optional. */ }
  }, [setupKey]);

  async function copy(value: string, label: string) {
    try {
      await navigator.clipboard.writeText(value);
      setCopied(label);
      setStatus(`${label} copied.`);
    } catch {
      setStatus('Copy from the text shown on this page.');
    }
  }

  async function copyIcon() {
    try {
      const png = fetch(connectorIcon).then(response => {
        if (!response.ok) throw new Error('Icon unavailable.');
        return response.blob();
      });
      await navigator.clipboard.write([new ClipboardItem({ 'image/png': png })]);
      setCopied('Icon');
      setStatus('Allegra icon copied.');
    } catch {
      setCopied('');
      setStatus('Use Download PNG to upload the icon in ChatGPT.');
    }
  }

  return <section className="ai-connect">
    <header className="ai-connect-header">
      <div className="ai-connect-art" aria-hidden="true">
        <span className="ai-connect-orbit" />
        <span className="ai-connect-orbit" />
        <div className="ai-connect-icon"><Plug size={40} /></div>
      </div>
      <div><h1>AI Connect</h1><p>Ask your assistant to set up a song battle, find new favourites, or make a playlist in Allegra.</p></div>
    </header>
    <p className="sr-only" role="status">{status}</p>
    <div className="ai-connect-clients" role="group" aria-label="Choose your assistant">
      {Object.keys(clients).map(name => <button type="button" key={name} aria-pressed={client === name}
        onClick={() => {
          if (client !== name) {
            setClient(name as keyof typeof clients);
            setStep(0);
          }
        }}>{name}</button>)}
    </div>
    <section className="ai-connect-panel" aria-labelledby="ai-connect-step-title">
      <ol className="ai-connect-steps" aria-label="Setup steps">
        {setupSteps.map((label, index) => <li key={label}>
          <button type="button" aria-current={index === step ? 'step' : undefined} onClick={() => setStep(index)}>
            <span>{index + 1}</span>{label}
          </button>
        </li>)}
      </ol>
      <div className="ai-connect-step">
        <div aria-live="polite" aria-atomic="true">
          <h2 id="ai-connect-step-title">{stepTitles[step]}</h2>
          <p>{active.steps[step]}</p>
        </div>
        {step === 0 && <div className="cup-toolbar">
          <a className="cup-primary" href={active.url} target="_blank" rel="noreferrer">Open {client} <ArrowUpRight size={16} /></a>
          <a className="cup-secondary" href={active.guide} target="_blank" rel="noreferrer">Setup help <ArrowUpRight size={16} /></a>
        </div>}
        {step === 1 && <>
          <dl className="ai-connect-fields">
            <dt>Name</dt><dd>Allegra</dd>
            <dt>Server URL</dt><dd>
              <code>{server || '/api/mcp'}</code>
              <button type="button" className="cup-secondary" disabled={!server} onClick={() => void copy(server, 'Server URL')}>
                {copied === 'Server URL' ? <Check size={16} /> : <Copy size={16} />} {copied === 'Server URL' ? 'Copied' : 'Copy URL'}
              </button>
            </dd>
            <dt>Authentication</dt><dd>OAuth</dd>
          </dl>
          {client === 'ChatGPT' && <div className="ai-connect-upload">
            <Image src={connectorIcon} width={44} height={44} alt="Allegra connector icon" unoptimized />
            <div>
              <p>Icon <span>(optional)</span></p>
              <div className="ai-connect-icon-actions">
                <button type="button" className="cup-secondary" onClick={() => void copyIcon()}>
                  {copied === 'Icon' ? <Check size={15} /> : <Copy size={15} />} {copied === 'Icon' ? 'Copied' : 'Copy icon'}
                </button>
                <a href={connectorIcon} download="Allegra-mcp-logo.png">Download PNG</a>
              </div>
            </div>
          </div>}
        </>}
      </div>
      <div className="ai-connect-step-nav">
        {step > 0 && <button type="button" className="cup-secondary" onClick={() => setStep(step - 1)}>Back</button>}
        {step < setupSteps.length - 1 ? <button type="button" className="cup-secondary" onClick={() => setStep(step + 1)}>
          {step === 0 ? 'Next · Connection details' : 'Next · Try it'}
        </button> : !connected && <button className="cup-primary" type="button" onClick={() => {
          setConnected(true);
          try { localStorage.setItem(setupKey, '1'); } catch { /* Storage is optional. */ }
        }}>I’ve connected</button>}
      </div>
    </section>
    {connected ? <section className="ai-connect-ideas">
      <h2>Your first four prompts</h2>
      <p>Copy one into a chat with Allegra enabled.</p>
      <div className="ai-connect-grid">{prompts.map(({ title, icon: Icon, text }) =>
        <article key={title}><Icon size={22} aria-hidden="true" /><h3>{title}</h3><p>{text}</p>
          <button type="button" className="cup-secondary" onClick={() => void copy(text, title)}>{copied === title ? <Check size={16} /> : <Copy size={16} />}
            {copied === title ? 'Copied' : 'Copy prompt'}</button></article>)}</div>
      <Link href={paths.worldCup}>Open Music World Cup <ArrowUpRight size={15} /></Link>
    </section> : null}
    <details className="ai-connect-tools">
      <summary><Braces size={19} /> Developer reference <ChevronDown size={16} /></summary>
      <p>Remote MCP uses Streamable HTTP over <code>POST /api/mcp</code>. Other clients can use the same URL with OAuth and automatic registration. Device commands also need playback permission and an online Allegra device.</p>
      {tools.map(([name, args, result]) => <details key={name} className="ai-connect-tool">
        <summary><code>{name}</code><ChevronDown size={15} /></summary>
        <dl><dt>Inputs</dt><dd><code>{args}</code></dd><dt>Returns</dt><dd>{result}</dd></dl>
      </details>)}
    </details>
  </section>;
}
