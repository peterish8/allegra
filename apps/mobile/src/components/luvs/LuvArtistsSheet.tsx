/**
 * The Luvs info sheet (1.76.0, owner): the screen shows only the song's name, and the (i) beside it opens this
 * list of everyone credited on the song, in credit order, each with their photo and name. A row opens the
 * artist's page. Photos come from a YouTube Music artist search, kept for the session once found (a miss is tried again).
 */
import type { BottomTabNavigationProp } from '@react-navigation/bottom-tabs';
import { useNavigation } from '@react-navigation/native';
import React, { useEffect, useMemo, useState } from 'react';
import { StyleSheet, View } from 'react-native';
import { YTMusicClient } from '../../services/ytmusic/YTMusicClient';
import type { TabParamList } from '../../types/navigation';
import { ListRow, Sheet, SheetScrollView, Space, Text } from '../../ui';
import { luvArtistNames, pickArtistRow } from './luvArtists';

interface ArtistFace { name: string; browseId?: string; photo?: string }

/** Found faces, kept for the session so opening the sheet again is instant. */
const faces = new Map<string, Promise<ArtistFace>>();

const faceOf = (name: string): Promise<ArtistFace> => {
  const key = name.toLowerCase();
  const known = faces.get(key);
  if (known) return known;
  const found = YTMusicClient.searchPage(name, 'artists')
    .then(page => {
      const rows = page?.items.filter(item => item.kind === 'artist') ?? [];
      const row = pickArtistRow(name, rows);
      // Don't cache a missing or offline result; the next open can retry.
      if (!row) faces.delete(key);
      return { name, browseId: row?.browseId, photo: row?.thumbnail };
    })
    .catch((): ArtistFace => {
      faces.delete(key);
      return { name };
    });
  faces.set(key, found);
  return found;
};

interface Props {
  visible: boolean;
  /** The song's credit line, as the card has it. */
  credit: string | undefined;
  title: string;
  onClose: () => void;
}

export function LuvArtistsSheet({ visible, credit, title, onClose }: Props): React.ReactElement {
  const navigation = useNavigation<BottomTabNavigationProp<TabParamList>>();
  const names = useMemo(() => luvArtistNames(credit), [credit]);
  const [found, setFound] = useState<Record<string, ArtistFace>>({});

  useEffect(() => {
    if (!visible) return undefined;
    let live = true;
    for (const name of names) {
      faceOf(name).then(face => {
        if (live) setFound(prev => ({ ...prev, [name]: face }));
      }).catch(() => undefined);
    }
    return () => { live = false; };
  }, [visible, names]);

  const open = (face: ArtistFace) => {
    onClose();
    navigation.navigate('Browse', { screen: 'Artist', params: { name: face.name, browseId: face.browseId } });
  };

  return (
    <Sheet visible={visible} onClose={onClose} title={names.length === 1 ? 'Artist' : 'Artists'}>
      <Text variant="secondary" tone="secondary" numberOfLines={1} style={styles.song}>{title}</Text>
      <SheetScrollView>
        {names.length === 0 ? (
          <View style={styles.empty}><Text tone="secondary">No artist is named on this song.</Text></View>
        ) : names.map(name => {
          const face = found[name] ?? { name };
          return (
            <ListRow
              key={name}
              title={name}
              artwork={{ uri: face.photo, title: name, round: true }}
              chevron
              onPress={() => open(face)}
              accessibilityLabel={`Open ${name}`}
            />
          );
        })}
      </SheetScrollView>
    </Sheet>
  );
}

const styles = StyleSheet.create({
  song: { paddingHorizontal: Space.md, paddingBottom: Space.xs },
  empty: { padding: Space.md },
});
