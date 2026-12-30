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

No emulator on this computer? Put the label `walk` (invented songs) or `walk-live` (the real catalogue, as a guest) on the pull request. GitHub then
builds the app, records every chapter on its own emulator and keeps the pictures and films as artifacts (`luvlyrics-android-walk.yml`).
For pictures without any emulator.
