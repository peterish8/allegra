"""python cut.py out.mp4 c1 c5 ...   Joins the kept moments at real speed with a calm caption on top. Needs ffmpeg 7 or newer. CAPTION_FONT can name a font file."""
import json, os, pathlib, subprocess, sys
from phone import OUT
font = os.environ.get('CAPTION_FONT', str(pathlib.Path(__file__).resolve().parents[2] / 'app/src/main/res/font/geist_semibold.ttf')).replace('\\', '/').replace(':', '\\:')
clean = lambda c: c.replace("'", '’').replace(':', '\\:').replace(',', '\\,'); parts = []
for n in sys.argv[2:]:
    d = json.loads((OUT / f'{n}.json').read_text()); seg = []; cap = ''
    for a, b, c in d['marks']:
        a = max(a - d['offset'] - .25, 0); b -= d['offset']; cap = c or cap
        if seg and a <= seg[-1][1] + .15: seg[-1][1] = max(b, seg[-1][1]); seg[-1][2].append((a + .25, cap))
        else: seg.append([a, b, [(a, cap)]])
    lines = []
    for i, (a, b, caps) in enumerate(seg):
        words = ''.join(f",drawtext=fontfile='{font}':text='{clean(c)}':fontsize=30:fontcolor=white:x=(w-tw)/2:y=26:enable='gte(t,{max(at - a, 0):.2f})*lt(t,{caps[j + 1][0] - a if j + 1 < len(caps) else 999:.2f})'" for j, (at, c) in enumerate(caps) if c)
        # Pictures sit inside a fixed frame, so a phone turned sideways fits too.
        lines.append(f'[0:v]trim={a:.3f}:{b:.3f},setpts=PTS-STARTPTS,fps=60,scale=720:1600:force_original_aspect_ratio=decrease,pad=720:1680:(ow-iw)/2:80+(1600-ih)/2:color=black{words}[s{i}]')
    graph = OUT / f'{n}.txt'; graph.write_text(';'.join(lines) + ';' + ''.join(f'[s{i}]' for i in range(len(seg))) + f'concat=n={len(seg)}:v=1[v]', encoding='utf-8'); part = OUT / f'{n}.cut.mp4'; parts.append(part)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', str(OUT / f'{n}.raw.mp4'), '-/filter_complex', str(graph), '-map', '[v]', '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '23', '-pix_fmt', 'yuv420p', str(part)], check=True)
(OUT / 'list.txt').write_text(''.join(f"file '{p.as_posix()}'\n" for p in parts))
subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'concat', '-safe', '0', '-i', str(OUT / 'list.txt'), '-c', 'copy', '-movflags', '+faststart', sys.argv[1]], check=True)
