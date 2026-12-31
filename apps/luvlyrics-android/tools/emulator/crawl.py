"""python crawl.py [group]   Presses every button on every page, once, and writes down what each one did: opened something, changed something, left the app, or nothing.
The walks show the app; this proves it. It needs the invented server, because it presses everything. Pages are listed in PAGES, in groups that can run at the same time."""
import json, re, sys, time
import phone
from phone import APP, OUT, adb, died, do, everything, net, nodes, shell
SONG = 'Paper Lantern Sky'; PLAYER = ['tap:Stream', 'to:Made for you', f'tap:{SONG}', 'wait:1.5', 'maybe:Open the player', 'wait:1.2']
ME = ['tap:You and settings', 'wait:.6']; MORE = ['tap:More', 'wait:.6']; SET = ME + ['tap:Settings and privacy', 'wait:.8']
PAGES = {
    'home': {'Stream': ['tap:Stream'], 'Mood': ['tap:Stream', 'tap:Calm', 'wait:1.5'], 'Search': ['tap:^Search', 'maybe:^Back', 'maybe:^Back', 'maybe:Leave search'], 'Search answers': ['tap:^Search', 'maybe:^Back', 'maybe:^Back', 'maybe:Leave search', 'tap:^Search songs, artists and albums', 'maybe:Clear', 'text:pap', 'wait:1.5'], 'Song menu': ['tap:Stream', 'tap:Stream', f'hold:{SONG}', 'wait:.8'], 'Change a song': ['tap:Stream', 'tap:Stream', f'hold:{SONG}', 'wait:.8', 'to:Change this song', 'tap:Change this song', 'wait:.8']},
    'find': {'Artist': ['tap:^Search', 'maybe:^Back', 'maybe:Leave search', 'to:Anirudh Kestrel', 'tap:Anirudh Kestrel', 'wait:1.5'], 'Records': ['tap:Stream', 'to:Open the shelf', 'tap:Open the shelf', 'wait:1.5'], 'Side bar': ME},
    'library': {'Library': ['tap:^Library', 'tap:^Library'], 'Library songs': ['tap:^Library', 'tap:^Library', 'tap:^Songs'], 'Library albums': ['tap:^Library', 'tap:^Library', 'tap:^Albums'], 'Library artists': ['tap:^Library', 'tap:^Library', 'tap:^Artists'], 'Playlist': ['tap:^Library', 'tap:^Library', 'tap:^Playlists', 'tap:night drive', 'wait:1.5'],
                'Playlist menu': ['tap:^Library', 'tap:^Library', 'tap:^Playlists', 'tap:night drive', 'wait:1.5', 'tap:More for night drive', 'wait:.6'], 'Liked songs': ['tap:^Library', 'tap:^Library', 'tap:^Playlists', 'tap:Liked songs', 'wait:1.5'], 'Downloads': ME + ['tap:Downloads', 'wait:1'], 'Import': ME + ['tap:Import', 'wait:1'], 'Stats': ME + ['tap:Listening stats', 'wait:1.5'], 'Scan': ME + ['tap:Scan a code', 'wait:1']},
    'player': {'Player': PLAYER, 'Player tools': PLAYER + ['tap:Sound and player tools', 'wait:.8'], 'Sleep timer': PLAYER + ['tap:Sleep timer', 'wait:.8'], 'Lyrics': PLAYER + ['tap:Lyrics', 'wait:2'], 'Up next': PLAYER + ['tap:Up next', 'wait:1'], 'What plays next': PLAYER + ['tap:Up next', 'wait:1', 'tap:What plays next', 'wait:.8'], 'Player song menu': PLAYER + ['tap:More for', 'wait:.8']},
    'settings': {'Settings': SET, 'About': ME + ['tap:About LuvLyrics', 'wait:1'], 'Updates': ['tap:Stream', 'tap:App updates', 'wait:1'], 'Devices': ME + ['tap:Devices', 'wait:1'], 'More': MORE, 'Luvs': MORE + ['tap:Luvs', 'wait:3'], 'World Cup': MORE + ['tap:Music World Cup', 'wait:1'], 'Blend': MORE + ['tap:Blend', 'wait:1'], 'LuvLink': MORE + ['tap:LuvLink', 'wait:1'],
                 'Allegra': ['tap:Search', 'tap:Ask Allegra', 'wait:1']},
}
PARTS = ['Sound and data', 'Playing', 'Lyrics', 'Allegra', 'Look and touch', 'Suggestions and privacy', 'Library and widget', 'This phone']
PAGES['more'] = {k: PAGES['settings'].pop(k) for k in ['More', 'Luvs', 'World Cup', 'Blend', 'LuvLink', 'Allegra']}
PAGES['player2'] = {k: PAGES['player'].pop(k) for k in ['Lyrics', 'Up next', 'What plays next', 'Player song menu']}
PAGES['parts'] = {'Settings, ' + p: SET + [f'to:{p}', f'tap:^{p}', 'wait:.8'] for p in PARTS[:4]}
PAGES['parts2'] = {'Settings, ' + p: SET + [f'to:{p}', f'tap:^{p}', 'wait:.8'] for p in PARTS[4:]}
SKIP = re.compile(r'^(Stream|Search|Library|More|Open the player|Close|Close more|Pause|Play|Start a room|Join)$')  # the way around, pressed all the time; and rooms on other people's servers
ALIKE = [(re.compile(p), r) for p, r in ((r'^Play from .*', 'Play from …'), (r'^Play .*', 'Play …'), (r'^More for .*', 'More for …'), (r'^Less of .*', 'Less of …'), (r'^Go to: .*', 'Go to: …'), (r'^Move .*', 'Move …'), (r'^Take .* off$', 'Take … off'), (r'^(Like|Add|Remove) .{25,}', 'Like …'))]
SONGS = {s[k] for s in json.loads((phone.pathlib.Path(__file__).resolve().parents[1] / 'fixtures/library.json').read_text(encoding='utf8')) for k in ('title', 'artist', 'album')}
EVERYWHERE = re.compile(r'^(Back$|You and settings$|Open the player|Saved\. Choose|Add to Liked)')  # stands on nearly every page: pressed on the first one
rows = []; bad = []; usual = set(); stop = float('inf')

def label(n, ns):
    """What a control is called: its own words, or those standing on it."""
    if n.name: return n.name
    a, b, c, d = n.box; inside = [m.name for m in ns if m.name and m is not n and a <= m.mid[0] <= c and b <= m.mid[1] <= d]; return ', '.join(dict.fromkeys(inside))[:70]
def kind(name):
    for p, r in ALIKE:
        if p.match(name): return r
    return 'a song or person' if any(name == s or name.startswith(s + ',') for s in SONGS) else name
def picture(ns): return {(n.name or label(n, ns), n.state, ''.join(c for c in n.can if c in 'SCd')) for n in ns if (n.name or 'c' in n.can) and not re.fullmatch(r'-?[\d:.,% ]+', n.name)}
def head(ns): return next((n.name for n in ns if 'h' in n.can and n.name), '') or next((n.name for n in ns if n.name), '?')
def root():
    """Back to the first page of Stream, whatever is open."""
    for _ in range(9):
        ns = nodes(5)
        if ns is None: do('open:'); continue
        n = phone.pick('^You and settings', ns)
        if n and phone.pick('^Jump back in~Made for you', ns) and not phone.pick('^Close~Close the player~Close more', ns): return True
        s = phone.pick('^Stream', ns)
        if s and not phone.pick('^Close~Close the player~Close more~Close up next', ns): do('tap:^Stream'); do('tap:^Stream')
        else: do('back:')
        time.sleep(.6)
    do('kill:'); do('open:'); time.sleep(2); return False
def go(route, down):
    root()
    for step in route:
        if do(step) in (None, 'out'): return False
        time.sleep(.35)
    time.sleep(.7)  # a shelf that still slides would be missed
    for _ in range(down): phone.touch([(540, 1500, 0), (540, 800, 260), (540, 800, 330)]); time.sleep(.5)
    return True

def crawl(page, route):
    if not go(route, 0): bad.append(f'{page}: could not get there'); print('CANNOT REACH', page, route, flush=True); return
    do('shot:page-' + re.sub(r'\W+', '-', page.lower())); done = set(); still = None
    for down in range(5):
        ns = nodes() or []; now = picture(ns)
        if down and now == still: break
        still = now; sign = head(ns); todo = []
        for n in ns:
            if not ('c' in n.can or 'e' in n.can) or 'd' in n.can: continue
            name = label(n, ns); k = kind(name)
            if not name and n.box[1] > 0: bad.append(f'{page}: a button without a name at {n.box}'); continue
            if k in done or SKIP.match(name) or k in usual: continue
            done.add(k); EVERYWHERE.match(k) and usual.add(k); todo.append((name, k, n.box))
        for name, k, box in todo:
            ns = nodes(3) or []; n = next((m for m in ns if label(m, ns) == name and ('c' in m.can or 'e' in m.can)), None)
            if time.time() > stop: bad.append(f'no time for the rest of {page}'); return
            if n is None:
                if not go(route, down): break
                ns = nodes(3) or []; n = next((m for m in ns if label(m, ns) == name and ('c' in m.can or 'e' in m.can)), None)
                if n is None: rows.append((page, k, 'was gone when its turn came')); continue
            if phone.size[1] * .78 < n.mid[1] < phone.size[1] * .92 and phone.pick('Open the player', ns):  # half under the mini player: a listener would pull it up first
                phone.touch([(540, 1300, 0), (540, 950, 260), (540, 950, 330)]); time.sleep(.6); ns = nodes(3) or []; n = next((m for m in ns if label(m, ns) == name and ('c' in m.can or 'e' in m.can)), n)
            before = picture(ns); x, y = n.mid; y = min(y, phone.size[1] - 8)
            phone.touch([(x, y, 0)], raw=True); did = 'NOTHING'
            for wait in (.5, .5, 1.2, 2):
                time.sleep(wait); all = everything(); mine = [m for m in all if m.pkg == APP and 'x' not in m.can]
                if not mine: did = 'left for ' + ', '.join(sorted({m.pkg for m in all})[:2]); break
                if (after := picture(mine)) != before:
                    new = [a[0] for a in after - before if a[0]]; did = f'opened “{head(mine)[:40]}”' if head(mine) != head(ns) else 'changed: ' + ', '.join(new[:3])[:70] if new else 'changed'; break
            dead = died()
            if dead or not shell('pidof', APP).strip() and not (time.sleep(1.5) or shell('pidof', APP).strip()) and shell('echo', 'here').strip() == 'here': why = [re.sub(r'\s+', ' ', x) for x in re.findall(r'ApplicationExitInfo #0:(.*?)(?:ApplicationExitInfo #1|$)', shell('dumpsys', 'activity', 'exit-info', APP), re.S)]; did = ('CRASHED ' + '; '.join(dead)[:160]) if dead else 'the app was gone: ' + (why or ['no reason kept'])[0][:300]; bad.append(f'{page} / {k}: {did}'); adb('logcat', '-c'); do('open:')
            if did == 'NOTHING': bad.append(f'{page} / {k}: nothing seemed to happen')
            rows.append((page, k, did)); print(f'  {page:<18} {k[:44]:<45} {did}', flush=True)
            if did.startswith(('opened', 'left', 'CRASHED', 'the app')):
                do('back:'); time.sleep(.7)  # whether this led back is seen when the next one is looked for
        phone.touch([(540, 1500, 0), (540, 800, 260), (540, 800, 330)]); time.sleep(.5)

def main(group):
    global stop
    import rough; phone.eye(); rough.fenced(); adb('logcat', '-c'); do('kill:'); do('open:'); time.sleep(5)
    # A small library to press in: a playlist with songs, some liked ones.
    for s in ['tap:More', 'tap:Playlist', 'wait:.6', 'text:night drive', 'tap:Create', 'wait:1.2', 'tap:Stream', 'tap:Stream', 'to:Made for you', f'hold:{SONG}', 'wait:.8', 'tap:Add to playlist~^Playlist', 'wait:.6', 'tap:night drive', 'wait:.6', f'hold:{SONG}', 'wait:.8', 'tap:Add to Liked songs~^Like', 'wait:.6']: do(s)
    t = time.time()
    for page, route in PAGES[group].items():
        if time.time() - t > 1080: bad.append(f'no time left for {page}'); print('TIME UP before', page); break
        stop = time.time() + 260; crawl(page, route)  # one long page may not eat the time of the others
    (OUT / f'crawl-{group}.md').write_text('| Page | Control | What it did |\n|---|---|---|\n' + ''.join(f'| {p} | {k} | {d} |\n' for p, k, d in rows))
    print(f'\n{group}: {len(rows)} controls pressed on {len({r[0] for r in rows})} pages in {time.time() - t:.0f} s.\nTO LOOK AT:', *(bad or ['nothing']), sep='\n  '); return 1 if any('CRASH' in b or 'could not get' in b for b in bad) else 0
if __name__ == '__main__': sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else 'home'))
