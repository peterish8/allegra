/**
 * 1.74.0 (owner): Up next and the player's sheets (the sleep timer first) were "too frosted and see-through", with a
 * white edge leaking round them, and the All / Familiar / Discover pill row was "too big". These read the source and
 * the tokens, as the other design guards do.
 */
jest.mock('react-native-reanimated', () => ({ Easing: { bezier: () => (t: number) => t, linear: (t: number) => t } }));

import * as fs from 'fs';
import * as path from 'path';
import { PlayerGlass } from '../../constants/allegraTheme';

const read = (...parts: string[]) => fs.readFileSync(path.join(__dirname, ...parts), 'utf8').replace(/\r\n/g, '\n');
const code = (text: string) => text.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '').replace(/\{\/\*[\s\S]*?\*\/\}/g, '');

describe('the player glass', () => {
  it('has half the old frost and is close to opaque, with no lit edge or sheen', () => {
    // 1.73 drew this glass with a blur of 85 over a 30% tint.
    expect(PlayerGlass.intensity).toBeLessThanOrEqual(85 / 2);
    expect(PlayerGlass.tint).toBeGreaterThanOrEqual(0.8);
    expect(PlayerGlass.edge).toBe(false);
    expect(PlayerGlass.sheen).toBe(false);
  });

  it('shades everything outside a player sheet much darker than other sheets', () => {
    expect(PlayerGlass.scrim).toBeGreaterThanOrEqual(0.7);
    const sheet = code(read('../../ui/Sheet.tsx'));
    expect(sheet).toMatch(/surface === 'player' \? PlayerGlass\.scrim : SCRIM/);
    expect(sheet).toMatch(/<Frosted radius=\{CORNER\} intensity=\{PlayerGlass\.intensity\} tint=\{PlayerGlass\.tint\} edge=\{PlayerGlass\.edge\} sheen=\{PlayerGlass\.sheen\} palette=\{palette\} \/>/);
  });

  it('lets the frosted material leave out its sheen', () => {
    const frosted = code(read('../allegra/Frosted.tsx'));
    expect(frosted).toMatch(/sheen = true/);
    expect(frosted).toMatch(/\{sheen \? \(/);
  });
});

describe('Up next', () => {
  const panel = code(read('UpNextPanel.tsx'));

  it('uses the player glass', () => {
    expect(panel).toMatch(/<Frosted radius=\{28\} intensity=\{PlayerGlass\.intensity\} tint=\{PlayerGlass\.tint\} edge=\{PlayerGlass\.edge\} sheen=\{PlayerGlass\.sheen\} palette=\{palette\} \/>/);
  });

  it('has no filter pill row: the queue is always shown whole', () => {
    expect(panel).not.toMatch(/Segmented/);
    expect(panel).not.toMatch(/filterQueue|UpNextFilter|setFilter/);
  });

  it('offers Familiar and Discover from one small button in the header', () => {
    expect(panel).toMatch(/<IconButton icon="options-outline" label="Familiar or Discover" size="sm"/);
    expect(panel).toMatch(/<QueueMixMenu/);
  });

  it('hangs the menu below the measured header, never over its buttons', () => {
    expect(panel).toMatch(/<View style=\{styles\.head\} onLayout=\{e => \{ const \{ y, height \} = e\.nativeEvent\.layout; setMixMenuTop\(Math\.ceil\(y \+ height\) \+ MIX_MENU_GAP\); \}\}>/);
    expect(panel).toMatch(/<QueueMixMenu open=\{mixOpen\} top=\{mixMenuTop\} /);
    expect(panel).not.toMatch(/MIX_MENU_TOP = 64/);
  });

  it('closes the menu with the panel and on Android Back', () => {
    expect(panel).toMatch(/useEffect\(\(\) => \{ if \(!open\) setMixOpen\(false\); \}, \[open\]\);/);
    const menu = read('QueueMixMenu.tsx');
    expect(menu).toMatch(/BackHandler\.addEventListener\('hardwareBackPress', \(\) => \{ onClose\(\); return true; \}\)/);
    expect(menu).toMatch(/return \(\) => sub\.remove\(\);/);
  });
});

describe('an Up next row', () => {
  // 1.74.0 (owner: "song name and artist positions awkward"): the native list measured each line with its font
  // padding, so the title and artist sat loose and off the cover's middle.
  it('centres the title and artist on the cover by their letters, 2dp apart', () => {
    const kt = read('../../../android/app/src/main/java/com/lyricflow/app/views/NativeQueueListView.kt');
    expect(kt).toMatch(/val titleH = titleM\.descent - titleM\.ascent/);
    expect(kt).toMatch(/val subH = subM\.descent - subM\.ascent/);
    expect(kt).toMatch(/const val TEXT_GAP_DP = 2f/);
    expect(kt).not.toMatch(/titleM\.bottom - titleM\.top/);
  });

  it('draws the same way where the list is React Native', () => {
    expect(read('UpNextPanel.tsx')).toMatch(/rowTitle: \{[^}]*includeFontPadding: false/);
  });
});
