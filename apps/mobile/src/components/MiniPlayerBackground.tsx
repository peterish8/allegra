/**
 * The mini player's background, as chosen in Settings → Player → Mini-player appearance (1.74.0):
 * Animated Glow (default) is the existing MiniPlayerGlow, drawn exactly as before and only clipped to the floating
 * card; Solid is MiniPlayerSolid, one opaque cover colour. Only the background changes, so switching never touches
 * playback. In Solid mode the glow is not mounted at all, so none of its work runs.
 *
 * The player sheet draws the same background while it lands on the card, so the close ends on one surface.
 */
import React from 'react';
import { useSettingsStore } from '../store/settingsStore';
import { MiniPlayerGlow } from './MiniPlayerGlow';
import { MiniPlayerSolid } from './MiniPlayerSolid';

export const MiniPlayerBackground: React.FC<{ uri?: string; active: boolean }> = ({ uri, active }) => {
  const appearance = useSettingsStore(s => s.miniPlayerAppearance);
  return appearance === 'solid' ? <MiniPlayerSolid uri={uri} /> : <MiniPlayerGlow uri={uri} active={active} />;
};
