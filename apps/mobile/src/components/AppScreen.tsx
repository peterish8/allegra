import { SafeAreaView } from 'react-native-safe-area-context';
import React from 'react';
import { type ViewProps } from 'react-native';
import { Screen } from '../ui/Screen';
import { usePlayerStore } from '../store/playerStore';
import { useSettingsStore } from '../store/settingsStore';

/** Application binding kept outside the stateless UI library. */
export const AppScreen: React.FC<ViewProps & { staticGlow?: boolean }> = props => {
  const coverUri = usePlayerStore(s => s.currentSong?.coverImageUri ?? s.currentSong?.coverRemoteUri);
  const glow = useSettingsStore(s => s.headerGlow);
  return <Screen {...props} coverUri={glow ? coverUri : undefined} />;
};

/** Safe-area binding for utility screens; content stays transparent above the shared glow. */
export const AppSafeArea: React.FC<React.ComponentProps<typeof SafeAreaView>> = ({ children, style, ...props }) => (
  <AppScreen><SafeAreaView {...props} style={[style, { flex: 1, backgroundColor: 'transparent' }]}>{children}</SafeAreaView></AppScreen>
);
