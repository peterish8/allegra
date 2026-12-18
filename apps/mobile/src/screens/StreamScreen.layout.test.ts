import * as fs from 'fs';
import * as path from 'path';
import * as ts from 'typescript';

const source = fs.readFileSync(path.join(__dirname, 'StreamScreen.tsx'), 'utf8');
const file = ts.createSourceFile('StreamScreen.tsx', source, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
const nodes: ts.Node[] = [];
const visit = (node: ts.Node) => { nodes.push(node); ts.forEachChild(node, visit); };
visit(file);

// Stream's profile, Connect and Updates controls stay reachable while feed sections hydrate or scroll.
it('keeps the Stream Connect entry outside the scrolling or recycled feed', () => {
  const devices = nodes.find(node => ts.isJsxSelfClosingElement(node) && node.tagName.getText(file) === 'ConnectDropdown');
  expect(devices).toBeDefined();
  const ancestors: string[] = [];
  for (let node = devices?.parent; node; node = node.parent) {
    if (ts.isJsxElement(node)) ancestors.push(node.openingElement.tagName.getText(file));
    if (ts.isJsxAttribute(node)) ancestors.push(node.name.getText(file));
  }
  expect(ancestors).toContain('AppScreen');
  expect(ancestors).not.toContain('ListHeaderComponent');
  expect(ancestors).not.toContain('FlashList');
});

it('replaces the Stream explanation with the LuvLyrics updates dropdown', () => {
  expect(source).toContain('<StreamUpdatesDropdown');
  expect(source).not.toContain('About Stream');
  expect(source).not.toContain('STREAM_TOUR');
  const leadStart = source.indexOf('<View style={styles.headerLead}>');
  const actionsStart = source.indexOf('<View style={styles.headerActions}>');
  const actionsEnd = source.indexOf('</View>', actionsStart);
  const lead = source.slice(leadStart, actionsStart);
  const actions = source.slice(actionsStart, actionsEnd);
  expect(lead).toContain('<ProfileButton />');
  expect(lead).toContain('<RecentSwitch');
  expect(lead).not.toContain('<ConnectDropdown />');
  expect(actions.indexOf('<ConnectDropdown />')).toBeLessThan(actions.indexOf('<StreamUpdatesDropdown'));
  expect(source.indexOf('<ConnectDropdown />')).toBeLessThan(source.indexOf('<StreamUpdatesDropdown'));
});

it('keeps Songs and Playlists in one fixed-width segmented control', () => {
  const recent = fs.readFileSync(path.join(__dirname, '../components/stream/RecentShelf.tsx'), 'utf8');
  expect(recent).toContain('<Segmented<RecentView> value={view} options={RECENT_OPTIONS}');
  expect(recent).toContain("{ value: 'songs', label: 'Songs' }");
  expect(recent).toContain("{ value: 'playlists', label: 'Playlists' }");
  expect(recent).toContain('switch: { width: 164, flexShrink: 1 }');
  // A shorter capsule than the full 48dp target, which the hit slop makes up.
  // The switch's plate follows the shelf's own position, so a swipe on the shelf moves it too.
  expect(recent).toMatch(/label="Recent: songs or playlists" compact position=\{position\} \/>/);
});

it('slides Songs and Playlists on one track, on the same spring as the switch', () => {
  const recent = fs.readFileSync(path.join(__dirname, '../components/stream/RecentShelf.tsx'), 'utf8');
  expect(recent).toContain('withSpring(index, Motion.spring.open)');
  expect(recent).toMatch(/translateX: -position\.value \* width/);
});

it('lets a swipe on the shelf drag the track and the switch together, then settle on one view', () => {
  const recent = fs.readFileSync(path.join(__dirname, '../components/stream/RecentShelf.tsx'), 'utf8');
  const screen = fs.readFileSync(path.join(__dirname, 'StreamScreen.tsx'), 'utf8');
  // Vertical movement hands the touch to the feed's scroll.
  expect(recent).toContain('.failOffsetY([-10, 10])');
  expect(recent).toContain('swipePosition(dragFrom.value, e.translationX, width)');
  expect(recent).toContain('swipeTarget(position.value, e.velocityX)');
  // One shared position for the shelf and the header switch.
  expect(screen).toContain('const recentPosition = useSharedValue(0)');
  expect(screen).toContain('<RecentSwitch view={recentView} position={recentPosition}');
});

const flashList = () => nodes.find(node => ts.isJsxSelfClosingElement(node) && node.tagName.getText(file) === 'FlashList') as ts.JsxSelfClosingElement;
const listProp = (name: string) => flashList().attributes.properties.find(prop => ts.isJsxAttribute(prop) && prop.name.getText(file) === name);

it('does not let asynchronously restored home sections anchor the initial view below the header', () => {
  expect(listProp('maintainVisibleContentPosition')?.getText(file)).toMatch(/disabled:\s*true/);
});

// Owner report, 2026-11-06 (UI-01 / UI-03): "Jump back in" drew over the mood chips and a tall blank gap followed a
// short grid. FlashList placed the first section from a stale header offset and kept stale section sizes.
describe('feed measurement', () => {
  it('puts the mood chips in the feed as its first item, not in ListHeaderComponent', () => {
    expect(listProp('ListHeaderComponent')).toBeUndefined();
    expect(source).toMatch(/\[moodsSection, [^\n]*\.\.\.homeSections\]/);
  });

  it('keeps Reanimated layout animations out of the recycled feed cells', () => {
    const render = nodes.find(node => ts.isVariableDeclaration(node) && node.name.getText(file) === 'renderSection');
    expect(render?.getText(file)).not.toMatch(/RiseIn|entering=/);
  });
});

it('binds the header glow to the feed scroll and draws it instead of the static glow', () => {
  expect(source).toMatch(/<AppScreen[^>]*staticGlow=\{false\}/);
  expect(source).toMatch(/<HeaderGlow \{\.\.\.glow\.props\} \/>/);
  expect(source).toMatch(/glowScrolled\(contentOffset\.y\)/);
  expect(listProp('onScroll')?.getText(file)).toBe('onScroll={onScroll}');
});

it('places the dismissible recommendation before Jump back in and keeps the playable collection in Made for you', () => {
  const feature = nodes.find((node): node is ts.CallExpression => ts.isCallExpression(node)
    && node.expression.getText(file) === 'add'
    && node.arguments[0]?.getText(file) === "'world-cup-feature'");
  const jumpBackIn = nodes.find((node): node is ts.CallExpression => ts.isCallExpression(node)
    && node.expression.getText(file) === 'add'
    && node.arguments[0]?.getText(file) === "'jump-back-in'");
  const quickPicks = nodes.find((node): node is ts.CallExpression => ts.isCallExpression(node)
    && node.expression.getText(file) === 'add'
    && node.arguments[0]?.getText(file) === "'quick-picks'");
  const madeForYou = nodes.find((node): node is ts.CallExpression => ts.isCallExpression(node)
    && node.expression.getText(file) === 'add'
    && node.arguments[0]?.getText(file) === "'made-for-you'");
  expect(feature).toBeDefined();
  expect(jumpBackIn).toBeDefined();
  expect(quickPicks).toBeDefined();
  expect(madeForYou).toBeDefined();
  if (!feature || !jumpBackIn || !quickPicks || !madeForYou) throw new Error('Expected Stream sections.');
  expect(feature.getStart(file)).toBeLessThan(jumpBackIn.getStart(file));
  expect(jumpBackIn.getStart(file)).toBeLessThan(quickPicks.getStart(file));
  expect(feature.arguments[1].getText(file)).toContain('<WorldCupFeature');
  expect(source).not.toContain('WorldCupInvitations');
  expect(nodes.filter(node => ts.isJsxSelfClosingElement(node) && node.tagName.getText(file) === 'WorldCupFeature')).toHaveLength(1);
  expect(quickPicks.getStart(file)).toBeLessThan(madeForYou.getStart(file));

  const renderedNames: string[] = [];
  const inspect = (node: ts.Node) => {
    if (ts.isJsxSelfClosingElement(node) || ts.isJsxOpeningElement(node)) renderedNames.push(node.tagName.getText(file));
    ts.forEachChild(node, inspect);
  };
  inspect(madeForYou.arguments[1]);
  expect(renderedNames).not.toContain('WorldCupFeature');
  expect(renderedNames).toContain('WorldCupMixCard');

  const shelf = fs.readFileSync(path.join(__dirname, '../components/stream/WorldCupShelf.tsx'), 'utf8');
  expect(shelf).toContain('mix.songs.slice(0, 4)');
});
