import {
  Guitar,
  Info,
  Keyboard,
  Mic,
  Compass,
  Download,
  Music2,
  Palette as PaletteIcon,
  RotateCcw,
  ShieldCheck,
  Smartphone,
  Trash2,
  Type,
  UserRound
} from 'lucide-react';
import { motion, useReducedMotion } from 'motion/react';
import { useEffect, useId, useState, type CSSProperties, type ReactNode } from 'react';

import { AndroidAppCard } from './AndroidAppCard';
import { TactileButton } from './ui';
import { useSettings } from '../hooks/useSettings';
import Link from 'next/link';
import { LEGAL_PATHS } from '@shared/legal';
import { flags } from '../lib/flags';
import { paths } from '../lib/routes';
import { fetchAccountSettings, setPersonalization, fetchHealth } from '../lib/api';
import { forgetSearches } from '../lib/recentSearches';
import { DEFAULT_KARAOKE_MIX, type KaraokeMix } from '../lib/karaokeMix';
import {
  clearRoformerCache,
  clearStemCache,
  roformerCacheBytes,
  stemCacheBytes,
  STEM_CACHE_LIMIT_BYTES,
  storedVerdict,
  webgpuAvailable,
  type LiveKaraokeBackend
} from '../lib/liveKaraoke';
import { resetSettings, type AppBackground, type KaraokeMode, type LyricsHighlight, type LyricsSize } from '../lib/settings';
import { itemVariants, motionTokens, pageVariants } from '../motion';
import { InfoTour } from './InfoTour';
import { SETTINGS_TOUR } from './pageTours';
import { settingsScene } from './infoScenes';
import { INDIAN_REGIONS } from '@shared/regions';

interface SettingsPageProps {
  /** Null while the account is still loading. */
  readonly account: { readonly isGuest: boolean; readonly name: string | null; readonly email: string | null } | null;
  readonly signInAvailable: boolean;
  readonly onOpenAccount: () => void;
  readonly karaokeBackend: LiveKaraokeBackend | null;
  readonly karaokeActive: boolean;
  readonly onChooseAiModel: () => void;
}

/* ── Small controls ─────────────────────────────────────────────────────── */

function Section({ id, icon, title, lead, children }: { readonly id: string; readonly icon: ReactNode; readonly title: string; readonly lead: string; readonly children: ReactNode }) {
  return (
    <motion.section className="settings-section" aria-labelledby={id} variants={itemVariants}>
      <header className="settings-section__head">
        <span className="settings-section__icon" aria-hidden="true">{icon}</span>
        <div>
          <h2 id={id}>{title}</h2>
          <p>{lead}</p>
        </div>
      </header>
      <div className="settings-section__rows">{children}</div>
    </motion.section>
  );
}

function Row({ label, hint, labelId, children }: { readonly label: string; readonly hint?: ReactNode; readonly labelId?: string; readonly children?: ReactNode }) {
  return (
    <div className="settings-row">
      <div className="settings-row__copy">
        <span id={labelId} className="settings-row__label">{label}</span>
        {hint ? <span className="settings-row__hint">{hint}</span> : null}
      </div>
      {children ? <div className="settings-row__control">{children}</div> : null}
    </div>
  );
}

function Switch({ label, hint, checked, onChange }: { readonly label: string; readonly hint?: ReactNode; readonly checked: boolean; readonly onChange: (next: boolean) => void }) {
  const id = useId();
  return (
    <Row label={label} hint={hint} labelId={id}>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        aria-labelledby={id}
        className="settings-switch"
        onClick={() => onChange(!checked)}
      >
        <span className="settings-switch__thumb" aria-hidden="true" />
      </button>
    </Row>
  );
}

function Choice<T extends string>({ label, hint, value, options, onChange }: {
  readonly label: string;
  readonly hint?: ReactNode;
  readonly value: T;
  readonly options: readonly { readonly value: T; readonly label: string }[];
  readonly onChange: (next: T) => void;
}) {
  const name = useId();
  return (
    <Row label={label} hint={hint}>
      <fieldset className="settings-choice">
        <legend className="sr-only">{label}</legend>
        {options.map((option) => (
          <label key={option.value} className="settings-choice__option">
            <input type="radio" name={name} value={option.value} checked={value === option.value} onChange={() => onChange(option.value)} />
            <span>{option.label}</span>
          </label>
        ))}
      </fieldset>
    </Row>
  );
}

function Level({ label, icon, value, onChange }: { readonly label: string; readonly icon: ReactNode; readonly value: number; readonly onChange: (next: number) => void }) {
  const percent = Math.round(value * 100);
  return (
    <label className="settings-level">
      <span className="settings-level__label">{icon}<span>{label}</span><output>{percent}%</output></span>
      <input
        type="range"
        className="karaoke-mix__range settings-level__range"
        min={0}
        max={100}
        step={1}
        value={percent}
        aria-valuetext={`${percent} percent`}
        style={{ '--level': `${percent}%` } as CSSProperties}
        onChange={(event) => onChange(Number(event.target.value) / 100)}
      />
    </label>
  );
}

function formatBytes(bytes: number): string {
  if (bytes >= 1024 ** 3) return `${(bytes / 1024 ** 3).toFixed(1)} GB`;
  if (bytes >= 1024 ** 2) return `${Math.round(bytes / 1024 ** 2)} MB`;
  if (bytes >= 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${bytes} B`;
}

const SHORTCUTS: readonly { readonly keys: readonly string[]; readonly action: string }[] = [
  { keys: ['Space'], action: 'Play or pause' },
  { keys: ['←', '→'], action: 'Seek back or forward 5 seconds' },
  { keys: ['Ctrl', 'K'], action: 'Open search (⌘ K on a Mac)' },
  { keys: ['Esc'], action: 'Close the player, a sheet or a dialog' },
  { keys: ['↑', '↓', 'Enter'], action: 'Move through and pick search results' }
];

/* ── Page ───────────────────────────────────────────────────────────────── */

/**
 * Everything the listener can set, grouped the way they think about it. Settings are
 * saved on this device (see lib/settings.ts); account data stays where it always was.
 * Only controls that change something are here — no placeholders.
 */
export function SettingsPage({ account, signInAvailable, onOpenAccount, karaokeBackend, karaokeActive, onChooseAiModel }: SettingsPageProps) {
  const reduced = useReducedMotion();
  const [settings, update] = useSettings();
  const [webgpu, setWebgpu] = useState<boolean | null>(null);
  const [modelBytes, setModelBytes] = useState<number | null>(null);
  const [modelNote, setModelNote] = useState<string | null>(null);
  const [stemBytes, setStemBytes] = useState<number | null>(null);
  const [stemNote, setStemNote] = useState<string | null>(null);
  const [tooSlow, setTooSlow] = useState(false);
  const [health, setHealth] = useState<{ state: 'loading' } | { state: 'ok'; version: string } | { state: 'down' }>({ state: 'loading' });
  const [confirmReset, setConfirmReset] = useState(false);
  const [personalization, setPersonalizationState] = useState<boolean | null>(null);
  const [privacyBusy, setPrivacyBusy] = useState(false);
  const [privacyError, setPrivacyError] = useState<string | null>(null);
  const accountKey = account === null ? null : `${account.isGuest}:${account.email ?? account.name ?? ''}`;
  useEffect(() => {
    const controller = new AbortController();
    setPersonalizationState(null);
    if (accountKey !== null) void fetchAccountSettings(controller.signal).then((found) => {
      if (!controller.signal.aborted) setPersonalizationState(found.personalization !== false);
    }).catch(() => { if (!controller.signal.aborted) setPrivacyError('Could not load your listening preference. Reload to try again.'); });
    return () => controller.abort();
  }, [accountKey]);
  const changePersonalization = async (next: boolean): Promise<void> => {
    setPrivacyBusy(true);
    setPrivacyError(null);
    try {
      const found = await setPersonalization(next);
      setPersonalizationState(found.personalization !== false);
      if (!next) forgetSearches();
      window.dispatchEvent(new CustomEvent('allegra:library'));
    } catch { setPrivacyError('Could not save that preference. Try again.'); }
    finally { setPrivacyBusy(false); }
  };
  const savedTimings = Object.keys(settings.lyricsOffsets).length;

  useEffect(() => {
    let live = true;
    void roformerCacheBytes().then((bytes) => {
      if (live) setModelBytes(bytes);
    });
    void stemCacheBytes().then((bytes) => {
      if (live) setStemBytes(bytes);
    });
    void webgpuAvailable().then((available) => {
      if (live) setWebgpu(available);
    });
    setTooSlow(storedVerdict() === 'too-slow');
    return () => {
      live = false;
    };
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    void fetchHealth(controller.signal).then((result) => {
      if (controller.signal.aborted) return;
      setHealth(result?.ok ? { state: 'ok', version: result.version } : { state: 'down' });
    });
    return () => controller.abort();
  }, []);

  // A link such as /settings#settings-android (the download button in the sidebar) lands on its section.
  useEffect(() => {
    const id = window.location.hash.slice(1);
    if (!id.startsWith('settings-')) return undefined;
    const frame = window.requestAnimationFrame(() => document.getElementById(id)?.scrollIntoView({ behavior: 'instant', block: 'start' }));
    return () => window.cancelAnimationFrame(frame);
  }, []);

  const setMix = (patch: Partial<KaraokeMix>): void => update((current) => ({ karaokeMix: { ...current.karaokeMix, ...patch } }));

  const deleteModel = async (): Promise<void> => {
    setModelNote(null);
    const ok = await clearRoformerCache();
    setModelBytes(ok ? 0 : modelBytes);
    setModelNote(ok ? 'Deleted. It downloads again the next time Karaoke uses the AI model.' : 'Couldn’t delete the model. Close other Allegra tabs and try again.');
  };

  const clearStems = async (): Promise<void> => {
    setStemNote(null);
    const ok = await clearStemCache();
    setStemBytes(ok ? 0 : stemBytes);
    setStemNote(ok ? 'Cleared. Songs separate again the next time Karaoke plays them.' : 'Couldn’t clear it while a song is being separated. Turn Karaoke off and try again.');
  };

  const retryAi = (): void => {
    setTooSlow(false);
    onChooseAiModel();
  };

  const karaokeInUse = !karaokeActive
    ? 'Not running'
    : karaokeBackend === 'roformer'
      ? 'On-device AI model'
      : karaokeBackend === 'midside'
        ? 'Light vocal remover'
        : 'Starting…';

  return (
    <motion.div
      className="settings-page"
      variants={pageVariants}
      initial="hidden"
      animate="visible"
      transition={reduced ? { duration: motionTokens.duration.instant } : undefined}
    >
      <motion.section className="inner-hero settings-hero" variants={itemVariants}>
        <div>
          <div className="page-title-row plain-title"><h1>Settings</h1><InfoTour label="About Settings" steps={SETTINGS_TOUR} stage={settingsScene} /></div>
        </div>
      </motion.section>

      <nav className="settings-jump" aria-label="Settings sections">
        {[
          ['settings-browse', 'Browse'],
          ['settings-playback', 'Playback'],
          ['settings-lyrics', 'Lyrics'],
          ['settings-karaoke', 'Karaoke'],
          ['settings-appearance', 'Appearance'],
          ['settings-account', 'Account & privacy'],
          ['settings-android', 'Android app'],
          ['settings-about', 'About']
        ].map(([id, label]) => (
          <a key={id} href={`#${id}`} className="settings-jump__link" onClick={(event) => {
            event.preventDefault();
            document.getElementById(id)?.scrollIntoView({ behavior: reduced ? 'auto' : 'smooth', block: 'start' });
          }}>{label}</a>
        ))}
      </nav>

      <Section id="settings-browse" icon={<Compass size={18} />} title="Browse" lead="What Browse shows you">
        <Row label="Top 10 region" hint="Top 10 today follows this state's language. Automatic uses where you are, in India." labelId="settings-chart-region">
          <select className="settings-select" aria-labelledby="settings-chart-region" value={settings.chartRegion} onChange={(event) => update({ chartRegion: event.target.value })}>
            <option value="auto">Automatic</option>
            <option value="IN">All of India</option>
            {INDIAN_REGIONS.map((region) => <option key={region.code} value={region.code}>{region.name}</option>)}
          </select>
        </Row>
      </Section>

      <Section id="settings-playback" icon={<Music2 size={18} />} title="Playback" lead="What happens after the song you picked">
        <Switch
          label="Autoplay similar songs"
          hint="After a search or a short list, keep going with songs like it. Off plays only the list you started from."
          checked={settings.autoplaySimilar}
          onChange={(autoplaySimilar) => update({ autoplaySimilar })}
        />
      </Section>

      <Section id="settings-lyrics" icon={<Type size={18} />} title="Lyrics" lead="How lyrics look and keep time">
        <Choice<LyricsSize>
          label="Text size"
          value={settings.lyricsSize}
          options={[
            { value: 'small', label: 'Small' },
            { value: 'medium', label: 'Medium' },
            { value: 'large', label: 'Large' }
          ]}
          onChange={(lyricsSize) => update({ lyricsSize })}
        />
        <Choice<LyricsHighlight>
          label="Highlight"
          hint={settings.lyricsHighlight === 'letters'
            ? 'Words fill in as they are sung, syllable by syllable when the lyrics are word-timed.'
            : 'The whole sung line lights up at once.'}
          value={settings.lyricsHighlight}
          options={[
            { value: 'letters', label: 'Letter by letter' },
            { value: 'lines', label: 'Line by line' }
          ]}
          onChange={(lyricsHighlight) => update({ lyricsHighlight })}
        />
        <Switch
          label="Show where lyrics came from"
          hint="The provider and how well it matched this recording, above the lyrics."
          checked={settings.showLyricsSource}
          onChange={(showLyricsSource) => update({ showLyricsSource })}
        />
        <Switch
          label="Auto-scroll lyrics without timing"
          hint="Move plain lyrics steadily through the song. Scroll by hand to pause."
          checked={settings.autoScrollPlainLyrics}
          onChange={(autoScrollPlainLyrics) => update({ autoScrollPlainLyrics })}
        />
        <Switch
          label="Remember timing per song"
          hint="Your +/− sync nudge comes back the next time you play that song."
          checked={settings.rememberLyricsOffset}
          onChange={(rememberLyricsOffset) => update({ rememberLyricsOffset })}
        />
        <Row
          label="Saved timings"
          hint={savedTimings > 0 ? `${savedTimings} ${savedTimings === 1 ? 'song has' : 'songs have'} a saved nudge.` : 'No song has a saved nudge.'}
        >
          <TactileButton variant="ghost" icon={Trash2} disabled={savedTimings === 0} onClick={() => update({ lyricsOffsets: {} })}>
            Forget all
          </TactileButton>
        </Row>
      </Section>

      <Section id="settings-karaoke" icon={<Mic size={18} />} title="Karaoke" lead="Vocal removal runs on this device. Nothing is uploaded.">
        <Choice<KaraokeMode>
          label="Vocal remover"
          hint={settings.karaokeMode === 'auto'
            ? 'Vocals drop the moment you press Karaoke; the on-device AI model takes over where this device can keep up with the song. Phones use the light remover.'
            : modelBytes !== null && modelBytes > 0
              ? 'Uses the on-device AI model on any device, phones included. The light remover plays while it loads or catches up.'
              : 'Tries the on-device AI model on any device, phones included. The first use asks before downloading about 752 MB. The light remover plays while it loads or catches up.'}
          value={settings.karaokeMode}
          options={[
            { value: 'auto', label: 'Auto' },
            { value: 'ai', label: 'Always AI' }
          ]}
          onChange={(karaokeMode) => karaokeMode === 'ai' ? onChooseAiModel() : update({ karaokeMode })}
        />
        <Switch
          label="Keep Karaoke on between songs"
          hint="Karaoke carries on into the next song, and the AI model separates its opening ahead of time."
          checked={settings.karaokeStayOn}
          onChange={(karaokeStayOn) => update({ karaokeStayOn })}
        />
        <Switch
          label="Get the AI model ready in the background"
          hint="If you used Karaoke in the last two weeks, the model loads while music plays, so pressing Karaoke starts the AI in seconds."
          checked={settings.karaokeWarmUp}
          onChange={(karaokeWarmUp) => update({ karaokeWarmUp })}
        />
        <div className="settings-row settings-row--stack">
          <div className="settings-row__copy">
            <span className="settings-row__label">Mix</span>
            <span className="settings-row__hint">
              How loud the separated vocals and music play. Also on the player: double-tap Karaoke. Needs the AI model.
            </span>
          </div>
          <div className="settings-levels">
            <Level label="Vocals" icon={<Mic size={15} aria-hidden="true" />} value={settings.karaokeMix.vocals} onChange={(vocals) => setMix({ vocals })} />
            <Level label="Bass & instruments" icon={<Guitar size={15} aria-hidden="true" />} value={settings.karaokeMix.instruments} onChange={(instruments) => setMix({ instruments })} />
            <TactileButton
              variant="ghost"
              icon={RotateCcw}
              disabled={settings.karaokeMix.vocals === DEFAULT_KARAOKE_MIX.vocals && settings.karaokeMix.instruments === DEFAULT_KARAOKE_MIX.instruments}
              onClick={() => update({ karaokeMix: DEFAULT_KARAOKE_MIX })}
            >
              Back to karaoke
            </TactileButton>
          </div>
        </div>
        <Row
          label="This device"
          hint={`GPU acceleration (WebGPU): ${webgpu === null ? 'checking…' : webgpu ? 'available' : 'not available, so Auto uses the light remover'}. Right now: ${karaokeInUse}.`}
        >
          <span className={`settings-pill${webgpu ? ' is-good' : ''}`}>{webgpu === null ? '…' : webgpu ? 'WebGPU' : 'No WebGPU'}</span>
        </Row>
        {tooSlow ? (
          <Row label="Measured too slow" hint="Last time this device separated slower than the song plays, so Auto now uses the light remover. Try again after a browser or driver update.">
            <TactileButton variant="ghost" icon={RotateCcw} onClick={retryAi}>
              Try AI again
            </TactileButton>
          </Row>
        ) : null}
        <Row
          label="On-device AI model"
          hint={modelNote ?? (modelBytes === null
            ? 'Checking…'
            : modelBytes > 0
              ? `${formatBytes(modelBytes)} stored in this browser. Choose it to retry AI after postponing the download.`
              : 'Not downloaded. Choose it to use the AI model; Karaoke asks before the one-time 752 MB download.')}
        >
          <span className="settings-confirm">
            <TactileButton variant="secondary" icon={Download} onClick={onChooseAiModel}>
              Choose AI model
            </TactileButton>
            <TactileButton variant="ghost" icon={Trash2} disabled={!modelBytes} onClick={() => void deleteModel()}>
              Delete
            </TactileButton>
          </span>
        </Row>
        <Row
          label="Separated songs"
          hint={stemNote ?? (stemBytes === null ? 'Checking…' : stemBytes > 0
            ? `${formatBytes(stemBytes)} of up to ${formatBytes(STEM_CACHE_LIMIT_BYTES)}. Songs you sang before start instantly; the oldest are dropped first.`
            : 'None yet. Songs separated by the AI model are kept here (up to 1 GB), so they never separate twice.')}
        >
          <TactileButton variant="ghost" icon={Trash2} disabled={!stemBytes} onClick={() => void clearStems()}>
            Clear
          </TactileButton>
        </Row>
      </Section>

      <Section id="settings-appearance" icon={<PaletteIcon size={18} />} title="Appearance" lead="The moving light behind the app">
        <Choice<AppBackground>
          label="Background"
          hint={settings.appBackground === 'glow'
            ? 'Two glows in the playing cover’s colours across the top, fading to black. Same as the phone app.'
            : 'The flowing light field behind everything.'}
          value={settings.appBackground}
          options={[
            { value: 'shader', label: 'Shader' },
            { value: 'glow', label: 'Glow' }
          ]}
          onChange={(appBackground) => update({ appBackground })}
        />
        <Switch
          label="Animated background"
          hint="The flowing light behind the app. Off saves battery on older devices. Your device’s reduce-motion setting is always respected."
          checked={settings.animatedBackground}
          onChange={(animatedBackground) => update({ animatedBackground })}
        />
      </Section>

      <Section id="settings-account" icon={<ShieldCheck size={18} />} title="Account & privacy" lead="Who you are here, and what is measured">
        <Row
          label={account === null ? 'Loading account…' : account.isGuest ? 'Listening as a guest' : `Signed in${account.name ? ` as ${account.name}` : ''}`}
          hint={account === null
            ? undefined
            : account.isGuest
              ? signInAvailable
                ? 'Sign in with Google to keep likes and playlists across devices.'
                : 'Likes and playlists are kept for this session.'
              : account.email ?? 'Your likes and playlists follow your account.'}
        >
          <TactileButton variant="secondary" icon={UserRound} onClick={onOpenAccount}>
            {account && !account.isGuest ? 'Manage account' : 'Sign in'}
          </TactileButton>
        </Row>
        <Row label="Learn from my listening" hint="When off, Allegra erases listening history and taste and stops learning from your plays on every device. Likes and playlists stay.">
          <button type="button" className="settings-switch" role="switch" aria-label="Learn from my listening" aria-checked={personalization === true} disabled={personalization === null || privacyBusy} onClick={() => void changePersonalization(!personalization)}><span className="settings-switch__thumb" aria-hidden="true" /></button>
        </Row>
        {privacyError ? <p className="auth-error" role="alert">{privacyError}</p> : null}
        {flags.import ? (
          <Row label="Import from Spotify or a CSV" hint="Bring your liked songs and playlists. The file stays on this device.">
            <Link className="import-link" href={paths.import}>Import</Link>
          </Row>
        ) : null}
        <Row label="Policies" hint={<span className="legal-nav"><Link href={LEGAL_PATHS.privacy}>Privacy</Link><Link href={LEGAL_PATHS.terms}>Terms</Link><Link href={LEGAL_PATHS.copyright}>Copyright & complaints</Link></span>} />
        <Switch
          label="Share anonymous usage data"
          hint="Page views and speed measurements (Vercel Analytics, no cookies) help us fix slow screens. Takes effect the next time Allegra loads."
          checked={settings.analytics}
          onChange={(analytics) => update({ analytics })}
        />
        <Row label="Where settings live" hint="Appearance, playback and usage preferences stay in this browser. Learning from listening is an account-wide setting." />
      </Section>

      <Section id="settings-android" icon={<Smartphone size={18} />} title="Android app" lead="Allegra on your phone, with the same account">
        <AndroidAppCard />
      </Section>

      <Section id="settings-about" icon={<Info size={18} />} title="About" lead="Version, shortcuts and credits">
        <Row
          label="Server"
          hint={health.state === 'loading' ? 'Checking…' : health.state === 'ok' ? `Online · version ${health.version}` : 'Can’t reach the server right now. Playback and search may not work.'}
        >
          <span className={`settings-pill${health.state === 'ok' ? ' is-good' : health.state === 'down' ? ' is-bad' : ''}`} role="status">
            {health.state === 'loading' ? '…' : health.state === 'ok' ? 'Online' : 'Offline'}
          </span>
        </Row>
        <div className="settings-row settings-row--stack">
          <div className="settings-row__copy">
            <span className="settings-row__label"><Keyboard size={15} aria-hidden="true" /> Keyboard shortcuts</span>
          </div>
          <dl className="settings-shortcuts">
            {SHORTCUTS.map((shortcut) => (
              <div key={shortcut.action} className="settings-shortcuts__row">
                <dt>{shortcut.keys.map((key) => <kbd key={key}>{key}</kbd>)}</dt>
                <dd>{shortcut.action}</dd>
              </div>
            ))}
          </dl>
        </div>
        <Row
          label="Credits"
          hint="Karaoke separation: Mel-Band RoFormer (MIT licence), run with ONNX Runtime Web. Lyrics from LRCLIB and other community providers."
        />
        <Row label="Reset settings" hint={confirmReset ? 'This restores every setting on this page and forgets saved lyric timings.' : 'Put everything on this page back to how it started.'}>
          {confirmReset ? (
            <span className="settings-confirm">
              <TactileButton variant="ghost" onClick={() => setConfirmReset(false)}>Cancel</TactileButton>
              <TactileButton variant="primary" icon={RotateCcw} onClick={() => { resetSettings(); setConfirmReset(false); }}>Reset</TactileButton>
            </span>
          ) : (
            <TactileButton variant="ghost" icon={RotateCcw} onClick={() => setConfirmReset(true)}>Reset…</TactileButton>
          )}
        </Row>
      </Section>
    </motion.div>
  );
}
