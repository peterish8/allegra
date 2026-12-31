"""python tour.py name "what|seconds to keep after it|caption" ...   Records one chapter (at most 170 s) and notes when each step happened, for cut.py."""
import json, subprocess, sys, time
from phone import ADB, OUT, SERIAL, adb, do, shell
name = sys.argv[1]; steps = [(s.split('|') + ['', ''])[:3] for s in sys.argv[2:]]; marks = []; missed = []; lost = False
shell('settings', 'put', 'system', 'show_touches', '1')
rec = subprocess.Popen([ADB, '-s', SERIAL, 'shell', 'screenrecord', '--bit-rate', '16000000', '--time-limit', '175', '/sdcard/walk.mp4']); t0 = time.time(); time.sleep(1.2)
for what, keep, cap in steps:
    if lost and what.startswith('back'): lost = False; continue  # nothing opened, so there is nothing to go back from
    if time.time() - t0 > 166: print('TIME UP at', what); missed.append(what); break
    at = do(what)
    if at == 'out': print('Another app is in front at', what); missed.append(what); break
    lost = at is None
    if lost: missed.append(what); continue
    done = time.time(); k = float(keep or 1.2); time.sleep(k); marks.append((at - t0, done - t0 + k, cap))
shell('pkill', '-2', 'screenrecord'); rec.wait(20); time.sleep(.5)
adb('pull', '/sdcard/walk.mp4', str(OUT / f'{name}.raw.mp4')); shell('rm', '/sdcard/walk.mp4'); shell('settings', 'put', 'system', 'show_touches', '0')
(OUT / f'{name}.json').write_text(json.dumps({'offset': .1, 'marks': marks})); print(name, len(marks), 'steps kept, missed:', missed or 'none'); sys.exit(1 if missed else 0)
