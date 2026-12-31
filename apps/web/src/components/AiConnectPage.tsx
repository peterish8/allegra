'use client';

import Link from 'next/link';
import { ArrowUpRight, Braces, Check, ChevronDown, Copy, Plug, Sparkles, Trophy } from 'lucide-react';
import { useEffect, useState } from 'react';
import { paths } from '../lib/routes';
import './aiConnect.css';

const clients = {
  ChatGPT: {
    url: 'https://chatgpt.com/plugins',
    guide: 'https://developers.openai.com/api/docs/guides/custom-mcp-server',
    steps: [
      'Open ChatGPT Plugins. Choose +, then Add custom MCP server.',
      'Name it Allegra. Paste the server URL under Connection and select OAuth. Review the permissions, create the plugin, then install it.',
      'Sign in to Allegra when prompted. In a chat, type @ and select Allegra.'
    ]
  },
  Claude: {
    url: 'https://claude.ai/settings/connectors',
    guide: 'https://support.claude.com/en/articles/11175166-get-started-with-custom-connectors-using-remote-mcp',
    steps: [
      'Open Claude’s Connectors settings. Choose + Add, then Add custom connector.',
      'Paste the server URL and continue. Name it Allegra, choose OAuth, and add it. Use automatic registration if Claude asks.',
      'Sign in to Allegra when prompted. In a chat, open the + menu and enable Allegra under Connectors.'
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
  ['get_taste_profile', 'Read learned artists, languages, and Music World Cup preferences.', 'No arguments', 'Taste summary and ranked Cup preferences'],
  ['get_listening_stats', 'Summarize recent plays, minutes, and distinct tracks.', 'No arguments', '7-day and 30-day listening stats'],
  ['list_liked_songs', 'Read liked tracks as catalog entries.', 'limit?, offset?', 'Songs and next offset'],
  ['search_catalog', 'Find catalog tracks by title, artist, or lyric fragment.', 'query, limit?', 'Playable catalog IDs and track metadata'],
  ['get_lyrics', 'Fetch lyrics, optionally requiring synced lyrics.', 'songId, syncedOnly?', 'Lyric lines and source'],
  ['translate_lyrics', 'Translate available lyrics into a target language.', 'songId, targetLanguage?', 'Translated lines when available'],
  ['get_recommendations', 'Find discoveries based on likes, recent plays, and learned taste.', 'No arguments', 'Tracks and a short explanation'],
  ['list_playlists', 'Show your Allegra playlists and their track IDs.', 'No arguments', 'Playlist metadata and tracks'],
  ['create_playlist', 'Create a playlist. Choose private or public.', 'name, description?, isPublic?', 'New playlist'],
  ['add_song_to_playlist', 'Add a catalog track to a playlist you own.', 'playlistId, songId', 'Updated playlist'],
  ['share_playlist', 'Publish a playlist and get its share code.', 'playlistId', 'Share code and playlist ID'],
  ['record_feedback', 'Record a like, unlike, or skip at your request.', 'songId, action', 'Recorded feedback'],
  ['log_listen', 'Log how long you actually listened to a catalog track.', 'songId, playedSeconds', 'Updated taste'],
  ['create_world_cup', 'Prepare a private 8-, 16-, 32-, or 64-song Cup. Ordered mode keeps adjacent songs paired. You can name the rounds in order.', 'name, description?, songIds, matchupMode, seed?, roundNames?', 'Ready Cup, opening matchups, and app path'],
  ['list_world_cups', 'List ready or unfinished Cups, or browse the archive.', 'archived?, before?', 'Cup summaries'],
  ['get_world_cup', 'Read a Cup’s participants, bracket, and current battle.', 'tournamentId', 'Cup state and revision'],
  ['submit_world_cup_vote', 'Record a winner you explicitly chose in the current battle.', 'tournamentId, battleId, winningSongId, revision, userConfirmed', 'Updated Cup'],
  ['get_world_cup_results', 'Read the podium and battle history of a finished Cup.', 'tournamentId', 'Top three and completed votes']
] as const;

export function AiConnectPage() {
  const [client, setClient] = useState<keyof typeof clients>('ChatGPT');
  const [server, setServer] = useState('');
  const [copied, setCopied] = useState('');
  const [status, setStatus] = useState('');
  const [connected, setConnected] = useState(false);
  const active = clients[client];

  useEffect(() => {
    const origin = (process.env.NEXT_PUBLIC_API_BASE_URL || window.location.origin).replace(/\/+$/, '');
    setServer(`${origin}/api/mcp`);
    try { setConnected(localStorage.getItem('allegra.mcp-setup-completed') === '1'); } catch { /* Storage is optional. */ }
  }, []);

  async function copy(value: string, label: string) {
    try {
      await navigator.clipboard.writeText(value);
      setCopied(label);
      setStatus(`${label} copied.`);
    } catch {
      setStatus('Copy from the text shown on this page.');
    }
  }

  return <section className="ai-connect">
    <header className="ai-connect-header">
      <div className="ai-connect-icon"><Plug size={27} aria-hidden="true" /></div>
      <div><h1>AI Connect</h1><p>Give your assistant a pass to your music. Ask it to set up a song battle, find new favourites, or make a playlist you can open in Allegra.</p></div>
    </header>
    <section className="ai-connect-url" aria-label="Allegra connection address">
      <div><span>Allegra server URL</span><code>{server || '/api/mcp'}</code></div>
      <button type="button" className="cup-secondary" disabled={!server} onClick={() => void copy(server, 'Server URL')}>
        {copied === 'Server URL' ? <Check size={17} /> : <Copy size={17} />} {copied === 'Server URL' ? 'Copied' : 'Copy URL'}
      </button>
    </section>
    <p className="sr-only" role="status">{status}</p>
    <div className="ai-connect-clients" role="group" aria-label="Choose your assistant">
      {Object.keys(clients).map(name => <button type="button" key={name} aria-pressed={client === name}
        onClick={() => setClient(name as keyof typeof clients)}>{name}</button>)}
    </div>
    <section className="ai-connect-panel">
      <div><h2>Connect to {client}</h2>
        <ol>{active.steps.map(step => <li key={step}>{step}</li>)}</ol>
        <div className="cup-toolbar">
          <a className="cup-primary" href={active.url} target="_blank" rel="noreferrer">Open {client} <ArrowUpRight size={16} /></a>
          <a className="cup-secondary" href={active.guide} target="_blank" rel="noreferrer">Setup help <ArrowUpRight size={16} /></a>
        </div>
      </div>
      <aside><h3>What to enter</h3><dl>
        <dt>Name</dt><dd>Allegra</dd><dt>Server URL</dt><dd><code>{server || '/api/mcp'}</code></dd>
        <dt>Authentication</dt><dd>OAuth</dd>
      </dl><p>Use the same Allegra account as the one you play on.</p></aside>
    </section>
    {connected ? <section className="ai-connect-ideas">
      <h2>Your first four prompts</h2>
      <p>Copy one into a chat with Allegra enabled.</p>
      <div className="ai-connect-grid">{prompts.map(({ title, icon: Icon, text }) =>
        <article key={title}><Icon size={22} aria-hidden="true" /><h3>{title}</h3><p>{text}</p>
          <button type="button" className="cup-secondary" onClick={() => void copy(text, title)}>{copied === title ? <Check size={16} /> : <Copy size={16} />}
            {copied === title ? 'Copied' : 'Copy prompt'}</button></article>)}</div>
      <Link href={paths.worldCup}>Open Music World Cup <ArrowUpRight size={15} /></Link>
    </section> : <button className="cup-secondary ai-connect-done" type="button" onClick={() => {
      setConnected(true);
      try { localStorage.setItem('allegra.mcp-setup-completed', '1'); } catch { /* Storage is optional. */ }
    }}>I’ve connected · Show me what to try</button>}
    <details className="ai-connect-tools">
      <summary><Braces size={19} /> Developer reference <ChevronDown size={16} /></summary>
      <p>Remote MCP uses Streamable HTTP over <code>POST /api/mcp</code>. Other compatible clients can use the same URL with OAuth and automatic client registration.</p>
      {tools.map(([name, description, args, result]) => <details key={name} className="ai-connect-tool">
        <summary><code>{name}</code><ChevronDown size={15} /></summary>
        <p>{description}</p><dl><dt>Inputs</dt><dd><code>{args}</code></dd><dt>Returns</dt><dd>{result}</dd></dl>
      </details>)}
    </details>
  </section>;
}
