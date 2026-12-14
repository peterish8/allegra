/**
 * Up next's small Familiar / Discover menu (1.74.0, owner: the pill row was "too big", but "if clicked it removes all
 * unheard songs and keeps the queue filled with known songs, and vice versa"). It hangs under the header's [≡] button,
 * an opaque card over a dark shade; a tap outside or Android Back closes it (Back closes the menu first, not Up next).
 * The rebuild itself is queueMix.ts.
 */
import React, { useEffect } from 'react';
import { BackHandler, StyleSheet, View } from 'react-native';
import { Glass, Radius, Space, Surface } from '../../constants/allegraTheme';
import { SheetOption, Tactile } from '../../ui';
import { QueueMix } from './queueMix';

interface QueueMixMenuProps {
  open: boolean;
  /** The card's top, in the panel's frame. */
  top: number;
  onPick: (mode: QueueMix) => void;
  onClose: () => void;
}

export const QueueMixMenu: React.FC<QueueMixMenuProps> = ({ open, top, onPick, onClose }) => {
  // Registered after the player's own Back handler, so it runs first while the menu is open.
  useEffect(() => {
    if (!open) return undefined;
    const sub = BackHandler.addEventListener('hardwareBackPress', () => { onClose(); return true; });
    return () => sub.remove();
  }, [open, onClose]);
  if (!open) return null;
  return (
    <View style={StyleSheet.absoluteFill}>
      {/* The touch target itself must fill the panel too (wrapperStyle), not only the shade drawn inside it. */}
      <Tactile
        wrapperStyle={StyleSheet.absoluteFill}
        style={[StyleSheet.absoluteFill, styles.shade]}
        pressScale={1}
        onPress={onClose}
        accessibilityRole="button"
        accessibilityLabel="Close menu"
      >
        {null}
      </Tactile>
      <View style={[styles.card, { top }]} accessibilityViewIsModal>
        <SheetOption icon="heart-outline" label="Familiar" hint="Only songs you've heard" onPress={() => onPick('familiar')} />
        <SheetOption icon="compass-outline" label="Discover" hint="Only songs you haven't heard" onPress={() => onPick('discover')} />
      </View>
    </View>
  );
};

const styles = StyleSheet.create({
  shade: { backgroundColor: Glass.scrim },
  card: {
    position: 'absolute',
    right: Space.md,
    width: 260,
    paddingVertical: Space.xxs,
    borderRadius: Radius.sheet,
    backgroundColor: Surface.raised,
    overflow: 'hidden',
  },
});
