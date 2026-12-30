"""Talks to one emulator or phone. ANDROID_SERIAL picks it (default emulator-5554), WALK_OUT is where files go (default build/walk).
With the eye (eye/, started by walk.sh) looking takes milliseconds and touches are exact. Without it `uiautomator` does the same slowly."""
import html, math, os, pathlib, re, shutil, socket, subprocess, sys, time, urllib.request
APP = 'com.peterish8.luvlyrics.next'; MAIN = APP + '/com.peterish8.luvlyrics.MainActivity'; PORT = 7801
SERIAL = os.environ.get('ANDROID_SERIAL', 'emulator-5554')
OUT = pathlib.Path(os.environ.get('WALK_OUT', pathlib.Path(__file__).resolve().parents[2] / 'build' / 'walk')); OUT.mkdir(parents=True, exist_ok=True)
SDK = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or ''
ADB = shutil.which('adb') or shutil.which('adb', path=os.path.join(SDK, 'platform-tools')) or 'adb'
touches = []  # (nanoseconds on the phone's clock, [(x, y, ms)]) of every finger, so the film can show it

mute = 0
def adb(*a, limit=60):
    """Three questions in a row without an answer mean that the emulator itself has stopped. Nothing is learned by waiting for it."""
    global mute
    try: r = subprocess.run([ADB, '-s', SERIAL, *a], capture_output=True, timeout=limit).stdout; mute = 0; return r
    except subprocess.TimeoutExpired:
        mute += 1; print('adb gave no answer in', limit, 's:', *a[:4], flush=True)
        if mute > 2: sys.exit('THE EMULATOR STOPPED ANSWERING. This says nothing about the app.')
        return b''
def shell(*a, limit=60): return adb('shell', *a, limit=limit).decode('utf8', 'replace')

line = None
def ask(what):
    """One question to the eye. None when there is no eye."""
    global line
    for _ in range(2):
        try:
            if line is None:
                s = socket.create_connection(('127.0.0.1', PORT), 2); s.settimeout(12); line = s.makefile('rwb')
            line.write((what + '\n').encode()); line.flush(); out = []
            while (r := line.readline()) and r != b'.\n': out.append(r.decode('utf8', 'replace').rstrip('\n'))
            if r: return out
        except OSError: pass
        line = None
    return None
def eye():
    """Starts the eye if it is installed and waits for it."""
    subprocess.Popen([ADB, '-s', SERIAL, 'shell', 'am instrument -w walk.eye/.Eye'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL); adb('forward', f'tcp:{PORT}', 'localabstract:walk.eye')
    for _ in range(40):
        if ask('clock'): return True
        time.sleep(.5)
    print('The eye did not open. Looking with uiautomator instead, which is slow.'); return False
def now():
    """The phone's own clock in nanoseconds, the one its films are stamped with."""
    a = ask('clock'); return int(a[0]) if a else int(float((shell('cat', '/proc/uptime').split() or [time.monotonic()])[0]) * 1e9)

size = None; turned = False
def unit():
    """Places in the walks are for a screen 1080 wide. This makes them fit the one that is here."""
    global size
    if size is None: size = list(map(int, re.findall(r'(\d+)x(\d+)', shell('wm', 'size'))[-1]))
    return size[0] / 1080

class Seen:
    """One thing on screen. can: c = can be tapped, l = held, s = scrolls, e = typed in, d = off, h = heading, S = selected, C = ticked, x = hidden behind something."""
    def __init__(s, window, pkg, can, box, text, desc, state, kind, does=''): s.window, s.pkg, s.can, s.box, s.text, s.desc, s.state, s.kind, s.does = window, pkg, can, box, text, desc, state, kind, does  # does = what a double tap is said to do
    @property
    def name(s): return s.desc or s.text or s.does
    @property
    def mid(s):
        """The middle of the part that is on the screen."""
        w, h = (max(size), max(size)) if size and turned else size or (9999, 9999); a, b, c, d = s.box; return (max(a, 0) + min(c, w)) // 2, (max(b, 0) + min(d, h)) // 2
def screen(v):
    """'800x1280@320' makes this phone a tablet, 'reset' brings it back."""
    global size
    wide, _, dense = v.partition('@'); shell('wm', 'size', wide); shell('wm', 'density', dense or 'reset'); size = None
def everything():
    a = ask('nodes')
    if a is not None:
        rows = [r.split('\t') for r in a]; return [Seen(r[0], r[1], r[2], list(map(int, r[3].split(','))), r[4], r[5], r[6], r[7], r[8]) for r in rows if len(r) == 9]
    x = ''
    for _ in range(4):
        x = adb('exec-out', 'uiautomator', 'dump', '/dev/tty').decode('utf8', 'replace')
        if '<hierarchy' in x: break
        time.sleep(.3)
    get = lambda n, k: html.unescape((re.search(k + r'="([^"]*)"', n) or [0, ''])[1]); flag = lambda n, k, c: c if get(n, k) == 'true' else ''
    return [Seen('1', get(n, 'package'), flag(n, 'clickable', 'c') + flag(n, 'long-clickable', 'l') + flag(n, 'scrollable', 's') + flag(n, 'selected', 'S') + flag(n, 'checked', 'C'), list(map(int, re.findall(r'\d+', get(n, 'bounds')))), get(n, 'text'), get(n, 'content-desc'), '', get(n, 'class')) for n in re.findall(r'<node [^>]*>', x)]

def nodes(patience=6):
    """What this app shows. None when another app stays in front, so nothing outside this app is touched. The system's own "isn't responding" boxes are put away and reported."""
    until = time.time() + patience
    while True:
        all = everything(); box = [n for n in all if re.search(r"isn.t responding|keeps stopping|has stopped", n.text)]
        if box:
            print('A SYSTEM BOX was in the way:', box[0].text); b = next((n for want in ('Wait', 'Close app', 'OK') for n in all if n.text == want), None)
            if b: touch([(*b.mid, 0)], 60, raw=True); time.sleep(1); continue
        mine = [n for n in all if n.pkg == APP and n.box[2] > n.box[0] and n.box[3] > n.box[1] and 'x' not in n.can]
        if mine or any('permissioncontroller' in n.pkg for n in all): return mine
        if time.time() > until: print('In front instead of the app:', sorted({n.pkg for n in all}) or 'nothing'); return None
        time.sleep(.3)

def pick(name, ns):
    """'Play#1' is the second one, 'Calm~Drive' the first of these that is there, '^Play' only the exact words."""
    for one in name.split('~'):
        t, _, i = one.partition('#'); exact = t.startswith('^'); t = t.lstrip('^')
        hit = [n for n in ns if t in (n.text, n.desc)] or [n for n in ns if t == n.does]
        if not hit and not exact: hit = [n for n in ns if t.lower() in (n.text + '|' + n.desc + '|' + n.does).lower()]
        seen, one_each = set(), []
        for n in hit:
            if n.mid not in seen: seen.add(n.mid); one_each.append(n)
        if len(one_each) > int(i or 0): return one_each[int(i or 0)]
    return None
def find(name, patience=4):
    """The thing called [name], waiting for it a little as a person would. 'out' when another app is in front."""
    until = time.time() + patience
    while True:
        ns = nodes()
        if ns is None: return 'out'
        hit = pick(name, ns)
        if hit: return hit
        if time.time() > until: print('NOT FOUND', name); return None
        time.sleep(.2)

def touch(path, ms=60, raw=False):
    """One finger along [path] = [(x, y, ms after landing)], in this screen's own pixels when [raw]. Answers when it landed."""
    k = 1 if raw else unit(); p = [(x * k, y * k, t) for x, y, t in path]
    if len(p) == 1: p.append((p[0][0], p[0][1], ms))
    a = ask('touch ' + ' '.join(f'{x:.1f},{y:.1f},{t:.0f}' for x, y, t in p))
    if a: at = int(a[0])
    else: at = now(); shell('input', 'swipe', str(int(p[0][0])), str(int(p[0][1])), str(int(p[-1][0])), str(int(p[-1][1])), str(int(p[-1][2])))
    touches.append((at, p)); return at
def wheel(degrees, x=540, y=1937, r=235):
    """One finger around the click wheel."""
    step = 6 if degrees > 0 else -6; turn = range(0, degrees + step, step)
    return touch([(x + r * math.cos(math.radians(a - 60)), y + r * math.sin(math.radians(a - 60)), i * 32) for i, a in enumerate(turn)])
def net(q):
    """Shapes the invented server: 'kbps=256&rtt=350', 'offline=1'. Does nothing against the real one."""
    try: return urllib.request.build_opener(urllib.request.ProxyHandler({})).open('http://127.0.0.1:9099/__' + ('log' if q == 'log' else 'net?' + q), timeout=5).read().decode()
    except OSError as e: print('no invented server:', e); return ''
def playing():
    """(state, position in ms, when that was true on the phone's clock in ms) as Android's own media list has it."""
    t = shell('dumpsys', 'media_session'); i = t.find('package=' + APP); m = re.search(r'state=PlaybackState \{state=(?:\w+\()?(\d+)\)?, position=(-?\d+).*?updated=(\d+)', t[i:]) if i >= 0 else None
    return (int(m[1]), int(m[2]), int(m[3])) if m else (0, 0, 0)
def names(ns=None): out = []; [out.append(n.name) for n in (ns if ns is not None else nodes() or []) if n.name and n.name not in out]; return out
def died(): return sorted(set(re.findall(r'(?:FATAL EXCEPTION.*|ANR in ' + re.escape(APP) + r'.*|Fatal signal.*)', adb('logcat', '-d').decode('utf8', 'replace'))))

def do(what):
    """One step. Returns when it happened, None if its target was not found, or 'out' if another app is in front."""
    global turned
    k, _, v = what.partition(':'); at = now()
    if k in ('tap', 'hold', 'twice', 'drag'):
        name, _, by = v.partition('>') if k == 'drag' else (v, '', ''); n = find(name)
        if n is None or n == 'out': return n
        x, y = n.mid
        if k == 'tap': at = touch([(x, y, 0)], raw=True)
        elif k == 'hold': at = touch([(x, y, 0)], 1100, raw=True)  # a phone without a graphics chip may be busy for half of that
        elif k == 'twice': at = touch([(x, y, 0)], raw=True); time.sleep(.05); touch([(x, y, 0)], raw=True)
        else: dx, dy, ms = (float(i) for i in by.split(',')); u = unit(); at = touch([(x, y, 0), (x + dx * u, y + dy * u, ms)], raw=True)  # drag:Name>dx,dy,ms
    elif k == 'maybe': return at if (nodes() and pick(v, nodes() or []) is None) else do('tap:' + v)  # a thing that may be there or not
    elif k == 'see':
        n = find(v)
        if n is None or n == 'out': return n
    elif k == 'to':  # scrolls until it can be seen well above the menu
        unit(); h = size[1]; was = None; saw = None; flipped = False  # at the end of a page it cannot come higher, and that is fine
        for i in range(30):
            ns = nodes(); n = pick(v, ns or [])
            if ns is None: return 'out'
            if n and (h * .12 < n.mid[1] < h * .74 or n.mid == was): return at
            was = n and n.mid; now_here = [m.mid for m in ns if m.name]
            if n and n.mid[1] <= h * .12: touch([(540, 900, 0), (540, 1200, 260), (540, 1200, 330)])
            elif not n and now_here == saw:  # the foot of the page: it may stand further up than where this began
                if flipped: break
                flipped = True
                for _ in range(7): touch([(540, 700, 0), (540, 1900, 90)]); time.sleep(.25)
            else: touch([(540, 1500, 0), (540, 1500 - (260 if n else 900), 260), (540, 1500 - (260 if n else 900), 330)])
            saw = now_here; time.sleep(.45)
        print('NOT FOUND by scrolling', v); return None
    elif k == 'end':  # flicks to the foot of a long page
        for _ in range(int(v or 6)): touch([(540, 1500, 0), (540, 500, 90)]); time.sleep(.3)
    elif k == 'sys':  # something outside the app: a permission question or the system's list of apps
        for _ in range(20):
            n = pick(v, everything())
            if n: at = touch([(*n.mid, 0)], raw=True); break
            time.sleep(.2)
        else: print('NOT FOUND outside the app', v); return None
    elif k == 'xy': at = touch([(*(float(i) for i in v.split(',')), 0)])
    elif k == 'swipe': x, y, x2, y2, *ms = (float(i) for i in v.split(',')); at = touch([(x, y, 0), (x2, y2, ms[0] if ms else 220)])
    elif k == 'turn': at = wheel(int(v))
    elif k == 'text':
        for c in v: shell('input', 'text', '%s' if c == ' ' else "'" + c + "'")
    elif k == 'del': shell('input', 'keyevent', *['67'] * int(v or 1))
    elif k == 'key': shell('input', 'keyevent', v)
    elif k == 'back':
        shell('input', 'keyevent', '4'); time.sleep(.25)
        if not any(n.pkg == APP for n in everything()): time.sleep(.5); print('back left the app' if not any(n.pkg == APP for n in everything()) else '', end='\n'); shell('am', 'start', '-W', '-n', MAIN)
    elif k == 'home': shell('input', 'keyevent', '3')
    elif k == 'open':
        shell('am', 'start', '-W', '-n', MAIN)
        for _ in range(3):
            if nodes(8) is not None: break
            shell('am', 'start', '-W', '-n', MAIN)
    elif k == 'link': shell('am', 'start', '-W', '-a', 'android.intent.action.VIEW', '-n', MAIN, '-d', "'" + v + "'")
    elif k == 'kill': shell('am', 'force-stop', APP)
    elif k == 'die': shell('input', 'keyevent', '3'); time.sleep(1); shell('am', 'kill', APP)  # as Android does it when it needs the room
    elif k == 'rot':
        turned = v == '1'; shell('settings', 'put', 'system', 'accelerometer_rotation', '0'); shell('settings', 'put', 'system', 'user_rotation', v)
    elif k == 'size': screen(v)
    elif k == 'big': shell('settings', 'put', 'system', 'font_scale', v)
    elif k == 'still': shell('settings', 'put', 'global', 'animator_duration_scale', '0' if v == '1' else '1')
    elif k == 'air': shell('cmd', 'connectivity', 'airplane-mode', 'enable' if v == '1' else 'disable')
    elif k == 'net': net(v)
    elif k == 'sound':  # is there really music? Android's own answer, twice
        a = playing(); time.sleep(3); b = playing(); where = lambda t: t[1] + (now() / 1e6 - t[2] if t[0] == 3 else 0); print('    SOUND:', {3: 'playing', 6: 'loading', 2: 'paused', 7: 'an error', 0: 'nothing', 1: 'stopped'}.get(b[0], b[0]), f'at {where(b) / 1000:.1f} s')
    elif k == 'say': print('   ', v[:40], '->', shell(v).strip()[:1500])
    elif k == 'wait': time.sleep(float(v))
    elif k == 'shot':
        (OUT / f'{v}.png').write_bytes(adb('exec-out', 'screencap', '-p')); ns = nodes(1) or []; print(f'[{v}]', ' | '.join(names(ns))[:1400])
    elif k == 'list': print(names())
    elif k == 'crash': print('crashes:', died()[:6] or 'none')
    elif k != 'look': raise SystemExit('unknown step ' + what)
    return at
