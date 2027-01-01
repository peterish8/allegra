"""python tour.py name "what|seconds to keep after it|caption" ...   Records one chapter (at most 170 s) and notes when each step happened, for cut.py."""
import json, statistics, struct, subprocess, sys, time
import phone
from phone import ADB, OUT, SERIAL, adb, do, shell

def stamps(file):
    """When each picture of a film was made, in nanoseconds on the phone's clock. Android's screenrecord writes this beside the picture (from Android 12)."""
    b = file.read_bytes() if file.exists() else b''; at = b.find(b'#VV1NSC0PET1ME2#')
    if at < 0: return []
    version, _, n = struct.unpack_from('<IqI', b, at + 16); return list(struct.unpack_from(f'<{n}q', b, at + 32)) if version == 2 and 0 < n < 60_000 else []
def smooth(at, touched):
    """How evenly pictures came in the 700 ms after each touch. Still pages make no pictures, so only moving moments count."""
    gaps = sorted(b - a for a, b in zip(at, at[1:]) if any(0 <= b - t <= 7e8 for t in touched) and b - a < 25e7)
    if len(gaps) < 20: return 'too few pictures to judge'
    ms = [g / 1e6 for g in gaps]; return f'{len(at)} pictures; while moving {1000 / statistics.mean(ms):.0f} a second, {statistics.median(ms):.0f} ms apart (p95 {ms[int(len(ms) * .95)]:.0f}, worst {ms[-1]:.0f})'

def tour(name, steps):
    steps = [(s.split('|') + ['', ''])[:3] for s in steps]; marks = []; missed = []; lost = False; phone.touches.clear()
    if ('film', '', '') in [tuple(s) for s in steps]:
        i = steps.index(['film', '', '']); print(f'getting ready for {name}, {i} steps', flush=True)
        for what, keep, _ in steps[:i]:
            if do(what) is None: missed.append('before the film: ' + what)
            time.sleep(float(keep or .4))
        steps = steps[i + 1:]; phone.touches.clear()
    rec = subprocess.Popen([ADB, '-s', SERIAL, 'shell', 'screenrecord', '--bit-rate', '12000000', '--time-limit', '178', '/sdcard/walk.mp4']); t0 = time.time(); began = phone.now(); time.sleep(1.2)
    for what, keep, cap in steps:
        if lost and what.startswith('back'): lost = False; continue  # nothing opened, so there is nothing to go back from
        if time.time() - t0 > 168: print('TIME UP at', what); missed.append('time up: ' + what); break
        print(f'  {time.time() - t0:5.1f} {what}', flush=True); at = do(what)
        if at == 'out': print('Another app is in front at', what); missed.append(what); break
        lost = at is None
        if lost: missed.append(what); continue
        time.sleep(float(keep or 1.2)); marks.append((at, phone.now(), cap))
    shell('pkill', '-2', 'screenrecord')
    try: rec.wait(20)
    except subprocess.TimeoutExpired: rec.kill()
    time.sleep(.5); raw = OUT / f'{name}.raw.mp4'; adb('pull', '/sdcard/walk.mp4', str(raw)); shell('rm', '/sdcard/walk.mp4')
    at = stamps(raw); zero = at[0] if at else began + 1e8; sec = lambda n: round((n - zero) / 1e9, 3)
    (OUT / f'{name}.json').write_text(json.dumps({'width': phone.unit() * 1080, 'marks': [(sec(a), sec(b), c) for a, b, c in marks], 'touches': [(sec(t), p) for t, p in phone.touches]}))
    dead = phone.died(); print(f'{name}: {len(marks)} of {len(steps)} steps, {time.time() - t0:.0f} s.', smooth(at, [t for t, _ in phone.touches]) if at else 'the film has no clock'); print(f'{name} missed:', missed or 'none'); print(f'{name} crashes:', dead or 'none')
    return 1 if missed or dead else 0
if __name__ == '__main__': sys.exit(tour(sys.argv[1], sys.argv[2:]))
