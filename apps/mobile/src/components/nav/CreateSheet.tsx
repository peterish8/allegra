/** Create rises above the navigation; the mini player yields on the same motion clock. */
import Constants from 'expo-constants';
import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Modal, ScrollView, StyleSheet, View } from 'react-native';
import Animated, { cancelAnimation, ReduceMotion, useAnimatedReaction, useAnimatedStyle, useReducedMotion, useSharedValue, runOnJS, withDelay, withSequence, withTiming } from 'react-native-reanimated';
import { Control, IconButton, ListRow, Motion, Radius, Signal, Space, Surface, Tactile, Text } from '../../ui';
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
  const shown = useSharedValue(0);
  const [mounted, setMounted] = useState(open);
  const [contentHeight, setContentHeight] = useState<number>();
  const height = Math.min((contentHeight ?? maxHeight) + Control.target, maxHeight);
  const openRef = useRef(open);
  openRef.current = open;
  const finishClose = useCallback(() => { if (!openRef.current) setMounted(false); }, []);
  const cardMotion = useAnimatedStyle(() => ({ opacity: shown.value, transform: [{ translateY: reduce ? 0 : (1 - shown.value) * (maxHeight + bottom) }] }));
  const scrimMotion = useAnimatedStyle(() => ({ opacity: shown.value * SCRIM_OPACITY }));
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
  useEffect(() => {
    if (open) setMounted(true);
    // Keep the native modal mounted until the same clock has returned the card and scrim.
    shown.value = withTiming(open ? 1 : 0, { duration: reduce ? 0 : Motion.duration.base, easing: Motion.ease.standard }, finished => {
      if (finished && !open) runOnJS(finishClose)();
    });
    return () => cancelAnimation(shown);
  }, [open, shown, reduce, finishClose]);
  useEffect(() => () => { createSheetProgress.value = 0; }, []);
  // A native modal keeps the card out of the Android tab bar's drawing layer.
  return <Modal visible={open || mounted} transparent animationType="none" statusBarTranslucent navigationBarTranslucent onRequestClose={onClose}>
    <View style={StyleSheet.absoluteFill} collapsable={false}>
      <Tactile style={StyleSheet.absoluteFill} wrapperStyle={StyleSheet.absoluteFill} pressScale={1} onPress={onClose}
        accessibilityRole="button" accessibilityLabel="Close More menu">
        <Animated.View style={[StyleSheet.absoluteFill, styles.scrim, scrimMotion]} />
      </Tactile>
      <Animated.View style={[styles.card, { bottom, height }, cardMotion]} accessibilityViewIsModal>
        <View style={styles.heading}><Text variant="lead">More</Text><IconButton icon="close" label="Close More menu" variant="plain" onPress={onClose} /></View>
        <ScrollView onContentSizeChange={(_, measuredHeight) => { if (measuredHeight > 0) setContentHeight(measuredHeight); }} bounces={false} overScrollMode="never" showsVerticalScrollIndicator={false} contentContainerStyle={styles.rows}>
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
  card: {
    position: 'absolute', left: Space.sm, right: Space.sm, zIndex: 1,
    borderRadius: Radius.sheet, backgroundColor: Surface.raised, overflow: 'hidden',
  },
  heading: { minHeight: Control.target, paddingLeft: Space.md, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  rows: { paddingVertical: Space.sm },
  action: { minHeight: Space.xl * 2 + Space.md, paddingVertical: Space.sm },
});
