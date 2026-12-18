import * as fs from 'fs';
import * as path from 'path';
import { miniSurfacePlan } from './miniPlayerSurface';

// Owner, 1.41.3: the mini player is opaque with the cover's glow (never see-through), its scrubber sits on the very
// top edge with no gap, and the controls feel right (Next shows the tap, tabs read as tabs to TalkBack).
const read = (...parts: string[]): string => fs.readFileSync(path.join(__dirname, ...parts), 'utf8');
const code = (text: string): string => text.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '').replace(/\{\/\*[\s\S]*?\*\/\}/g, '');

describe('miniSurfacePlan', () => {
  it('draws the cover glow whenever there is a cover, animated on capable phones', () => {
    expect(miniSurfacePlan({ uri: 'file://cover.jpg', lowEnd: false, batterySaver: false })).toEqual({ kind: 'glow', animate: true });
  });

  it('keeps the glow but holds it still on low-end phones and under Battery Saver', () => {
    expect(miniSurfacePlan({ uri: 'file://cover.jpg', lowEnd: true, batterySaver: false })).toEqual({ kind: 'glow', animate: false });
    expect(miniSurfacePlan({ uri: 'file://cover.jpg', lowEnd: false, batterySaver: true })).toEqual({ kind: 'glow', animate: false });
  });

  it('falls back to the plain solid surface only with no cover', () => {
    expect(miniSurfacePlan({ uri: undefined, lowEnd: false, batterySaver: false })).toEqual({ kind: 'solid' });
    expect(miniSurfacePlan({ uri: '', lowEnd: false, batterySaver: false })).toEqual({ kind: 'solid' });
    expect(miniSurfacePlan({ uri: null, lowEnd: true, batterySaver: true })).toEqual({ kind: 'solid' });
  });
});

describe('mini player surface is opaque', () => {
  const glow = code(read('MiniPlayerGlow.tsx'));
  const theme = read('..', 'constants', 'allegraTheme.ts');

  it('paints an opaque base under the glow and draws the glow at full strength', () => {
    expect(glow).toMatch(/base: \{ overflow: 'hidden', backgroundColor: ShellFrost\.miniBase \}/);
    expect(glow).toMatch(/miniSurfacePlan\(\{ uri, lowEnd, batterySaver \}\)/);
    expect(glow).toMatch(/active=\{active && plan\.animate\}/);
    expect(theme).toMatch(/miniBase: '#050505'/);
    expect(theme).toMatch(/miniGlowOpacity: 1,/);
    // An opaque hex base, and a scrim light enough to keep the glow's colour.
    const tint = theme.match(/miniTint: 'rgba\(\d+, \d+, \d+, ([\d.]+)\)'/);
    expect(tint).not.toBeNull();
    expect(Number(tint?.[1])).toBeLessThanOrEqual(0.4);
  });

  it('no longer turns the mini player see-through or grey for Reduce Transparency', () => {
    expect(glow).not.toMatch(/useReduceTransparency/);
    expect(glow).not.toMatch(/shellIsSolid/);
  });
});

// 1.74.0 (owner's Spotify reference, with real seeking): the line runs along the floating card's bottom edge and the
// touch band under the cover reaches down into the gap above the tabs, never over the cover, title, buttons or tabs.
describe('mini player seek line sits on the card’s bottom edge', () => {
  const scrubber = code(read('MiniScrubber.tsx'));
  const pill = code(read('PillPlayer.tsx'));

  it('draws a thin line on the bottom edge inside the rounded corners, thickening upward', () => {
    expect(scrubber).toMatch(/track: \{ position: 'absolute', bottom: 0, height: SCRUB_LINE, overflow: 'hidden'/);
    expect(scrubber).toMatch(/transformOrigin: 'bottom'/);
    expect(pill).toMatch(/seekLine: \{ left: MINI_CONTENT_PADDING, right: MINI_CONTENT_PADDING \}/);
    expect(pill).toMatch(/<MiniScrubLine scrub=\{scrub\} style=\{styles\.seekLine\} \/>\s*<\/View>/);
  });

  it('takes touches in its own band, aligned with the line, outside the row and above the tabs', () => {
    expect(pill).toMatch(/band: \{ position: 'absolute', bottom: 0, left: MINI_SHELL_SIDE_INSET \+ MINI_CONTENT_PADDING, right: MINI_SHELL_SIDE_INSET \+ MINI_CONTENT_PADDING \}/);
    expect(pill).toMatch(/style=\{\[styles\.band, \{ height: SEEK_BAND_HEIGHT \+ MINI_NAV_GAP \}\]\}/);
    // The card and the closed player sheet use one geometry: both sit on shellNavHeight of the window.
    expect(pill).toMatch(/const bottom = shellNavHeight\(height, insets\.bottom, fontScale\);/);
    expect(pill).toMatch(/const restY = miniSheetRestY\(Math\.max\(height, Dimensions\.get\('screen'\)\.height\), height, insets\.bottom, fontScale\);/);
    // The shell itself lets touches through; only the card and the band take them.
    expect(pill).toMatch(/: 'box-none'\} style=\{\[styles\.shell/);
  });

  it('follows the finger on the UI thread and seeks once, on release or tap', () => {
    expect(scrubber).toMatch(/Gesture\.Exclusive\(pan, tap\)/);
    expect(scrubber).toMatch(/\.onUpdate\(e => \{ if \(gestureOwnsSong\(startGeneration\.value, generation\.value\)\) held\.value = scrubFraction\(e\.x, width\.value\); \}\)/);
    expect(scrubber).toMatch(/\.onEnd\(e => \{ runOnJS\(finish\)\(scrubFraction\(e\.x, width\.value\), startGeneration\.value\); \}\)/);
    // A refused seek clears only its own held target, never a newer seek's.
    expect(scrubber).toMatch(/const seek = seeks\.begin\(\);/);
    expect(scrubber).toMatch(/if \(!seeked && seeks\.owns\(seek\)\) pending\.value = -1;/);
    // No seek command on every frame.
    expect(scrubber).not.toMatch(/onUpdate\([^)]*runOnJS/);
    expect(scrubber).not.toMatch(/useState/);
  });

  it('holds the released target until the player catches up and forgets it on a new song', () => {
    // Settled only by the player's own report, never by the seek's optimistic write of the target.
    expect(scrubber).toMatch(/seekConfirmed\(pending\.value, positionSV\.value, durationSV\.value, isSeeking\.value\)/);
    expect(scrubber).toMatch(/shownFraction\(held\.value, pending\.value, positionSV\.value, durationSV\.value, pendingAge\.value >= 1\)/);
    expect(scrubber).toMatch(/generation\.value \+= 1;\s*held\.value = -1;\s*pending\.value = -1;/);
  });

  it('only scrubs a local song of known length and reports seeks it did not make', () => {
    expect(pill).toMatch(/const enabled = canScrub\(duration, loading, !!onSeek\);/);
    expect(pill).toMatch(/if \(target === null\) return false;/);
  });
});

describe('mini player and navigation controls', () => {
  // The mini player: the saved mark (⊕ / ✓, opens "Saved in"), then play, on a floating rounded card. Song options
  // are a long press on the song (owner, 2026-11-13: no ••• on the mini player), also a TalkBack action. Next is the
  // swipe, and TalkBack keeps its "Next song" action.
  it('shows the saved mark and play, opens song options on a long press, and Next stays reachable', () => {
    const pill = code(read('PillPlayer.tsx'));
    const heart = pill.indexOf("'Saved. Change where it is saved' : 'Save to Liked songs and choose playlists'");
    const play = pill.indexOf('<PlaybackButton size={48}');
    expect(pill).not.toMatch(/ellipsis-horizontal/);
    expect(pill).toMatch(/onLongPress=\{onMore\}/);
    expect(pill).toMatch(/\{ name: 'longpress', label: 'Song options' \}/);
    expect(heart).toBeGreaterThan(0);
    expect(play).toBeGreaterThan(heart);
    expect(pill).not.toMatch(/label="Next song"/);
    expect(pill).toMatch(/\{ name: 'next', label: 'Next song' \}/);
    expect(pill).toMatch(/const which = miniSwipe\(/);
  });

  // 1.74.0 (owner's Spotify reference): a floating card in from both edges with all corners rounded, a small gap above
  // the navigation, and no device or connect icon: the cover, the title over the artist, the saved mark, then play.
  it('floats the card above the navigation with the cover, the song, the saved mark and play, and no device icon', () => {
    const pill = code(read('PillPlayer.tsx'));
    expect(pill).toMatch(/card: \{ position: 'absolute', top: 0, \.\.\.miniShellOutline, overflow: 'hidden' \}/);
    expect(pill).toMatch(/style=\{\[styles\.shell, \{ bottom, height: cardHeight \+ MINI_NAV_GAP \}, createDim\]\}/);
    expect(pill).not.toMatch(/speaker|cast|devices|connect-device|tv-outline/i);
    const cover = pill.indexOf('<Artwork uri={displayed.coverImageUri}');
    const title = pill.indexOf('<Marquee text={displayed.title}');
    const saved = pill.indexOf('<MorphIcon on={!!saved}');
    const play = pill.indexOf('<PlaybackButton size={48}');
    expect(cover).toBeGreaterThan(0);
    expect(title).toBeGreaterThan(cover);
    expect(saved).toBeGreaterThan(title);
    expect(play).toBeGreaterThan(saved);
    // Title and artist stay single-line and never run under the buttons.
    expect(pill).toMatch(/copy: \{ flex: 1, minWidth: 0 \}/);
    expect(pill).toMatch(/<Text variant="secondary" tone="secondary" numberOfLines=\{1\}>/);
  });

  it('clips the glow or the solid colour to the card without changing the glow', () => {
    const background = code(read('MiniPlayerBackground.tsx'));
    expect(background).toMatch(/<MiniPlayerGlow uri=\{uri\} active=\{active\} \/>/);
    const solid = code(read('MiniPlayerSolid.tsx'));
    expect(solid).toMatch(/interpolateColor\(mix\.value, \[0, 1\], \[from\.value, to\.value\]\)/);
    expect(solid).toMatch(/Motion\.duration\.tint/);
    expect(solid).toMatch(/useReducedMotion/);
    expect(solid).not.toMatch(/GlowBackground|BlurView|blurRadius|opacity: 0\./);
  });

  // 1.74.0 (owner: "add to playlist and play/pause not aligned"): Android draws an icon-font glyph inside its text line's
  // font padding, so the saved mark sat a little off the native play glyph, which is drawn on a canvas at the exact
  // centre. Both glyphs are now centred on their 48dp slot: no font padding, a line exactly as tall as the glyph.
  it('centres the saved mark and play glyphs on the same line', () => {
    const pill = code(read('PillPlayer.tsx'));
    expect(pill).toMatch(/iconStyle=\{centredGlyph\(ACTION_GLYPH\)\}/);
    const motion = code(read('allegra/motion.tsx'));
    expect(motion).toMatch(/export const centredGlyph = \(size: number\)/);
    expect(motion).toMatch(/includeFontPadding: false/);
    const button = code(read('../ui/PlaybackButton.tsx'));
    expect(button).toMatch(/style=\{plain \? centredGlyph\(glyph\) : undefined\}/);
  });

  // 1.44.0 (owner: "place neatly like Spotify"): one glyph size, even 44dp slots, each a 48dp touch.
  it('sets song options, the saved mark and play on one rhythm and one size', () => {
    const pill = code(read('PillPlayer.tsx'));
    expect(pill).toMatch(/const ACTION_GLYPH = 26;/);
    expect(pill).toMatch(/const ACTION_SLOT = 48;/);
    expect(pill).toMatch(/action: \{ width: ACTION_SLOT, height: Control\.target/);
    // Every control occupies the same 48dp slot.
    expect(pill).toMatch(/const ACTION_SLOP = \{ left: 0, right: 0, top: 0, bottom: 0 \}/);
    expect(code(read('..', 'ui', 'PlaybackButton.tsx'))).toMatch(/const glyph = plain \? 26 :/);
    expect(pill).toMatch(/onIcon="checkmark-circle" offIcon="add-circle-outline" size=\{ACTION_GLYPH\}/);
  });

  it('the local mini player passes song options and the saved mark; the Connect one passes song options', () => {
    const mini = code(read('MiniPlayer.tsx'));
    expect(mini).toMatch(/onMore=\{\(\) => songActions\.open\(currentSong, \{ current: true \}\)\}\s*\n\s*saved=\{isSaved\}\s*\n\s*onSave=\{\(\) => tapSaved\(currentSong, isSaved\)\}/);
    expect(code(read('connect', 'ConnectMiniPlayer.tsx'))).toMatch(/onMore=\{\(\) => setMenuOpen\(true\)\}/);
  });

  it('the native navigation tabs read as tabs to TalkBack', () => {
    const tabBar = read('..', '..', 'android', 'app', 'src', 'main', 'java', 'com', 'lyricflow', 'app', 'views', 'NativeTabBarView.kt');
    expect(tabBar).toMatch(/if \(variant == "v6" && !moreTab\) info\.roleDescription = "Tab"/);
    expect(tabBar).toMatch(/info\.isSelected = host\.isSelected/);
  });
});

describe('the classic mini player’s skip buttons', () => {
  // Owner, 2026-11-13: playback controls on Android's main thread, not through JavaScript.
  test('show loading and retry in the play slot, with no second press scale around it', () => {
    const mini = code(read('MiniPlayer.tsx'));
    expect(mini).toMatch(/<NativePlaybackControl plain size=\{Control\.target\} status=\{status\} onPress=\{onToggle\} \/>/);
    expect(mini).toMatch(/status=\{playbackStatus\}/);
    expect(mini).not.toMatch(/playButtonScale|animatedButtonStyle/);
  });

  test('skip on the main thread and do not also skip from the press handler', () => {
    const mini = code(read('MiniPlayer.tsx'));
    expect(mini).toMatch(/<NativeSkip direction=\{-1\} enabled=\{nativeSkip && showSkipButtons\} slop=\{SKIP_SLOP\} label="Previous song">/);
    expect(mini).toMatch(/<NativeSkip direction=\{1\} enabled=\{nativeSkip && showSkipButtons\} slop=\{SKIP_SLOP\} label="Next song">/);
    // The native touch area grows with the Pressable's hitSlop to the 48 dp target.
    expect(mini).toMatch(/const SKIP_SLOP = \(Control\.target - SKIP_BUTTON_WIDTH\) \/ 2;/);
    expect(mini).toMatch(/if \(!\(nativeSkip && showSkipButtons\)\) onSkipBack\(e\)/);
    expect(mini).toMatch(/if \(!\(nativeSkip && showSkipButtons\)\) onSkipForward\(e\)/);
  });
});
