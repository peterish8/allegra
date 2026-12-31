"""Talks to one emulator or phone. ANDROID_SERIAL picks it (default emulator-5554), WALK_OUT is where files go (default build/walk)."""
import html, os, pathlib, re, shutil, subprocess, time
APP = 'com.peterish8.luvlyrics.next'; MAIN = APP + '/com.peterish8.luvlyrics.MainActivity'
SERIAL = os.environ.get('ANDROID_SERIAL', 'emulator-5554')
OUT = pathlib.Path(os.environ.get('WALK_OUT', pathlib.Path(__file__).resolve().parents[2] / 'build' / 'walk')); OUT.mkdir(parents=True, exist_ok=True)
SDK = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or ''
ADB = shutil.which('adb') or shutil.which('adb', path=os.path.join(SDK, 'platform-tools')) or 'adb'

def adb(*a): return subprocess.run([ADB, '-s', SERIAL, *a], capture_output=True).stdout
def shell(*a): return adb('shell', *a).decode('utf8', 'replace')

def nodes():
    """What is on screen: (text, spoken name, [left, top, right, bottom]). None when another app is in front, so nothing outside this app is touched."""
    x = ''
    for _ in range(4):
        x = adb('exec-out', 'uiautomator', 'dump', '/dev/tty').decode('utf8', 'replace')
        if '<hierarchy' in x: break
        time.sleep(.3)
    if f'package="{APP}"' not in x and 'permissioncontroller' not in x: return None
    get = lambda n, k: html.unescape(re.search(k + r'="([^"]*)"', n).group(1))
    return [(get(n, 'text'), get(n, 'content-desc'), list(map(int, re.findall(r'\d+', get(n, 'bounds'))))) for n in re.findall(r'<node [^>]*>', x)]

def find(name):
    """The middle of the thing called [name]. 'Play#1' is the second one, 'Calm~Drive' the first of these that is there. 'out' when another app is in front."""
    for one in name.split('~'):
        t, _, i = one.partition('#'); ns = nodes()
        if ns is None: return 'out'
        hit = [n for n in ns if t in n[:2]] or [n for n in ns if t.lower() in (n[0] + '|' + n[1]).lower()]
        if len(hit) > int(i or 0): b = hit[int(i or 0)][2]; return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    print('NOT FOUND', name); return None

def wheel(degrees, x=540, y=1937, r=235):
    """One finger around the click wheel. The defaults fit a 1080 x 2400 screen."""
    import math
    at = lambda a: f'{int(x + r * math.cos(math.radians(a)))} {int(y + r * math.sin(math.radians(a)))}'
    step = 9 if degrees > 0 else -9; end = -60 + degrees
    shell(';'.join([f'input motionevent DOWN {at(-60)}'] + [f'input motionevent MOVE {at(a)}' for a in range(-60, end, step)] + [f'input motionevent UP {at(end)}']))

def do(what):
    """One step. Returns when it happened, None if its target was not found, or 'out' if another app is in front."""
    k, _, v = what.partition(':'); at = time.time()
    if k in ('tap', 'hold'):
        p = find(v)
        if p is None or p == 'out': return p
        at = time.time(); x, y = map(str, p)
        shell('input', 'tap', x, y) if k == 'tap' else shell('input', 'swipe', x, y, x, y, '650')
    elif k == 'xy': shell('input', 'tap', *v.split(','))
    elif k == 'swipe': shell('input', 'swipe', *v.split(','))
    elif k == 'turn': wheel(int(v))
    elif k == 'text':
        for c in v: shell('input', 'text', '%s' if c == ' ' else c)
    elif k == 'del':
        for _ in range(int(v or 1)): shell('input', 'keyevent', '67')
    elif k == 'back': shell('input', 'keyevent', '4')
    elif k == 'home': shell('input', 'keyevent', '3')
    elif k == 'open': shell('am', 'start', '-n', MAIN)
    elif k == 'kill': shell('am', 'force-stop', APP)
    elif k == 'rot': shell('settings', 'put', 'system', 'accelerometer_rotation', '0'); shell('settings', 'put', 'system', 'user_rotation', v)
    elif k == 'wait': time.sleep(float(v))
    elif k == 'shot': (OUT / f'{v}.png').write_bytes(adb('exec-out', 'screencap', '-p'))
    elif k == 'list': print([a or b for a, b, _ in nodes() or [] if a or b])
    elif k == 'crash':
        died = re.findall(r'.*(?:FATAL EXCEPTION|ANR in ' + re.escape(APP) + r').*', adb('logcat', '-d', '-t', '3000').decode('utf8', 'replace')); print('crashes:', died[:6] or 'none')
    elif k != 'look': raise SystemExit('unknown step ' + what)
    return at
