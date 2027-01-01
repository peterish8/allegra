# Walk the app on an emulator

Needs Python 3, adb and, for films, ffmpeg 7 or newer. Set `ANDROID_SERIAL` (default `emulator-5554`). Results go to `build/walk` or `WALK_OUT`.

```bash
# from apps/luvlyrics-android, with an emulator running (1080 x 2400, Android 13 or newer for the burning edge)
ffmpeg -f lavfi -i "gradients=s=720x960:d=6:speed=0.03" -an -pix_fmt yuv420p build/canvas.mp4    # any short silent clip works as a moving cover
MOCK_CANVAS=$PWD/build/canvas.mp4 node tools/mock-api.mjs &
./gradlew :app:assembleRelease -Pquick -PapiUrl=http://10.0.2.2:9099
adb install -r app/build/outputs/apk/release/app-release.apk
bash tools/emulator/eye/build.sh build/eye.apk && adb install -r build/eye.apk && adb shell am instrument -w walk.eye/.Eye &   # looks and touches at once instead of waiting for stillness

cd tools/emulator
python drive.py open: wait:1 list: "tap:Search" shot:search crash:
bash sheet.sh search-sheet.jpg search
python walks.py --names
python walks.py c1 && python cut.py c1.mp4 c1
```

- `drive.py` runs steps. The steps are listed in `phone.py`: tap, hold, xy, swipe, turn (click wheel), text, del, back, home, open, kill, rot, wait, shot, list, crash.
- `tour.py` records one chapter with captions. `walks.py` holds the chapters of the whole app. `cut.py` joins them at real speed.
- A step whose target is missing prints NOT FOUND and the run ends with an error. That is a finding, not noise.
- Places given as numbers are for a screen 1080 wide and are scaled to the one that is there. The dot in the film is where the finger was.
- Nothing is tapped while another app is in front.
- Clear the app first (`adb shell pm clear com.peterish8.luvlyrics.next`) only on an emulator you started.

No emulator on this computer? Put a label on the pull request and GitHub does it on its own emulator. The results are artifacts of the run.

| Label | What it does |
|---|---|
| `walk` | Films every chapter of `walks.py` with invented songs, joins `film.mp4` and one sheet of all pages (`pages.jpg`) |
| `walk-live` | The same with the real catalogue, as a guest. Real covers, so it is kept for one day |
| `walk-press` | `crawl.py`: presses every button on every page once and lists what each did |
| `walk-try` | One chapter on several kinds of emulator |
| `bench`, `bench-full` | `bench.py`: starts, frames, time to sound, search. `bench-full` compares with the shrunk release |
| `bench-rough` | `rough.py`: killed, turned, hammered, cut off, and 3 x 2000 random events |

GitHub's emulator has no graphics card: it draws about 14 pictures a second. Its films show that things work, not how smooth they are.
For smooth films use `tools/reel.sh`: the same chapters, drawn picture by picture on this computer. They show movement and say nothing about speed.
For single pictures use `tools/booth.sh`.
