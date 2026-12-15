import {
  ChevronDown,
  Heart,
  Info,
  Languages,
  ListMusic,
  LoaderCircle,
  Mic,
  Repeat,
  Repeat1,
  Shuffle,
  SkipBack,
  SkipForward,
  SlidersHorizontal,
  Sparkles,
  Volume2,
  VolumeX,
  Waves,
  X
} from 'lucide-react';
import { AnimatePresence, motion, useDragControls, useReducedMotion } from 'motion/react';
import type { Variants } from 'motion/react';
import type { CSSProperties, MouseEvent as ReactMouseEvent, ReactNode } from 'react';
import { useEffect, useMemo, useRef, useState } from 'react';

import type { MotionArtwork, UnifiedSong } from '@shared/types';

import { ConnectPicker, type ConnectPickerState } from './ConnectPicker';
import { KaraokeConsentSheet } from './KaraokeConsentSheet';
import { KaraokeMixSheet } from './KaraokeMixSheet';
import { KaraokeProgress } from './KaraokeProgress';
import { LyricsPanel } from './LyricsPanel';
import { PlaylistMenu } from './PlaylistMenu';
import { Artwork, IconButton, TactileButton } from './ui';
import { useFocusTrap } from '../hooks/useFocusTrap';
import { useNarrowViewport } from '../hooks/useNarrowViewport';
import { useSettings } from '../hooks/useSettings';
import { usePress } from '../hooks/usePress';
import type { KaraokeCoverage, LiveKaraokeController } from '../hooks/useLiveKaraoke';
import type { RepeatMode } from '../hooks/useAudioPlayer';
import type { Palette } from '../lib/palette';
import { playerWash } from '../lib/playerWash';
import { usePlayhead, type Playhead } from '../lib/playhead';
import { PlayerTime } from './PlayheadViews';
import { tapHaptic } from '../lib/haptics';
import { listenForEscape } from '../lib/escapeLayer';
import { createDoubleTap } from '../lib/karaokeMix';
import { coverageGradient, coverageRuns, karaokeButtonAriaLabel, karaokeButtonLabel } from '../lib/karaokeView';
import { blockCopy } from '../lib/liveKaraoke';
import { countLyricsTap, highlightLabel, NO_TAPS, otherHighlight, type TapRun } from '../lib/lyricsTaps';
import { fetchCanvasArtwork } from '../lib/api';
import { creditedArtists, formatTime, clamp } from '../lib/utils';
import { motionTokens, spring } from '../motion';

export type ImmersivePlayerMode = 'immersive' | 'workspace';
type ListeningTab = 'lyrics' | 'queue' | 'related';

interface PlayerPanelProps {
  readonly mode: ImmersivePlayerMode;
  readonly song: UnifiedSong | null;
  readonly queue: UnifiedSong[];
  readonly playhead: Playhead;
  readonly duration: number;
  readonly isPlaying: boolean;
  readonly isBuffering?: boolean;
  readonly playbackError: string | null;
  readonly liked: boolean;
  readonly lyrics: React.ComponentProps<typeof LyricsPanel>;
  readonly palette: Palette;
  /** @deprecated Kept for call-site compatibility; atmosphere is CSS artwork now. */
  readonly energy?: number;
  readonly suggestions?: UnifiedSong[];
  readonly liveKaraoke?: LiveKaraokeController;
  readonly onCollapse: () => void;
  readonly onOpenWorkspace: () => void;
  readonly onOpenImmersive: () => void;
  readonly onToggle: () => void;
  readonly onNext: () => UnifiedSong | null | undefined;
  readonly onPrevious: () => UnifiedSong | null | undefined;
  /** Off → all → one, the same cycle as the player bar. */
  readonly repeat?: RepeatMode;
  readonly onCycleRepeat?: () => void;
  readonly shuffle?: boolean;
  readonly onToggleShuffle?: () => void;
  readonly onSeek: (seconds: number) => void;
  readonly onLike: () => void;
  readonly onPlayQueueSong?: (song: UnifiedSong) => void;
  /** Song title -> official album / track list. Sheet slides away first. */
  readonly onOpenAlbum?: (song: UnifiedSong) => void;
  /** Artist credit -> artist page. Sheet slides away first. */
  readonly onOpenArtist?: (name: string) => void;
  readonly muted: boolean;
  readonly onMute: () => void;
  readonly connect?: ConnectPickerState;
}

/**
 * Cover deck. A track change slides the old sleeve away and tilts it back, and the next one turns
 * in from the opposite side, so Next reads as moving forward and Previous as moving back. `custom`
 * is the direction (1 = forward). Only transform and opacity move.
 */
const coverDeck: Variants = {
  enter: (dir: 1 | -1) => ({ opacity: 0, x: `${dir * 58}%`, scale: 0.84, rotateY: dir * -26 }),
  center: { opacity: 1, x: '0%', scale: 1, rotateY: 0, transition: { ...spring.hero, opacity: { duration: motionTokens.duration.base, ease: motionTokens.ease.decelerate } } },
  exit: (dir: 1 | -1) => ({ opacity: 0, x: `${dir * -58}%`, scale: 0.84, rotateY: dir * 26, transition: { duration: motionTokens.duration.base, ease: motionTokens.ease.accelerate } })
};

/** The sheet's exit. `custom` is true when a swipe let go with speed: that keeps the spring, otherwise it eases in. */
const sheetVariants: Variants = {
  exit: (thrown: boolean) => ({
    y: '100%',
    transition: thrown ? spring.sheet : { duration: motionTokens.duration.sheetExit, ease: motionTokens.ease.accelerate }
  })
};

/** Reduced motion keeps the change, drops the travel. */
const coverFade: Variants = {
  enter: { opacity: 0 },
  center: { opacity: 1, transition: { duration: motionTokens.duration.instant } },
  exit: { opacity: 0, transition: { duration: motionTokens.duration.instant } }
};

/**
 * Listening World - shell from allegra-v2-immersive-shell:
 * left now-playing (real artwork), right Lyrics / Up Next / Related.
 * Atmosphere is a lightweight CSS cover wash (no WebGL).
 */
export function PlayerPanel({
  mode,
  song,
  queue,
  playhead,
  duration,
  isPlaying,
  isBuffering = false,
  playbackError,
  liked,
  lyrics,
  palette,
  suggestions = [],
  liveKaraoke,
  onCollapse,
  onOpenWorkspace,
  onOpenImmersive,
  onToggle,
  onNext,
  onPrevious,
  repeat = 'off',
  onCycleRepeat,
  shuffle = false,
  onToggleShuffle,
  onSeek,
  onLike,
  onPlayQueueSong,
  onOpenAlbum,
  onOpenArtist,
  muted,
  onMute,
  connect
}: PlayerPanelProps) {
  const reduced = useReducedMotion();
  // Which way the cover travels. Explicit Next / Previous taps and swipes set `intent`; a track
  // that changes any other way (queue tap, auto-advance) is read from its place in the queue.
  const coverDir = useRef<1 | -1>(1);
  const coverIntent = useRef<1 | -1 | null>(null);
  const coverPrev = useRef<{ id: string | null; index: number }>({ id: null, index: -1 });
  const coverId = song?.id ?? null;
  if (coverPrev.current.id !== coverId) {
    const index = queue.findIndex((item) => item.id === coverId);
    const known = coverPrev.current.index >= 0 && index >= 0 && index !== coverPrev.current.index;
    coverDir.current = coverIntent.current ?? (known ? (index > coverPrev.current.index ? 1 : -1) : 1);
    coverIntent.current = null;
    coverPrev.current = { id: coverId, index };
  }
  const goNext = (): void => {
    const next = onNext();
    coverIntent.current = next && next.id !== song?.id ? 1 : null;
  };
  const goPrevious = (): void => {
    const previous = onPrevious();
    coverIntent.current = previous && previous.id !== song?.id ? -1 : null;
  };
  const [tab, setTab] = useState<ListeningTab>('lyrics');
  const upNext = queue.filter((item) => item.id !== song?.id).slice(0, 8);
  const related = (suggestions.length > 0 ? suggestions : upNext).slice(0, 6);
  const artists = song ? creditedArtists(song.artist) : [];
  const panelRef = useRef<HTMLDivElement | null>(null);
  const playPress = usePress();
  const dragControls = useDragControls();
  const isNarrowViewport = useNarrowViewport();
  // Keep the rendered surface state in lock-step with the phone player rules in app.css.
  // A 768–900px viewport is still styled as phone; treating it as desktop left the cover controls
  // visible while LyricsPanel also rendered below them.
  const isPhone = isNarrowViewport;
  // Swipe-down-to-dismiss mirrors Apple Music / YT Music on a phone; desktop has no
  // equivalent affordance, and reduced-motion listeners keep the Back button + Escape
  // as their dismiss path rather than a springy drag-to-close.
  const swipeToDismissEnabled = isNarrowViewport && !reduced;
  // A phone shows one surface at a time: the cover, or a full-height Lyrics / Up Next /
  // Related view. The default `tab` is 'lyrics', so "immersive + lyrics tab" is the cover
  // there. Stacking the lyrics under the controls made a page-inside-a-page scroll.
  const phoneCover = isPhone && mode !== 'workspace' && tab === 'lyrics';
  const visibleTab: ListeningTab | null = phoneCover ? null : tab;
  const inPanelView = mode !== 'workspace' && tab !== 'lyrics';
  // Wide screens show cover and lyrics side by side, so the lyrics button there is a plain
  // show/hide: hiding the lyrics leaves the cover and controls centred on their own. The phone's
  // "workspace" mode (lyrics take over, cover fades out) only applies to the stacked layout.
  const [lyricsHidden, setLyricsHidden] = useState(false);
  const [{ playerBlackBackground, lyricsHighlight }, updateSettings] = useSettings();
  // Three quick taps on the Lyrics tab switch letter by letter ↔ line by line, as on the phone app.
  const lyricsTapsRef = useRef<TapRun>(NO_TAPS);
  const [highlightNote, setHighlightNote] = useState('');
  const [noteShown, setNoteShown] = useState(false);
  useEffect(() => {
    if (!noteShown) return undefined;
    const timer = window.setTimeout(() => setNoteShown(false), motionTokens.hold.note * 1000);
    return () => window.clearTimeout(timer);
  }, [noteShown, highlightNote]);
  const tapLyricsTab = (): void => {
    const { run, triple } = countLyricsTap(lyricsTapsRef.current, performance.now());
    lyricsTapsRef.current = run;
    if (!triple) return;
    const next = otherHighlight(lyricsHighlight);
    updateSettings({ lyricsHighlight: next });
    tapHaptic(14);
    setHighlightNote(highlightLabel(next));
    setNoteShown(true);
  };
  // The top bar's right-hand slot: the lyrics panel renders its ⋯ actions there on wide screens.
  const [topActionsSlot, setTopActionsSlot] = useState<HTMLDivElement | null>(null);
  // Keep missing-lyrics recovery and Other lyrics reachable after an empty lookup.
  const desktopSolo = !isNarrowViewport && tab === 'lyrics' && lyricsHidden;
  const desktopLyricsVisible = tab === 'lyrics' && !lyricsHidden;
  // Desktop: double-clicking the cover puts it away and lets the lyrics take the whole stage,
  // centred. The lyrics button (then "Show cover") or switching tabs brings the cover back.
  const [coverHidden, setCoverHidden] = useState(false);
  const lyricsFull = !isNarrowViewport && coverHidden && desktopLyricsVisible;
  const artHidden = (isNarrowViewport && mode === 'workspace') || lyricsFull;
  const showTranslate = Boolean(lyrics.onToggleTranslate) && lyrics.lines.length > 0;

  useEffect(() => {
    if (mode === 'workspace') setTab('lyrics');
  }, [mode]);

  // Karaoke: every Karaoke button shares one gesture. Tap toggles; double tap opens the mix.
  const [mixOpen, setMixOpen] = useState(false);
  const mixOpenerRef = useRef<HTMLElement | null>(null);
  const karaokeRef = useRef(liveKaraoke);
  karaokeRef.current = liveKaraoke;
  const karaokeTap = useMemo(
    () =>
      createDoubleTap({
        onSingle: () => {
          tapHaptic(10);
          void karaokeRef.current?.toggle();
        },
        onDouble: () => {
          tapHaptic(14);
          setMixOpen(true);
        },
        shouldWait: () => Boolean(karaokeRef.current?.active)
      }),
    []
  );
  useEffect(() => () => karaokeTap.cancel(), [karaokeTap]);
  useEffect(() => {
    if (!song) setMixOpen(false);
  }, [song]);
  const pressKaraoke = (event: ReactMouseEvent<HTMLElement>): void => {
    mixOpenerRef.current = event.currentTarget;
    karaokeTap.tap();
  };
  const openKaraokeMix = (event: ReactMouseEvent<HTMLElement>): void => {
    mixOpenerRef.current = event.currentTarget;
    tapHaptic(10);
    setMixOpen((open) => !open);
  };
  const karaokeOn = Boolean(liveKaraoke?.active || liveKaraoke?.busy);

  // The panel is a persistent portion of the tree (App.tsx keeps `song` null while
  // closed rather than unmounting PlayerPanel), so `song` is the "currently visible"
  // signal the mini-player control opens and closes.
  useFocusTrap(Boolean(song), panelRef);

  useEffect(() => {
    if (!song) return undefined;
    const onKeyDown = (event: KeyboardEvent): void => {
      if (event.key === 'Escape') {
        onCollapse();
        return;
      }
      // Space is the universal play/pause, but not while the listener is typing a
      // comment or tabbing through controls that use it themselves.
      const target = event.target as HTMLElement | null;
      const typing =
        target?.tagName === 'INPUT' ||
        target?.tagName === 'TEXTAREA' ||
        target?.isContentEditable === true;
      // The shell's own Space handler may have taken this press already: toggling twice sends two
      // commands (or, for a remote device, two of the same).
      if (event.code === 'Space' && !event.defaultPrevented && !typing && target?.tagName !== 'BUTTON') {
        event.preventDefault();
        onToggle();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [onCollapse, onToggle, song]);

  const selectTab = (next: ListeningTab): void => {
    setTab(next);
    setLyricsHidden(false);
    setCoverHidden(false);
    if (next === 'lyrics') onOpenWorkspace();
    else onOpenImmersive();
  };

  // Back to the cover from any full-height view (the header chip on a phone).
  const showCover = (): void => {
    setTab('lyrics');
    onOpenImmersive();
  };

  // Rise from the bottom on a spring; close quicker with an ease-in. A swipe that lets go with speed
  // keeps the spring, so the sheet carries on from where the finger threw it.
  const sheetTransition = reduced
    ? { duration: motionTokens.duration.instant }
    : spring.sheet;
  const thrownClosed = useRef(false);
  useEffect(() => {
    if (song) thrownClosed.current = false;
  }, [song]);

  return (
    <AnimatePresence custom={thrownClosed.current}>
      {song ? (
        <motion.div
          key="listening-world"
          ref={panelRef}
          className={`listening-world${mode === 'workspace' ? ' is-lyrics' : ''}${inPanelView ? ' is-panel' : ''}${desktopSolo ? ' is-solo' : ''}${lyricsFull ? ' is-lyrics-full' : ''}${playerBlackBackground ? ' is-black' : ''}`}
          role="dialog"
          aria-modal="true"
          aria-labelledby="player-title"
          aria-label="Now playing"
          style={
            {
              '--art-primary': palette.primary,
              '--art-secondary': palette.secondary
            } as CSSProperties
          }
          // Percent of the sheet's own height: `100vh` overshoots on phones whose toolbars come and go.
          initial={reduced ? { opacity: 0 } : { y: '100%' }}
          animate={reduced ? { opacity: 1 } : { y: '0%' }}
          exit={reduced ? { opacity: 0 } : 'exit'}
          variants={sheetVariants}
          custom={thrownClosed.current}
          transition={sheetTransition}
          drag={swipeToDismissEnabled ? 'y' : false}
          dragControls={dragControls}
          dragListener={false}
          dragConstraints={{ top: 0, bottom: 0 }}
          dragElastic={{ top: 0, bottom: 0.55 }}
          onDragEnd={(_event, info) => {
            if (info.offset.y > 120 || info.velocity.y > 500) {
              thrownClosed.current = info.velocity.y > 500;
              onCollapse();
            }
          }}
        >
          <div className="listening-world__atmosphere" aria-hidden="true">
            {/* YouTube Music's background: one calm wash of the cover's colour (lib/playerWash), not
                moving blobs. A new song's wash fades in over the last one; opacity only. */}
            <AnimatePresence initial={false}>
              <motion.div
                key={`${palette.primary}|${palette.secondary}`}
                className="listening-world__wash"
                style={{ background: playerWash(palette) }}
                initial={{ opacity: 0 }}
                animate={{ opacity: 1 }}
                exit={{ opacity: 0 }}
                transition={{ duration: reduced ? motionTokens.duration.base : motionTokens.duration.songChange, ease: motionTokens.ease.standard }}
              />
            </AnimatePresence>
          </div>

          <div
            className="listening-world__shell"
            style={
              {
                '--panel-accent': palette.primary,
                '--art-primary': palette.primary,
                '--art-secondary': palette.secondary
              } as CSSProperties
            }
            data-live={isPlaying ? 'true' : undefined}
          >
            {swipeToDismissEnabled ? (
              <div
                className="listening-grabber"
                aria-hidden="true"
                onPointerDown={(event) => dragControls.start(event)}
              />
            ) : null}
            <div className="listening-top">
              <button type="button" className="listening-collapse" onClick={onCollapse} aria-label="Back to browse">
                <ChevronDown size={18} aria-hidden="true" />
                <span className="listening-collapse__label">Back to browse</span>
              </button>
              {/* Phone-only (hidden by CSS elsewhere): a full-height view shows what is playing
                  and taps back to the cover, like the compact header in Apple Music. */}
              {mode === 'workspace' || inPanelView ? (
                <button type="button" className="mobile-lyrics-chip" onClick={showCover} aria-label="Show cover">
                  <span className="mobile-lyrics-chip__art">
                    <Artwork song={song} size="small" />
                  </span>
                  <span className="mobile-lyrics-chip__meta">
                    <span className="mobile-lyrics-chip__title">{song.title}</span>
                    <span className="mobile-lyrics-chip__artist">{song.artist}</span>
                  </span>
                </button>
              ) : null}
              <div className="player-tabs" role="tablist" aria-label="Player surfaces">
                <button
                  type="button"
                  className="ptab"
                  role="tab"
                  aria-selected={visibleTab === 'lyrics'}
                  aria-label="Lyrics"
                  title="Lyrics · triple-tap to switch letter by letter and line by line"
                  onClick={() => { selectTab('lyrics'); tapLyricsTab(); }}
                >
                  <Waves size={14} aria-hidden="true" /> Lyrics
                </button>
                <button
                  type="button"
                  className="ptab"
                  role="tab"
                  aria-selected={visibleTab === 'queue'}
                  aria-label="Queue"
                  onClick={() => selectTab('queue')}
                >
                  <ListMusic size={13} aria-hidden="true" /> Queue
                </button>
                <button
                  type="button"
                  className="ptab"
                  role="tab"
                  aria-selected={visibleTab === 'related'}
                  aria-label="Related"
                  onClick={() => selectTab('related')}
                >
                  <Sparkles size={14} aria-hidden="true" /> Related
                </button>
                {/* Says which style a triple tap switched to, then fades. */}
                <span className={`lyrics-style-note${noteShown ? ' is-shown' : ''}`} role="status" aria-live="polite">{highlightNote}</span>
              </div>
              <div className="listening-top__spacer" ref={setTopActionsSlot} />
            </div>

            <div className="listening-body">
              <div className="now-playing">
                <motion.div
                  className="np-art"
                  onDoubleClick={() => {
                    if (!isNarrowViewport && desktopLyricsVisible) setCoverHidden(true);
                  }}
                  title={!isNarrowViewport && desktopLyricsVisible ? 'Double-click to focus the lyrics' : undefined}
                  drag={swipeToDismissEnabled && mode !== 'workspace' ? 'x' : false}
                  dragDirectionLock
                  dragConstraints={{ left: 0, right: 0 }}
                  dragElastic={0.35}
                  dragSnapToOrigin
                  style={{ touchAction: 'pan-y' }}
                  onDragEnd={(_, info) => {
                    // Swipe the cover left for the next track, right for the previous one.
                    if (info.offset.x < -80 || info.velocity.x < -450) goNext();
                    else if (info.offset.x > 80 || info.velocity.x > 450) goPrevious();
                  }}
                  animate={
                    reduced
                      ? { opacity: artHidden ? 0 : 1 }
                      : lyricsFull
                        ? // Desktop focus: the sleeve slides off to the left, turning slightly away,
                          // while the lyrics glide into the centre (CSS, same duration and curve).
                          { opacity: 0, x: '-62%', scale: 0.86, rotateY: 18, y: 0 }
                        : artHidden
                          ? { opacity: 0, scale: 0.72, y: -16, x: 0, rotateY: 0 }
                          : { opacity: 1, scale: isPlaying ? 1.015 : 1, y: 0, x: 0, rotateY: 0 }
                  }
                  transition={
                    reduced
                      ? { duration: motionTokens.duration.instant }
                      : isNarrowViewport
                        ? spring.lyrics
                        : {
                            duration: motionTokens.duration.slow,
                            ease: motionTokens.ease.emphasis,
                            // Leaving, the cover is gone before it reaches the edge; returning, it
                            // is solid by the time it lands.
                            opacity: { duration: motionTokens.duration.base, ease: motionTokens.ease.standard }
                          }
                  }
                >
                  {/* No shared layoutId - shared morphs read as top-left; sheet rises from the bottom. */}
                  <AnimatePresence initial={false} custom={coverDir.current}>
                    <motion.div
                      key={song.id}
                      className="np-art__slide"
                      custom={coverDir.current}
                      variants={reduced ? coverFade : coverDeck}
                      initial="enter"
                      animate="center"
                      exit="exit"
                    >
                      <Artwork song={song} size="large" />
                      <AppleMotionArtwork song={song} enabled={isNarrowViewport} isPlaying={isPlaying} />
                    </motion.div>
                  </AnimatePresence>
                </motion.div>
                {/* Desktop bottom bar: the cover in miniature, and the one obvious way to put the
                    big cover away (lyrics fill the stage) or bring it back. */}
                {!isNarrowViewport ? (
                  <button
                    type="button"
                    className={`np-dock-cover${lyricsFull ? ' is-focus' : ''}`}
                    onClick={() => {
                      if (lyricsFull) {
                        setCoverHidden(false);
                        return;
                      }
                      setTab('lyrics');
                      setLyricsHidden(false);
                      setCoverHidden(true);
                    }}
                    aria-pressed={lyricsFull}
                    aria-label={lyricsFull ? 'Show cover' : 'Hide cover and focus the lyrics'}
                    title={lyricsFull ? 'Show cover' : 'Focus the lyrics'}
                  >
                    {song.artwork ? <img src={song.artwork} alt="" width={320} height={320} /> : null}
                  </button>
                ) : null}
                <motion.div
                  key={`meta-${song.id}`}
                  className="np-meta"
                  initial={reduced ? { opacity: 0 } : { opacity: 0, x: coverDir.current * 8 }}
                  animate={{ opacity: 1, x: 0 }}
                  transition={{ duration: motionTokens.duration.base, ease: motionTokens.ease.decelerate, delay: reduced ? 0 : motionTokens.delay.scene }}
                >
                  <h2 id="player-title" className="np-title">
                    <MarqueeText text={song.title}>
                      {onOpenAlbum ? (
                        <button
                          type="button"
                          className="np-link np-link--title"
                          title={song.album ? `Open album ${song.album}` : `Open ${song.title}`}
                          onClick={() => onOpenAlbum(song)}
                        >
                          {song.title}
                        </button>
                      ) : (
                        song.title
                      )}
                    </MarqueeText>
                  </h2>
              <p className="np-artist">
                    <MarqueeText text={song.artist}>
                    {onOpenArtist && artists.length > 0
                      ? artists.map((name, index) => (
                          <span key={`${name}-${index}`}>
                            {index > 0 ? <span className="np-artist-sep">, </span> : null}
                            <button
                              type="button"
                              className="np-link np-link--artist"
                              title={`Open artist ${name}`}
                              onClick={() => onOpenArtist(name)}
                            >
                              {name}
                            </button>
                          </span>
                        ))
                      : song.artist}
                    </MarqueeText>
              </p>
                  {/* Beside the title, as in Apple Music and Spotify: the action row keeps the tools. */}
                  <IconButton
                    icon={Heart}
                    label={liked ? 'Remove from likes' : 'Add to likes'}
                    active={liked}
                    className="np-action--like np-meta-like"
                    onClick={onLike}
                  />
                </motion.div>
                <div className="np-controls">
                  <Scrubber playhead={playhead} duration={duration} onSeek={onSeek} karaokeCoverage={liveKaraoke?.coverage ?? null} />
                  {playbackError ? <p className="playback-error" role="alert">{playbackError}</p> : null}
                  <div className="np-btns">
                    {onToggleShuffle ? (
                      <IconButton icon={Shuffle} label={shuffle ? 'Shuffle on' : 'Shuffle off'} active={shuffle} aria-pressed={shuffle} className="np-mode" onClick={onToggleShuffle} />
                    ) : null}
                    <IconButton icon={SkipBack} label="Previous track" onClick={goPrevious} solid />
                    <button
                      className={`ctrl-play tactile-control${isBuffering ? ' is-buffering' : ''}`}
                      onClick={onToggle}
                      aria-label={isPlaying ? 'Pause' : 'Play'}
                      aria-busy={isBuffering || undefined}
                      {...playPress}
                    >
                      <PlayPauseGlyph isPlaying={isPlaying} />
                      {/* A ring around the button, not a swapped glyph: the control keeps
                          its shape and stays pressable while the track loads. */}
                      {isBuffering ? <span className="ctrl-play-wait" aria-hidden="true" /> : null}
                    </button>
                    <IconButton icon={SkipForward} label="Next track" onClick={goNext} solid />
                    {onCycleRepeat ? (
                      <IconButton
                        icon={repeat === 'one' ? Repeat1 : Repeat}
                        label={repeat === 'one' ? 'Repeating this song' : repeat === 'all' ? 'Repeating the queue' : 'Repeat'}
                        active={repeat !== 'off'}
                        aria-pressed={repeat !== 'off'}
                        className="np-mode"
                        onClick={onCycleRepeat}
                      />
                    ) : null}
                  </div>
                  <div className="np-actions">
                    {/* Desktop bar only (CSS): the time beside the tools, as YouTube Music shows it. */}
                    <PlayerTime playhead={playhead} duration={duration} />
                    <IconButton
                      icon={Waves}
                      label={isNarrowViewport ? (mode === 'workspace' ? 'Show cover' : 'Show lyrics') : lyricsFull ? 'Show cover' : desktopLyricsVisible ? 'Hide lyrics' : 'Show lyrics'}
                      active={isNarrowViewport ? mode === 'workspace' : desktopLyricsVisible}
                      onClick={() => {
                        if (isNarrowViewport) {
                          if (mode === 'workspace') onOpenImmersive();
                          else onOpenWorkspace();
                          return;
                        }
                        if (lyricsFull) {
                          setCoverHidden(false);
                        } else if (desktopLyricsVisible) {
                          setLyricsHidden(true);
                        } else {
                          setTab('lyrics');
                          setLyricsHidden(false);
                        }
                      }}
                    />
                    <PlaylistMenu song={song} />
                    {connect ? <ConnectPicker connect={connect} variant="player" /> : null}
                    <IconButton icon={muted ? VolumeX : Volume2} label={muted ? 'Unmute' : 'Mute'} active={muted} onClick={onMute} />
                    {/* Lyrics-view tools. The panel's own Karaoke/Translate chrome is dropped inside the
                        player, so on a phone they live in the dock beside the like button. CSS shows
                        these only in the phone lyrics view. */}
                    {liveKaraoke ? (
                      <IconButton
                        icon={Mic}
                        label={karaokeButtonAriaLabel(liveKaraoke)}
                        active={liveKaraoke.active}
                        aria-pressed={liveKaraoke.active}
                        aria-busy={liveKaraoke.busy || undefined}
                        className={`np-action--tool${liveKaraoke.busy ? ' is-busy' : ''}`}
                        onClick={pressKaraoke}
                      />
                    ) : null}
                    {liveKaraoke && karaokeOn ? (
                      <IconButton
                        icon={SlidersHorizontal}
                        label="Karaoke mix: vocals and instruments"
                        aria-haspopup="dialog"
                        aria-expanded={mixOpen}
                        active={mixOpen}
                        className="np-action--tool"
                        onClick={openKaraokeMix}
                      />
                    ) : null}
                    {showTranslate ? (
                      <IconButton
                        icon={lyrics.translating ? LoaderCircle : Languages}
                        label={lyrics.translated ? 'Show original lyrics' : 'Translate lyrics to English'}
                        active={Boolean(lyrics.translated)}
                        disabled={Boolean(lyrics.translating)}
                        aria-pressed={Boolean(lyrics.translated)}
                        aria-busy={lyrics.translating || undefined}
                        className={`np-action--tool np-action--translate${lyrics.translating ? ' is-busy' : ''}`}
                        onClick={lyrics.onToggleTranslate}
                      />
                    ) : null}
                  </div>
                  {song ? (
                    <div className="np-live-karaoke">
                      <div className="np-live-karaoke-row">
                      <TactileButton
                        variant={liveKaraoke?.active ? 'primary' : 'secondary'}
                        icon={Mic}
                        className={`np-live-karaoke-btn${liveKaraoke?.busy ? ' is-busy' : ''}${liveKaraoke?.active ? ' is-on' : ''}${liveKaraoke?.status === 'catching-up' ? ' is-catching-up' : ''}`}
                        aria-label={liveKaraoke ? karaokeButtonAriaLabel(liveKaraoke) : undefined}
                        aria-pressed={liveKaraoke?.active ?? false}
                        aria-busy={liveKaraoke?.busy || undefined}
                        onClick={pressKaraoke}
                      >
                        {liveKaraoke ? karaokeButtonLabel(liveKaraoke) : 'Karaoke'}
                      </TactileButton>
                      {liveKaraoke && karaokeOn ? (
                        <IconButton
                          icon={SlidersHorizontal}
                          label="Karaoke mix: vocals and instruments"
                          aria-haspopup="dialog"
                          aria-expanded={mixOpen}
                          active={mixOpen}
                          className="np-live-karaoke-mix"
                          onClick={openKaraokeMix}
                        />
                      ) : null}
                      </div>
                      {liveKaraoke ? <KaraokeStatus karaoke={liveKaraoke} /> : null}
                    </div>
                  ) : null}
                </div>
              </div>

              <div className={`player-sidepanel ${tab === 'lyrics' ? 'is-lyrics' : ''}`} role="tabpanel" hidden={phoneCover} inert={desktopSolo} aria-hidden={desktopSolo || undefined}>
                {tab === 'lyrics' && !phoneCover ? (
                  <>
                    <p className="panel-title">Lyrics</p>
                    <LyricsPanel
                      {...lyrics}
                      actionsSlot={topActionsSlot}
                      hideBackdrop
                      softFocus
                      artworkUrl={lyrics.artworkUrl ?? song.artwork}
                      karaokeActive={liveKaraoke?.active ?? false}
                      karaokeBusy={liveKaraoke?.busy ?? false}
                      karaokeAriaLabel={liveKaraoke ? karaokeButtonAriaLabel(liveKaraoke) : undefined}
                      karaokeDisabled={false}
                      karaokeError={liveKaraoke?.error ?? null}
                      karaokeStage={liveKaraoke?.stage ?? null}
                      onToggleKaraoke={song && liveKaraoke ? pressKaraoke : undefined}
                      onOpenKaraokeMix={liveKaraoke ? openKaraokeMix : undefined}
                      songId={song.id}
                    />
                  </>
                ) : null}

                {tab === 'queue' ? (
                  <>
                    <p className="panel-title">Up Next</p>
                    <div className="queue-list">
                      {upNext.length > 0 ? (
                        upNext.map((item) => (
                          <button
                            key={item.id}
                            type="button"
                            className="q-item"
                            onClick={() => onPlayQueueSong?.(item)}
                          >
                            <Artwork song={item} size="small" />
                            <span className="q-copy">
                              <strong className="q-title">{item.title}</strong>
                              <small className="q-artist">{item.artist}</small>
                            </span>
                            <span className="q-dur">{formatTime(item.duration)}</span>
                          </button>
                        ))
                      ) : (
                        <p className="workspace-empty">Queue more tracks from Discover.</p>
                      )}
                    </div>
                  </>
                ) : null}

                {tab === 'related' ? (
                  <>
                    <p className="panel-title">Related</p>
                    <div className="related-grid">
                      {related.length > 0 ? (
                        related.map((item) => (
                          <button
                            key={item.id}
                            type="button"
                            className="rel-card"
                            onClick={() => onPlayQueueSong?.(item)}
                          >
                            <Artwork song={item} size="medium" />
                            <strong className="rel-title">{item.title}</strong>
                            <span className="rel-meta">{item.artist}</span>
                          </button>
                        ))
                      ) : (
                        <p className="workspace-empty">Suggestions appear as you listen.</p>
                      )}
                    </div>
                  </>
                ) : null}
              </div>
            </div>
          </div>
          {liveKaraoke ? (
            <>
              <KaraokeMixSheet
                open={mixOpen}
                karaoke={liveKaraoke}
                onClose={() => setMixOpen(false)}
                returnFocusRef={mixOpenerRef}
              />
              <KaraokeConsentSheet bytes={liveKaraoke.consent?.bytes ?? null} onAnswer={liveKaraoke.answerConsent} />
              <p className="sr-only" aria-live="polite">{liveKaraoke.announcement}</p>
            </>
          ) : null}
        </motion.div>
      ) : null}
    </AnimatePresence>
  );
}

/**
 * Apple editorial video artwork is a real release asset, not a generated visualizer.
 * The API only returns a match when a server-side lookup finds one; otherwise this renders
 * nothing and the existing static cover remains exactly as-is.
 */
function AppleMotionArtwork({ song, enabled, isPlaying }: { readonly song: UnifiedSong; readonly enabled: boolean; readonly isPlaying: boolean }) {
  const [canvas, setCanvas] = useState<MotionArtwork | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  // Keyed on the song's fields, not the object: the player hands down a fresh object for the
  // same song on unrelated re-renders, which would otherwise refetch.
  const { title, artist, album, duration } = song;

  useEffect(() => {
    if (!enabled) {
      setCanvas(null);
      return undefined;
    }
    const controller = new AbortController();
    setCanvas(null);
    void fetchCanvasArtwork({ title, artist, ...(album ? { album } : {}), duration }, controller.signal)
      .then((result) => {
        if (!controller.signal.aborted) setCanvas(result && canPlayMotion(result.videoUrl) ? result : null);
      })
      .catch(() => {
        // Motion art is optional decoration; an unavailable provider must never surface as playback failure.
        if (!controller.signal.aborted) setCanvas(null);
      });
    return () => controller.abort();
  }, [enabled, title, artist, album, duration]);

  useEffect(() => {
    const video = videoRef.current;
    if (!video) return;
    if (isPlaying) {
      void video.play().catch(() => undefined);
    } else {
      video.pause();
    }
  }, [canvas, isPlaying]);

  if (!canvas) return null;
  return (
    <video
      ref={videoRef}
      className="np-art__canvas"
      src={canvas.videoUrl}
      poster={song.artwork}
      muted
      loop
      playsInline
      autoPlay={isPlaying}
      preload="metadata"
      aria-hidden="true"
      onError={() => setCanvas(null)}
    />
  );
}

/** MP4 plays everywhere; an HLS-only asset is shown only where the browser plays HLS natively (Safari, iOS). */
function canPlayMotion(url: string): boolean {
  if (!/\.m3u8(?:$|[?#])/i.test(url)) return true;
  return document.createElement('video').canPlayType('application/vnd.apple.mpegurl') !== '';
}

function PlayPauseGlyph({ isPlaying }: { readonly isPlaying: boolean }) {
  return (
    <svg width="22" height="22" viewBox="0 0 24 24" aria-hidden="true">
      <path fill="currentColor" d={isPlaying ? 'M7 5h4v14H7zM13 5h4v14h-4z' : 'M8 5l11 7-11 7z'} />
    </svg>
  );
}

/** "1 Minute and 19 Seconds" - what Apple Music reads out for its timers. */
function spokenTime(seconds: number): string {
  const whole = Math.max(0, Math.round(seconds));
  const minutes = Math.floor(whole / 60);
  const rest = whole % 60;
  const minutePart = minutes > 0 ? `${minutes} ${minutes === 1 ? 'Minute' : 'Minutes'}` : '';
  const secondPart = rest > 0 || minutes === 0 ? `${rest} ${rest === 1 ? 'Second' : 'Seconds'}` : '';
  return [minutePart, secondPart].filter(Boolean).join(' and ');
}

/**
 * Playback position, built the way Apple Music's web player builds it.
 *
 * A native `<input type="range">` rather than a hand-rolled pointer dance: dragging past
 * the edge of the bar, releasing off-screen, arrow and Page keys, and screen-reader
 * semantics all come for free and all behaved badly in the custom version.
 *
 * The visual is only the track - a 7px bar whose fill edge is the playhead. The thumb is
 * an 18px transparent circle that exists purely to be grabbed, which is exactly what
 * Apple does: no knob appears, even on hover.
 *
 * The right-hand label counts down (-1:19), it does not show the track length.
 */
function Scrubber({
  playhead,
  duration,
  onSeek,
  karaokeCoverage
}: {
  readonly playhead: Playhead;
  readonly duration: number;
  readonly onSeek: (seconds: number) => void;
  /** Where the AI model has separated the song, tinted in the track. */
  readonly karaokeCoverage: KaraokeCoverage | null;
}) {
  const currentTime = usePlayhead(playhead);
  const [dragValue, setDragValue] = useState<number | null>(null);
  const karaokeGradient = useMemo(
    () =>
      karaokeCoverage
        ? coverageGradient(
            coverageRuns(karaokeCoverage.ready, karaokeCoverage.segmentSeconds, karaokeCoverage.totalSeconds),
            'transparent',
            'var(--karaoke-track-rest)'
          )
        : 'none',
    [karaokeCoverage]
  );
  const span = Math.max(duration, 1);
  // While dragging, the labels and fill follow the finger; the audio only moves on release
  // so a drag across a long track is one range request instead of a hundred.
  const value = clamp(dragValue ?? currentTime, 0, span);
  const remaining = Math.max(0, duration - value);

  const commit = (): void => {
    if (dragValue === null) return;
    const next = dragValue;
    setDragValue(null);
    onSeek(next);
  };

  return (
    <div className="progress listening-progress">
      <time
        className="progress-time"
        role="timer"
        dateTime={`PT${Math.floor(value)}S`}
        aria-label={`Elapsed ${spokenTime(value)}`}
      >
        {formatTime(value)}
      </time>
      <input
        type="range"
        className={`progress-range${dragValue !== null ? ' is-dragging' : ''}${karaokeCoverage ? ' has-karaoke-coverage' : ''}`}
        min={0}
        max={span}
        step={1}
        value={value}
        disabled={duration <= 0}
        aria-label="Playback progress"
        aria-valuetext={`${spokenTime(value)} of ${spokenTime(duration)}`}
        style={{
          '--progress': `${(value / span) * 100}%`,
          '--karaoke-coverage': karaokeGradient
        } as CSSProperties}
        onChange={(event) => setDragValue(Number(event.target.value))}
        onPointerDown={() => tapHaptic()}
        onPointerUp={commit}
        onPointerCancel={() => setDragValue(null)}
        onKeyUp={commit}
        onBlur={commit}
      />
      <time
        className="progress-time"
        role="timer"
        dateTime={`PT${Math.floor(remaining)}S`}
        aria-label={`Remaining ${spokenTime(remaining)}`}
      >
        -{formatTime(remaining)}
      </time>
    </div>
  );
}



/** The title and credits share the same reading pace. */
const MARQUEE_SPEED = motionTokens.marquee.pixelsPerSecond;
/** Space between the end of one lap and the start of the next; keep in step with .np-marquee__track gap. */
const MARQUEE_GAP = motionTokens.marquee.gap;

/**
 * One-line title or credits. Overflow waits a moment, then drifts right to left in a seamless loop,
 * translateX only; hovering or focusing it pauses the drift. Reduced motion shows an ellipsis instead.
 */
export function MarqueeText({ text, children = text }: { readonly text: string; readonly children?: ReactNode }) {
  const frameRef = useRef<HTMLSpanElement | null>(null);
  const measureRef = useRef<HTMLSpanElement | null>(null);
  const [overflow, setOverflow] = useState<number | null>(null);
  const reduced = useReducedMotion();
  const lap = overflow !== null && !reduced ? overflow + MARQUEE_GAP : null;
  const duration = lap === null ? 0 : Math.round(Math.max(motionTokens.marquee.minimumDuration, lap / MARQUEE_SPEED));

  // `duration` is a dependency because the track below is remounted when it changes: the observer
  // has to move to the new measuring element.
  useEffect(() => {
    const frame = frameRef.current;
    const measure = measureRef.current;
    if (!frame || !measure) return undefined;
    const update = (): void => {
      const width = measure.getBoundingClientRect().width;
      setOverflow(width > frame.clientWidth + 1 ? width : null);
    };
    update();
    const observer = new ResizeObserver(update);
    observer.observe(frame);
    observer.observe(measure);
    return () => observer.disconnect();
  }, [text, duration]);

  const style =
    lap === null
      ? undefined
      : ({
          '--marquee-duration': `${duration}s`,
          '--marquee-shift': `${lap}px`,
          '--marquee-hold': `${motionTokens.marquee.holdSeconds}s`
        } as CSSProperties);

  return (
    <span ref={frameRef} className={`np-marquee${lap === null ? '' : ' is-scrolling'}`} style={style}>
      {/* Keyed on the rounded duration: a resize that changes the pace restarts the lap instead of jumping mid-way. */}
      <span key={duration} className="np-marquee__track">
        <span ref={measureRef} className="np-marquee__item">{children}</span>
        {lap === null ? null : <span className="np-marquee__item" aria-hidden="true">{text}</span>}
      </span>
    </span>
  );
}


/** One status line under the Karaoke button; details and progress stay visible while the model starts. */
function KaraokeStatus({ karaoke }: { readonly karaoke: LiveKaraokeController }) {
  const [open, setOpen] = useState(false);
  const rootRef = useRef<HTMLDivElement | null>(null);
  const infoButtonRef = useRef<HTMLButtonElement | null>(null);

  // Close on outside press or Escape; a popover that can only be closed by its own button traps focus.
  // Escape is swallowed in the capture phase so the player behind it stays open (the next Escape closes it).
  useEffect(() => {
    if (!open) return undefined;
    const onPointerDown = (event: PointerEvent): void => {
      if (rootRef.current && !rootRef.current.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener('pointerdown', onPointerDown);
    const stopEscape = listenForEscape(document, () => {
      setOpen(false);
      infoButtonRef.current?.focus();
    });
    return () => {
      document.removeEventListener('pointerdown', onPointerDown);
      stopEscape();
    };
  }, [open]);

  let tone: 'error' | 'basic' | 'catching' | 'ai' | 'idle' = 'idle';
  let summary = 'Removes vocals, keeps bass and instruments';
  let detail: string | null =
    'Double-tap Karaoke to open the mix and choose how much voice and music you hear. Separation runs on this device; nothing is uploaded.';
  let technical: string | null = null;

  if (karaoke.error) {
    tone = 'error';
    summary = 'Karaoke couldn’t start';
    detail = 'Something went wrong while preparing the instrumental. Try turning karaoke off and on again, or play the song once more.';
    technical = karaoke.error;
  } else if (karaoke.active && karaoke.monoWarning) {
    tone = 'basic';
    summary = 'Mono track — vocals may remain';
    detail = 'This recording is mono, so the light vocal remover has little to work with. A stereo version will sound much cleaner.';
  } else if (karaoke.active && karaoke.backend === 'midside' && karaoke.block) {
    tone = 'basic';
    ({ summary, detail } = blockCopy(karaoke.block));
  } else if (karaoke.active && karaoke.backend === 'midside' && karaoke.fallbackReason) {
    tone = 'basic';
    summary = 'Light remover · AI stopped';
    detail =
      'The AI vocal remover stopped on this device, so Allegra carries on with the lighter remover, which leaves some vocals in. A reload or another browser may help.';
    technical = karaoke.fallbackReason;
  } else if (karaoke.active && karaoke.consent) {
    tone = 'basic';
    summary = 'Light remover on · AI model needs your OK';
  } else if (karaoke.active && karaoke.status === 'catching-up') {
    tone = 'catching';
    summary = 'Light remover here · AI catching up';
    detail =
      'You moved past the part the AI model has separated. The light remover keeps the vocals down until the AI catches up; the bright stretches on the bar are already separated.';
  } else if (karaoke.active && karaoke.busy) {
    tone = 'catching';
    summary = 'Light remover on · AI on its way';
    detail =
      'Vocals are down with the light remover while the on-device AI model gets ready. Each stretch switches to the AI as soon as it is separated, and the song is kept so it never separates twice.';
  } else if (karaoke.active && karaoke.backend === 'roformer') {
    tone = 'ai';
    summary = 'On-device AI vocal removal';
    detail =
      'A vocal-separation model runs privately on this device. Nothing is uploaded. Double-tap Karaoke (or use the sliders button) to mix vocals and instruments.';
  } else if (karaoke.active) {
    tone = 'basic';
    summary = 'Light remover on';
    detail = null;
  }

  const hasDetail = detail !== null;
  return (
    <div ref={rootRef} className={`np-live-karaoke-status is-${tone}`}>
      <p className={tone === 'error' ? 'np-live-karaoke-error' : 'np-live-karaoke-hint'} role={tone === 'error' ? 'alert' : undefined}>
        {summary}
        {hasDetail ? (
          <button
            ref={infoButtonRef}
            type="button"
            className="np-info-btn"
            aria-label="More about karaoke status"
            aria-expanded={open}
            aria-controls="karaoke-status-detail"
            onClick={() => setOpen((value) => !value)}
          >
            <Info size={14} aria-hidden="true" />
          </button>
        ) : null}
      </p>
      {hasDetail && open ? (
        <div id="karaoke-status-detail" className="np-info-pop" role="note">
          <p>{detail}</p>
          {technical ? <small>{technical.slice(0, 220)}</small> : null}
        </div>
      ) : null}
      <KaraokeProgress stage={karaoke.busy || karaoke.status === 'catching-up' ? karaoke.stage : null} />
      {karaoke.showMixHint ? (
        <p className="np-karaoke-hint-pill">
          <SlidersHorizontal size={13} aria-hidden="true" />
          <span>Double-tap Karaoke to mix the vocals back in</span>
          <button type="button" className="np-info-btn" aria-label="Got it" onClick={karaoke.dismissMixHint}>
            <X size={13} aria-hidden="true" />
          </button>
        </p>
      ) : null}
    </div>
  );
}
