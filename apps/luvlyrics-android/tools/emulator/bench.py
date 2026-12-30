"""python bench.py [launch|frames|sound|offline|search ...]   Numbers from one emulator, as median, p95 and worst. They compare builds on one machine; they are never phone numbers.
The app has to be installed and talk to tools/mock-api.mjs on this computer (bench.sh does both)."""
import os, re, sys, time, traceback
import phone
from phone import APP, MAIN, OUT, adb, do, find, net, nodes, now, shell, touch
rows = []
def say(what, v, unit='ms', note=''):
    v = sorted(x for x in v if x is not None)
    if not v: rows.append((what, '-', '-', '-', 0, note or 'no result')); return
    at = lambda p: v[min(len(v) - 1, int(len(v) * p))]; rows.append((what, f'{at(.5):.0f} {unit}', f'{at(.95):.0f} {unit}', f'{v[-1]:.0f} {unit}', len(v), note)); print('  ', rows[-1], flush=True)
def look(on):
    """The eye makes the app describe its pages for a screen reader, which costs time. It is closed while frames are measured."""
    if on: phone.eye()
    else: phone.line = None; shell('am', 'force-stop', 'walk.eye'); time.sleep(1)

def start():
    shell('logcat', '-c'); t = shell('am', 'start', '-W', '-n', MAIN); n = re.search(r'TotalTime: (\d+)', t); state = re.search(r'LaunchState: (\w+)', t)
    for _ in range(30):
        m = re.search(r'Fully drawn ' + re.escape(APP) + r'\S*: \+(?:(\d+)s)?(\d+)ms', adb('logcat', '-d', '-s', 'ActivityTaskManager:I').decode('utf8', 'replace'))
        if m: break
        time.sleep(.2)
    return int(n[1]) if n else None, int(m[1] or 0) * 1000 + int(m[2]) if m else None, state[1] if state else '?'
def launch():
    for name, times, before in (('Cold start', 30, lambda: shell('am', 'force-stop', APP)), ('Back from the home screen', 10, lambda: shell('input', 'keyevent', '3'))):
        got = []
        for _ in range(times): before(); time.sleep(1.5); got.append(start()); time.sleep(1.2)
        kinds = ', '.join(f'{sum(g[2] == k for g in got)} {k}' for k in sorted({g[2] for g in got}))
        say(name + ', first picture', [g[0] for g in got], note=kinds)
        if times == 30: say(name + ', fully drawn', [g[1] for g in got])

def frames(what, act, times=1, rest=1.2, back=None):
    all = []; late = 0
    for _ in range(times):
        shell('dumpsys', 'gfxinfo', APP, 'reset'); act(); time.sleep(rest); t = shell('dumpsys', 'gfxinfo', APP, 'framestats')
        for part in t.split('---PROFILEDATA---')[1::2]:
            lines = [l.rstrip(',').split(',') for l in part.strip().splitlines()]; head = lines[0]
            for l in lines[1:]:
                if len(l) != len(head): continue
                r = dict(zip(head, map(int, l)))
                if r['Flags'] == 0 and 0 < r['FrameCompleted'] - r['IntendedVsync'] < 10 ** 10: all.append((r['FrameCompleted'] - r['IntendedVsync']) / 1e6)
        if back: back(); time.sleep(1)
    say(what, all, note=f'{len(all)} pictures, {100 * sum(a > 33 for a in all) / max(len(all), 1):.0f} % took over 33 ms')
def moving():
    look(True); do('kill:'); do('open:'); time.sleep(4); do('tap:Stream'); do('tap:Play Paper Lantern Sky~Paper Lantern Sky'); time.sleep(4); mini = find('Open the player'); mini = mini.mid if hasattr(mini, 'mid') else (350, 1390)
    do('kill:'); look(False); shell('am', 'start', '-W', '-n', MAIN); time.sleep(8); tap = lambda: shell('input', 'tap', *map(str, mini)); back = lambda: shell('input', 'keyevent', '4')
    frames('Opening the player, first time', tap, back=back); frames('Opening the player, later', tap, 8, back=back)
    u = phone.unit(); fling = lambda y, y2: shell('input', 'swipe', *(str(int(v * u)) for v in (540, y, 540, y2)), '120')
    frames('Scrolling Stream', lambda: fling(1700, 600), 5, rest=1.5); frames('Scrolling back up', lambda: fling(700, 1800), 5, rest=1.5)
    look(True)

def playing():
    """(state, position in ms, when that was true on the phone's clock in ms) as Android's own media list has it."""
    t = shell('dumpsys', 'media_session'); i = t.find('package=' + APP); m = re.search(r'state=PlaybackState \{state=(?:\w+\()?(\d+)\)?, position=(-?\d+).*?updated=(\d+)', t[i:]) if i >= 0 else None
    return (int(m[1]), int(m[2]), int(m[3])) if m else (0, 0, 0)
def sound():
    for kbps in (0, 256, 128, 64):
        shell('pm', 'clear', APP); shell('pm', 'grant', APP, 'android.permission.POST_NOTIFICATIONS')  # nothing of the last round may still be on the phone
        got = []; net(f'kbps={kbps}&rtt={0 if not kbps else 80}')
        for name in ('Glass Orchard', 'Dheemi Si Dhoop', 'Kanavu Thottam', 'Nilavin Paadal', 'Dil Ka Darwaza'):
            do('kill:'); do('open:'); do('tap:Search'); do('tap:^Search songs, artists and albums'); do('text:' + name.split()[0].lower()); hit = find(name, 25)
            if not hasattr(hit, 'mid'): got.append(None); continue
            time.sleep(1.5); hit = find(name, 3); at = touch([(*hit.mid, 0)], raw=True) / 1e6; res = None; until = time.time() + 40
            while time.time() < until:
                s, pos, when = playing()
                if s == 3 and when > at: res = when - at; break
                time.sleep(.1)
            got.append(res)
        say(f'Touch to sound, {kbps or "strong"} {"kbps" if kbps else "network"}', got, note=f'{sum(g is None for g in got)} of {len(got)} made no sound in 40 s' + ('; these invented songs are 256 kbps, so they start and then have to wait' if 0 < kbps < 256 else ''))
    net('kbps=0&rtt=0')
def offline():
    do('kill:'); do('open:'); do('tap:Stream'); do('tap:Paper Lantern Sky'); time.sleep(6); before = playing(); do('air:1'); seen = []
    for _ in range(30): s, p, w = playing(); seen.append((s, p + (now() / 1e6 - w if s == 3 else 0))); time.sleep(1)
    stopped = sum(s != 3 for s, _ in seen); lines = phone.names(); do('air:0'); t = now() / 1e6; back = None
    for _ in range(100):
        s, p, w = playing()
        if s == 3: back = 0 if not stopped else now() / 1e6 - t; break
        time.sleep(.3)
    print('   offline page said:', [x for x in lines if re.search('offline|network|connection|reach', x, re.I)][:5])
    rows.append(('30 s without a network while playing', 'kept playing' if not stopped else f'silent for {stopped} of 30 looks', f'moved {seen[-1][1] - seen[0][1]:.0f} ms' if seen else '-', 'plays again ' + (f'{back:.0f} ms after' if back is not None else 'NOT within 30 s'), 1, f'before: {before[:2]}')); print('  ', rows[-1])
def search():
    word = 'anirudhh'; lat = []; held = ('ani', 'anir', 'anirud'); wrong = []; net('hold=ani:1500'); net('hold=anir:1100'); net('hold=anirud:700')
    for turn in range(3):
        do('kill:'); do('open:'); do('tap:Search'); do('tap:^Search songs, artists and albums'); time.sleep(1); typed = ''
        for step in list(word) + ['<'] * 2:
            t = now(); do('del:1') if step == '<' else shell('input', 'text', step); typed = typed[:-1] if step == '<' else typed + step
            if len(typed) < 3: continue
            for _ in range(60):
                got = [n.name for n in nodes() or []]
                if any(typed in g.lower() and len(g) > len(typed) for g in got): (typed not in held or step == '<') and lat.append((now() - t) / 1e6); break
        time.sleep(2.5); shown = [n for n in phone.names() if re.search('Velmani|Kestrel', n)]; bad = [n for n in shown if 'anirud' not in n.lower() and 'velmani' not in n.lower() and 'kestrel' not in n.lower()]; wrong += bad
    net('hold=x:0'); say('Letter to matching answer', lat, note='without the three letters whose answers were held back on purpose; late answers for "ani", "anir", "anirud" ' + ('never replaced newer ones' if not wrong else f'showed up wrongly: {wrong[:3]}'))

if __name__ == '__main__':
    import rough
    phone.eye(); jobs = {'launch': launch, 'frames': moving, 'sound': sound, 'offline': offline, 'search': search, 'rough': rough.rough, 'monkey': rough.monkey}
    where = f"{shell('getprop', 'ro.product.model').strip()}, Android {shell('getprop', 'ro.build.version.release').strip()}, {shell('wm', 'size').split()[-1]}, {shell('nproc').strip()} cores; {(re.search(r'GLES: (.*)', shell('dumpsys', 'SurfaceFlinger')) or ['', '?'])[1].strip()[:110]}"
    for j in sys.argv[1:] or ['launch', 'frames', 'sound', 'offline', 'search']:
        print('==', j, flush=True)
        try: jobs[j]()
        except Exception as e: traceback.print_exc(); rows.append((j, 'failed', repr(e)[:60], '', 0, ''))
    out = [f'### Emulator numbers, not phone numbers', '', f"Build: {os.environ.get('BENCH_BUILD', '?')} at {os.environ.get('BENCH_COMMIT', '?')[:7]}. Device: {where}. The invented server shapes each answer, not the whole line.", '', '| What | Median | p95 | Worst | n | Note |', '|---|---|---|---|---|---|'] + ['| ' + ' | '.join(map(str, r)) + ' |' for r in rows] + ['', 'Crashes: ' + (', '.join(phone.died()) or 'none')]
    (OUT / 'bench.md').write_text('\n'.join(out)); print('\n'.join(out))
