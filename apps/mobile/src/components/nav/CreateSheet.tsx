/** Create rises above the navigation; the mini player yields on the same motion clock. */
import Constants from 'expo-constants';
import React, { useEffect, useState } from 'react';
import { BackHandler, ScrollView, StyleSheet, View } from 'react-native';
import Animated, { cancelAnimation, ReduceMotion, useAnimatedReaction, useAnimatedStyle, useReducedMotion, useSharedValue, withDelay, withSequence, withSpring, withTiming } from 'react-native-reanimated';
import { ListRow, Motion, Radius, Signal, Space, Surface, Tactile, Text } from '../../ui';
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
  const [contentHeight, setContentHeight] = useState<number>();
  const height = Math.min(contentHeight ?? maxHeight, maxHeight);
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
    shown.value = reduce
      ? withTiming(open ? 1 : 0, { duration: Motion.duration.fast })
      : withSpring(open ? 1 : 0, Motion.spring.player);
  }, [open, shown, reduce]);
  useEffect(() => () => { createSheetProgress.value = 0; }, []);
  useEffect(() => {
    if (!open) return undefined;
    const sub = BackHandler.addEventListener('hardwareBackPress', () => { onClose(); return true; });
    return () => sub.remove();
  }, [open, onClose]);
  const scrim = useAnimatedStyle(() => ({ opacity: SCRIM_OPACITY * shown.value }));
  const card = useAnimatedStyle(() => ({
    opacity: shown.value,
    transform: [{ translateY: reduce ? 0 : (1 - shown.value) * Math.max(Space.xl, height + Space.sm) }, { scale: reduce ? 1 : 0.96 + 0.04 * shown.value }] as const,
  }));
  return <View style={StyleSheet.absoluteFill} pointerEvents={open ? "box-none" : "none"} accessibilityElementsHidden={!open} importantForAccessibility={open ? "auto" : "no-hide-descendants"}>
    {/* The dimmed page closes the sheet on a tap; TalkBack closes it with Back or the Create tab. */}
    <Tactile style={StyleSheet.absoluteFill} wrapperStyle={StyleSheet.absoluteFill} pressScale={1} onPress={onClose} accessible={false} importantForAccessibility="no" accessibilityElementsHidden>
      <Animated.View style={[StyleSheet.absoluteFill, styles.scrim, scrim]} />
    </Tactile>
    <Animated.View style={[styles.card, { bottom, height }, card]} accessibilityViewIsModal={open} accessibilityLabel="Create">
      <ScrollView onContentSizeChange={(_, measuredHeight) => setContentHeight(measuredHeight)} bounces={false} overScrollMode="never" showsVerticalScrollIndicator={false} contentContainerStyle={styles.rows}>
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
  </View>;
};

const styles = StyleSheet.create({
  launchGlow: { position: 'absolute', left: 0, right: 0, top: 0 },
  glowText: { textShadowColor: Signal.ink, textShadowRadius: Space.sm },
  scrim: { backgroundColor: Surface.scrim },
  card: {
    position: 'absolute', left: 0, right: 0,
    borderTopLeftRadius: Radius.sheet, borderTopRightRadius: Radius.sheet, backgroundColor: Surface.raised, overflow: 'hidden',
  },
  rows: { paddingVertical: Space.sm },
  action: { minHeight: Space.xl * 2 + Space.md, paddingVertical: Space.sm },
});
