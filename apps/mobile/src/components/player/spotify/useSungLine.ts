/**
 * The index of the line being sung, from the shared playback position and the listener's lyrics timing. Worked
 * out on the UI thread; React hears about it only when the line changes. -1 before the first line, and it stays
 * where it was while `live` is false (nothing on screen, nothing to follow).
 */
import { useEffect, useState } from 'react';
import { runOnJS, useAnimatedReaction, useSharedValue } from 'react-native-reanimated';
import { positionSV } from '../../../playback/positionBus';
import { useSettingsStore } from '../../../store/settingsStore';
import { activeLineAt } from './lyricLines';

export const useSungLine = (timestamps: number[], live: boolean): number => {
  const lyricsDelay = useSettingsStore(s => s.lyricsDelay);
  const [active, setActive] = useState(-1);
  const timesSV = useSharedValue<number[]>(timestamps);
  const delaySV = useSharedValue(lyricsDelay);
  const liveSV = useSharedValue(live);
  // The last index sent to React. Reset with `active` when the lines change, so the same index for the new lines
  // (a transliteration toggled mid-line) is sent again instead of leaving the line blank until the next one.
  const sentSV = useSharedValue(-1);
  useEffect(() => { sentSV.value = -1; timesSV.value = timestamps; setActive(-1); }, [timestamps, timesSV, sentSV]);
  useEffect(() => { delaySV.value = lyricsDelay; }, [lyricsDelay, delaySV]);
  useEffect(() => { liveSV.value = live; }, [live, liveSV]);
  useAnimatedReaction(
    () => (liveSV.value ? activeLineAt(timesSV.value, positionSV.value + delaySV.value) : -2),
    next => {
      if (next === -2 || next === sentSV.value) return;
      sentSV.value = next;
      runOnJS(setActive)(next);
    },
  );
  return active;
};
