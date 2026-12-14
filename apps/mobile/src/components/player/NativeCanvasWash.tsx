/**
 * The wash under Now Playing's controls while the animated canvas plays, in the video's own colours
 * (android/.../views/NativeCanvasWashView.kt). It reads them off the canvas's video surface a few times a second,
 * found by the native ID `CANVAS_VIDEO_NATIVE_ID`; there is no second decoder. Without the view (iOS, builds without
 * it) the still room of `AppleBackdrop` stays, as before.
 *
 * It is also the canvas layer's light probe: given `watchKey` (the clip that has just drawn its first frame), it
 * reads the same surface, playing or not, and calls `onLit` with that key once the picture has light in it. Now
 * Playing holds the canvas's dissolve until then, so the cover never fades through a black frame into the video.
 */
import React from 'react';
import { Platform, type StyleProp, type ViewStyle } from 'react-native';
import { requireNativeView } from 'expo';

/** The canvas layer's wrapper carries this `nativeID`; the wash finds its video surface by it. */
export const CANVAS_VIDEO_NATIVE_ID = 'canvas-video-layer';

type LitEvent = { nativeEvent: { key: string } };

interface NativeCanvasWashViewProps {
  targetId: string;
  active: boolean;
  watchKey: string;
  onLit?: (event: LitEvent) => void;
  style?: StyleProp<ViewStyle>;
}

const loadView = (): React.ComponentType<NativeCanvasWashViewProps> | null => {
  if (Platform.OS !== 'android') return null;
  try {
    return requireNativeView<NativeCanvasWashViewProps>('NativeCanvasWash');
  } catch {
    return null;
  }
};

const NativeView = loadView();

export const nativeCanvasWashAvailable = (): boolean => NativeView !== null;

interface NativeCanvasWashProps {
  /** The canvas is on screen and the song plays: only then is the video read. */
  active: boolean;
  /** The clip to watch for light in, or null for none. */
  watchKey?: string | null;
  /** Called with the watched key once its picture has light in it. */
  onLit?: (key: string) => void;
  style: StyleProp<ViewStyle>;
}

const NativeCanvasWash: React.FC<NativeCanvasWashProps> = ({ active, watchKey, onLit, style }) => {
  if (!NativeView) return null;
  return (
    <NativeView
      targetId={CANVAS_VIDEO_NATIVE_ID}
      active={active}
      watchKey={watchKey ?? ''}
      onLit={onLit ? e => onLit(e.nativeEvent.key) : undefined}
      style={style}
    />
  );
};

export default React.memo(NativeCanvasWash);
