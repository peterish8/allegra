"""What bench.py calls "rough" and "monkey": the app is killed, turned, hammered and cut off, and has to come through without a crash and where the listener left it."""
import re, time
import phone
from phone import APP, OUT, adb, died, do, everything, net, nodes, now, shell, touch
S = 'Paper Lantern Sky'; out = []
def head(ns=None): ns = ns if ns is not None else nodes(4) or []; return next((n.name for n in ns if 'h' in n.can and n.name), '') or next((n.name for n in ns if n.name), 'nothing')
def tell(what, ok, note=''):
    dead = died(); adb('logcat', '-c'); ok = ok and not dead and bool(shell('pidof', APP).strip()); out.append((what, 'fine' if ok else 'WRONG', (note + ' ' + '; '.join(dead))[:220].strip())); print('  ', *out[-1], flush=True)
def fenced():
    """Only the invented server can be reached, so nothing pressed here reaches anybody."""
    adb('root'); time.sleep(3); adb('wait-for-device'); phone.line = None; phone.eye(); uid = re.search(r'userId=(\d+)', shell('dumpsys', 'package', APP)); u = uid[1] if uid else '10100'
    for c in (f'iptables -I OUTPUT -m owner --uid-owner {u} -j REJECT', f'iptables -I OUTPUT -m owner --uid-owner {u} -d 10.0.2.2 -j ACCEPT', f'iptables -I OUTPUT -m owner --uid-owner {u} -o lo -j ACCEPT', f'ip6tables -I OUTPUT -m owner --uid-owner {u} -j REJECT'): shell(c)
    print('fenced in:', 'REJECT' in shell('iptables -S OUTPUT'))
def steps(*s):
    for x in s:
        if do(x) in (None, 'out'): return False
    return True
def player():
    return phone.playing()

def rough():
    fenced(); do('kill:'); do('open:'); time.sleep(6); adb('logcat', '-c')
    # Killed in the middle of things. It has to come back with the song, silent, on its page.
    steps('tap:^Stream', f'tap:{S}', 'wait:18'); was = player(); do('kill:'); time.sleep(1); do('open:'); time.sleep(4); ns = nodes() or []; tell('Killed while playing', any(S in n.name for n in ns) and player()[0] != 3, f'state before {was[0]}, after {player()[0]}, shows {head(ns)}')
    steps('tap:^Play'); seen = []
    for _ in range(12): time.sleep(1); seen.append(player())
    back = seen[-1]; tell('Play after that goes on from there', back[0] == 3 and back[1] > 9000, f'was at {was[1]} ms, then ' + ' '.join(f'{a}:{b}' for a, b, _ in seen[:6])); steps('tap:^Pause', 'wait:1'); do('kill:'); do('open:'); time.sleep(3); tell('Killed while paused', any(S in n.name for n in nodes() or []))
    steps('tap:Search', 'tap:^Search songs, artists and albums', 'wait:1', 'text:pap', 'wait:1.5'); do('die:'); do('open:'); time.sleep(3); ns = nodes() or []; tell('Closed by Android while searching', any(n.text == 'pap' for n in ns), 'the words are ' + ('still there' if any(n.text == 'pap' for n in ns) else 'gone, page: ' + head(ns)))
    steps('maybe:Leave search', 'tap:^Stream', 'tap:^Stream'); net('kbps=600'); steps(f'hold:{S}', 'wait:1', 'to:^Download', 'tap:^Download', 'wait:3'); do('kill:'); net('kbps=0'); do('open:'); time.sleep(12); steps('tap:You and settings', 'wait:.6', 'tap:Downloads', 'wait:2'); ns = nodes() or []; tell('Killed while downloading', any(S in n.name for n in ns), ' | '.join(phone.names(ns))[:150]); do('back:')
    # Turned on every page.
    ME = ['tap:You and settings', 'wait:.6']; MORE = ['tap:More', 'wait:.6']
    for name, route in {'Stream': ['tap:^Stream'], 'Mood': ['tap:^Stream', 'tap:Calm'], 'Search': ['tap:Search'], 'Library': ['tap:Library'], 'Player': ['maybe:Open the player'], 'Lyrics': ['maybe:Open the player', 'wait:1', 'tap:^Lyrics'], 'Up next': ['maybe:Open the player', 'wait:1', 'tap:Up next'], 'Song menu': ['tap:^Stream', f'hold:{S}'], 'Records': ['tap:^Stream', 'to:Open the shelf', 'tap:Open the shelf'], 'Settings': ME + ['to:Settings and privacy', 'tap:Settings and privacy'], 'Stats': ME + ['tap:Listening stats'],
                        'Luvs': MORE + ['tap:Luvs', 'wait:2'], 'World Cup': MORE + ['tap:Music World Cup'], 'Blend': MORE + ['tap:Blend'], 'Import': ME + ['tap:Import'], 'Scan': ME + ['tap:Scan a code'], 'Side bar': ME, 'About': ME + ['tap:About']}.items():
        home(); ok = steps(*route); time.sleep(1.2); before = head(); do('rot:1'); time.sleep(1.8); side = head(); do('rot:0'); time.sleep(1.8); after = head(); tell(f'Turned and back: {name}', ok and after == before, '' if after == before else f'“{before}” became “{after}” ({side} on its side)')
    # A page of the website opens in the browser; the app waits behind it and is still where it was.
    home(); ok = steps(*ME, 'tap:Settings and privacy', 'wait:1', 'to:Terms', 'wait:.5'); pid = shell('pidof', APP).strip(); ok = ok and steps('tap:Terms'); time.sleep(10); told = shell('echo', 'here').strip() == 'here'; then = shell('pidof', APP).strip(); away = ', '.join(sorted({m.pkg for m in everything()})[:3]); do('back:'); time.sleep(2)
    if 'Terms' not in phone.names(): do('back:'); time.sleep(2)
    tell('Terms in the browser, and back', ok and told and pid == then and 'Terms' in phone.names(), f'process {pid} then {then or "none"}, the phone {"answers" if told else "does not answer"}, in front: {away}, back on “{head()}”')
    # Two fingers' worth of haste.
    steps('tap:^Search', 'maybe:Clear', 'maybe:Leave search'); home(); at = {n: phone.find(n) for n in ('^Stream', '^Library')}  # Search a second time opens the keyboard, which covers the menu
    for i in range(24): touch([(*at[('^Stream', '^Library')[i % 2]].mid, 0)], 25, raw=True); time.sleep(.05)
    touch([(*at['^Library'].mid, 0)], 40, raw=True); time.sleep(1.5); tell('Tabs hammered, Library last', 'Library' in head(), head())
    home(); a, b = phone.find('^Calm'), phone.find('^Drive')
    for i in range(6): touch([(*(a if i % 2 == 0 else b).mid, 0)], 25, raw=True); time.sleep(.07)
    time.sleep(2); h = head(); do('back:'); time.sleep(1.2); tell('Two moods at once, then back', 'Jump back in' in phone.names() or 'Made for you' in phone.names(), f'opened “{h}”, back to “{head()}”')
    for name, what in (('a mood', '^Calm'), ('the player', 'Open the player'), ('the side bar', 'You and settings'), ('More', '^More'), ('Search', '^Search')):
        for ms in (60, 160, 280):
            home(); before = head(); n = phone.find(what)
            if not hasattr(n, 'mid'): tell(f'Back {ms} ms into opening {name}', False, 'not there'); continue
            touch([(*n.mid, 0)], 30, raw=True); time.sleep(ms / 1000); do('back:'); time.sleep(1.4); tell(f'Back {ms} ms into opening {name}', nodes() is not None and head() == before, '' if head() == before else f'ended on “{head()}”')
    # Song after song, faster than any of them can load.
    home(); steps(f'tap:{S}', 'wait:2', 'maybe:Open the player', 'wait:1.5'); nxt = phone.find('Next song')
    if hasattr(nxt, 'mid'):
        for _ in range(12): touch([(*nxt.mid, 0)], 25, raw=True); time.sleep(.08)
        time.sleep(6); tell('Next pressed twelve times', player()[0] == 3, f'state {player()[0]}')
    # Cut off, very large text, no movement: every page still opens.
    for name, on, off in (('No network', ['air:1', 'wait:3'], ['air:0', 'wait:4']), ('Text twice as large', ['big:2.0', 'wait:2'], ['big:1.0', 'wait:2']), ('Animations off', ['still:1', 'kill:', 'open:', 'wait:4'], ['still:0', 'kill:', 'open:', 'wait:4'])):
        steps(*on); bad = []
        for page, route in {'Stream': [], 'Mood': ['tap:Calm'], 'Search': ['tap:Search'], 'Library': ['tap:Library'], 'Player': ['maybe:Open the player'], 'Settings': ME + ['to:Settings and privacy', 'tap:Settings and privacy'], 'Stats': ME + ['to:Listening stats', 'tap:Listening stats'], 'Luvs': MORE + ['tap:Luvs'], 'Updates': ['tap:App updates']}.items():
            home(); ok = steps(*route); time.sleep(1.5)
            if not ok or nodes(3) is None: bad.append(page)
            if name == 'No network': print('     offline,', page + ':', ' | '.join(phone.names())[:260])
        tell(name + ': nine pages open', not bad, ', '.join(bad)); steps(*off)
    # The very first start without a network, which comes back a little later: the page has to fill by itself.
    for after in (.4, 1.5, 6):
        do('air:1'); time.sleep(3); shell('pm', 'clear', APP); do('open:'); time.sleep(after); do('air:0'); time.sleep(15); ns = phone.names(); tell(f'First start, the network comes back after {after} s', 'Made for you' in ns or 'Popular now' in ns, 'still says “You’re offline”' if any('offline' in n for n in ns) else '')
    done()
def home():
    from crawl import root
    root()
def monkey():
    fenced(); do('kill:'); do('open:'); time.sleep(6)
    for seed in (11, 22, 33):
        adb('logcat', '-c'); t = adb('shell', 'monkey', '-p', APP, '-s', str(seed), '--throttle', '70', '--pct-syskeys', '0', '--pct-appswitch', '3', '--pct-anyevent', '0', '--pct-rotation', '3', '-v', '2000', limit=420).decode('utf8', 'replace'); n = re.search(r'Events injected: (\d+)', t); shell('settings put system user_rotation 0')
        bad = re.findall(r'// (?:CRASH|NOT RESPONDING).*|// Short Msg.*|// Long Msg.*', t); (OUT / f'monkey-{seed}.txt').write_text(t[-200000:]); tell(f'Monkey, seed {seed}', bool(n) and not bad, f'{n[1] if n else 0} of 2000 events. ' + ' '.join(bad)[:180]); do('kill:'); do('open:'); time.sleep(3)
    done()
def done():
    (OUT / 'rough.md').write_text('| What | Came through | Note |\n|---|---|---|\n' + ''.join(f'| {a} | {b} | {c} |\n' for a, b, c in out)); wrong = [o for o in out if o[1] != 'fine']; print(f'\n{len(out)} tried, {len(wrong)} wrong:', *[f'  {a}: {c}' for a, _, c in wrong], sep='\n')
