/** Create rises above the navigation; the mini player yields on the same motion clock. */
import Constants from 'expo-constants';
import React, { useEffect, useState } from 'react';
import { Modal, ScrollView, StyleSheet, View } from 'react-native';
import Animated, { cancelAnimation, ReduceMotion, useAnimatedReaction, useAnimatedStyle, useReducedMotion, useSharedValue, withDelay, withSequence, runOnJS, withTiming } from 'react-native-reanimated';
import { IconButton, ListRow, Motion, Radius, Signal, Space, Surface, Tactile, Text } from '../../ui';
import { createSheetProgress } from '../../navigation/sheetProgress';
import { CREATE_ITEMS, showWorldCupLaunch, type CreateAction } from '../../navigation/createMenu';

/** How far the page dims under the sheet. The mini player fades away before the card reaches it. */
export const CREATE_SCRIM_OPACITY = 0.62;
const SCRIM_OPACITY = CREATE_SCRIM_OPACITY;
const LAUNCH_GLOW_MS = 3_000;
const LAUNCH_TAG_MS = 10_000;

/**
 * `bottom` and `maxHeight` come from `createSheetFrame`: the card rests above the navigation bar while the mini player is hidden.
 * Rows scroll when larger system text needs more room.
 */
export const CreateSheet: React.FC<{ open: boolean; bottom: number; maxHeight: number; onClose: () => void; onPick: (action: CreateAction) => void }> = ({ open, bottom, maxHeight, onClose, onPick }) => {
  const reduce = useReducedMotion();
  const shown = useSharedValue(open ? 1 : 0);
  const [mounted, setMounted] = useState(open);
  const glow = useSharedValue(0);
  const tag = useSharedValue(0);
  const promote = showWorldCupLaunch(Constants.expoConfig?.version);
  const titleGlow = useAnimatedStyle(() => ({ opacity: glow.value }));
  const newTag = useAnimatedStyle(() => ({ opacity: tag.value }));
  useEffect(() => {
    if (!open || !promote) return;
    tag.value = 1;
    const fade = reduce ? 0 : Motion.duration.fast;
    tag.value = withDelay(LAUNCH_TAG_MS - fade, withTiming(0, { duration: fade }), ReduceMotion.Never);
    if (!reduce) glow.value = withSequence(
      withTiming(0.45, { duration: Motion.duration.slow }),
      withTiming(0, { duration: LAUNCH_GLOW_MS - Motion.duration.slow })
    );
    return () => {
      cancelAnimation(glow);
      cancelAnimation(tag);
      glow.value = 0;
      tag.value = 0;
    };
  }, [glow, tag, open, promote, reduce]);
  useAnimatedReaction(() => shown.value, p => { createSheetProgress.value = Math.min(1, Math.max(0, p)); });
  const scrim = useAnimatedStyle(() => ({ opacity: shown.value * SCRIM_OPACITY }));
  const cardMotion = useAnimatedStyle(() => ({
    opacity: shown.value,
    transform: [{ translateY: reduce ? 0 : (1 - shown.value) * Space.xxl }],
  }));
  useEffect(() => {
    if (open) setMounted(true);
    shown.value = withTiming(open ? 1 : 0, {
      duration: reduce ? Motion.duration.fast : Motion.duration.base,
      easing: Motion.ease.standard,
    }, finished => {
      if (finished && !open) runOnJS(setMounted)(false);
    });
  }, [open, shown, reduce]);
  useEffect(() => () => { createSheetProgress.value = 0; }, []);
  // Keep the native modal mounted through the exit animation and dim the entire window.
  return <Modal visible={mounted || open} transparent animationType="none" statusBarTranslucent navigationBarTranslucent onRequestClose={onClose}>
    <View style={StyleSheet.absoluteFill} collapsable={false}>
      <Tactile style={StyleSheet.absoluteFill} wrapperStyle={StyleSheet.absoluteFill} pressScale={1} onPress={onClose}
        accessibilityRole="button" accessibilityLabel="Close More">
        <Animated.View style={[StyleSheet.absoluteFill, styles.scrim, scrim]} />
      </Tactile>
      <Animated.View style={[styles.card, { bottom, maxHeight }, cardMotion]} accessibilityViewIsModal>
        <View style={styles.heading}><Text variant="lead">More</Text><IconButton icon="close" label="Close More menu" variant="plain" onPress={onClose} /></View>
        <ScrollView style={styles.scroll} bounces={false} overScrollMode="never" showsVerticalScrollIndicator={false} contentContainerStyle={styles.rows}>
          {CREATE_ITEMS.map(item => (
            <ListRow key={item.id} title={item.title} subtitle={item.subtitle} subtitleLines={3} icon={item.icon}
              onPress={() => onPick(item.id)} style={styles.action}
              {...(open && promote && item.id === 'world-cup' ? {
                titleOverlay: <Animated.View pointerEvents="none" accessible={false} importantForAccessibility="no-hide-descendants"
                  style={[styles.launchGlow, titleGlow]}><Text variant="row" numberOfLines={1} style={styles.glowText}>{item.title}</Text></Animated.View>,
                trailing: <Animated.View pointerEvents="none" accessible={false} importantForAccessibility="no-hide-descendants" style={newTag}>
                  <Text variant="caption" tone="secondary">New</Text>
                </Animated.View>
              } : {})} />
          ))}
        </ScrollView>
      </Animated.View>
    </View>
  </Modal>;
};

const styles = StyleSheet.create({
  launchGlow: { position: 'absolute', left: 0, right: 0, top: 0 },
  glowText: { textShadowColor: Signal.ink, textShadowRadius: Space.sm },
  scrim: { backgroundColor: Surface.scrim },
  heading: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingLeft: Space.md },
  scroll: { flexGrow: 0, flexShrink: 1 },
  card: {
    position: 'absolute', left: 0, right: 0, zIndex: 1,
    borderTopLeftRadius: Radius.sheet, borderTopRightRadius: Radius.sheet, backgroundColor: Surface.raised, overflow: 'hidden',
  },
  rows: { paddingVertical: Space.sm },
  action: { minHeight: Space.xl * 2 + Space.md, paddingVertical: Space.sm },
});
