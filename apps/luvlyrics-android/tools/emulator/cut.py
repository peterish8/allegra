"""python cut.py out.mp4 stream player ...   Joins the kept moments at real speed, with a calm caption on top and a soft dot where the finger was. Needs ffmpeg. CAPTION_FONT can name a font file."""
import json, os, pathlib, re, subprocess, sys
from phone import OUT
font = os.environ.get('CAPTION_FONT', str(pathlib.Path(__file__).resolve().parents[2] / 'app/src/main/res/font/geist_semibold.ttf')).replace('\\', '/').replace(':', '\\:')
clean = lambda c: c.replace("'", '’').replace(':', '\\:').replace(',', '\\,').replace('%', ' percent'); parts = []; run = lambda *a: subprocess.run(['ffmpeg', '-v', 'error', '-y', *a], check=True)
script = '-/filter_complex' if int((re.search(rb'version n?(\d+)', subprocess.run(['ffmpeg', '-version'], capture_output=True).stdout) or [0, 6])[1]) >= 7 else '-filter_complex_script'
dot = OUT / 'dot.png'; run('-f', 'lavfi', '-i', "color=white:s=72x72,format=rgba,geq=r=255:g=255:b=255:a='255*(.34*lt(hypot(X-36,Y-36),30)+.4*between(hypot(X-36,Y-36),28,31))'", '-frames:v', '1', str(dot))

def follow(path, k, a, axis):
    """Where the finger was at the time t, as ffmpeg can work it out: straight lines between at most 24 places."""
    path = path[::max(1, len(path) // 24)] + [path[-1]]; out = f'{path[-1][axis] * k:.0f}'
    for p, q in reversed(list(zip(path, path[1:]))):
        s, e = a + p[2] / 1000, a + q[2] / 1000
        if e > s: out = f'if(lt(t,{e:.3f}),{p[axis] * k:.0f}+({(q[axis] - p[axis]) * k:.0f})*clip((t-{s:.3f})/{e - s:.3f},0,1),{out})'
    return out + '-36'
for n in sys.argv[2:]:
    if not (OUT / f'{n}.json').exists(): print('no chapter', n); continue
    d = json.loads((OUT / f'{n}.json').read_text()); seg = []; cap = ''; k = 720 / d['width']
    for a, b, c in d['marks']:
        a = max(a - .25, 0); cap = c  # a caption stays four seconds or until the next one
        if seg and a <= seg[-1][1] + .15: seg[-1][1] = max(b, seg[-1][1]); seg[-1][2].append((a + .25, cap))
        else: seg.append([a, b, [(a, cap)]])
    if not seg: print('nothing kept in', n); continue
    dots = [(t, p) for t, p in d['touches'] if t > 0]; graph = '[0:v]fps=60,scale=720:1600:force_original_aspect_ratio=decrease,pad=720:1600:(ow-iw)/2:(oh-ih)/2:color=black[f0]'
    if dots: graph += f';[1:v]format=rgba,split={len(dots)}' + ''.join(f'[d{i}]' for i in range(len(dots)))
    for i, (t, p) in enumerate(dots): graph += f";[f{i}][d{i}]overlay=x='{follow(p, k, t, 0)}':y='{follow(p, k, t, 1)}':enable='between(t,{t - .05:.3f},{t + max(p[-1][2] / 1000, .12) + .1:.3f})'[f{i + 1}]"
    graph += f';[f{len(dots)}]split={len(seg)}' + ''.join(f'[c{i}]' for i in range(len(seg)))
    for i, (a, b, caps) in enumerate(seg):
        caps = [x for x in caps if x[1]]
        words = ''.join(f",drawtext=fontfile='{font}':text='{clean(c)}':fontsize=30:fontcolor=white:x=(w-tw)/2:y=26:enable='gte(t,{max(at - a, 0):.2f})*lt(t,{min(caps[j + 1][0] - a if j + 1 < len(caps) else 999, at - a + 4):.2f})'" for j, (at, c) in enumerate(caps) if c)
        graph += f';[c{i}]trim={a:.3f}:{b:.3f},setpts=PTS-STARTPTS,pad=720:1680:0:80:color=black{words}[s{i}]'
    file = OUT / f'{n}.txt'; file.write_text(graph + ';' + ''.join(f'[s{i}]' for i in range(len(seg))) + f'concat=n={len(seg)}:v=1[v]', encoding='utf-8'); part = OUT / f'{n}.cut.mp4'
    try: run('-i', str(OUT / f'{n}.raw.mp4'), '-i', str(dot), script, str(file), '-map', '[v]', '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '21', '-pix_fmt', 'yuv420p', str(part)); parts.append(part)
    except subprocess.CalledProcessError: print('could not cut', n)
(OUT / 'list.txt').write_text(''.join(f"file '{p.as_posix()}'\n" for p in parts))
run('-f', 'concat', '-safe', '0', '-i', str(OUT / 'list.txt'), '-c', 'copy', '-movflags', '+faststart', sys.argv[1]); print('joined', len(parts), 'chapters into', sys.argv[1])
