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
  useEffect(() => { timesSV.value = timestamps; setActive(-1); }, [timestamps, timesSV]);
  useEffect(() => { delaySV.value = lyricsDelay; }, [lyricsDelay, delaySV]);
  useEffect(() => { liveSV.value = live; }, [live, liveSV]);
  useAnimatedReaction(
    () => (liveSV.value ? activeLineAt(timesSV.value, positionSV.value + delaySV.value) : -2),
    (next, prev) => {
      if (next !== -2 && next !== prev) runOnJS(setActive)(next);
    },
  );
  return active;
};
