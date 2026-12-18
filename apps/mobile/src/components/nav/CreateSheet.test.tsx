/* eslint-disable react-hooks/rules-of-hooks -- Presentation is inspected with a deterministic hook adapter. */
import React from 'react';
jest.mock('expo-constants', () => ({ __esModule: true, default: { expoConfig: { version: '1.82.0' } } }));
jest.mock('react', () => ({ ...jest.requireActual('react'), useEffect: jest.fn(), useState: jest.fn(), useCallback: (fn: unknown) => fn, useRef: (value: unknown) => ({ current: value }) }));
jest.mock('react-native', () => ({ Modal: 'Modal', ScrollView: 'ScrollView', View: 'View', StyleSheet: { absoluteFill: {}, create: (styles: unknown) => styles } }));
jest.mock('react-native-reanimated', () => ({
  __esModule: true, default: { View: 'AnimatedView' },
  useSharedValue: (value: number) => ({ value }),
  useReducedMotion: () => false,
  useAnimatedReaction: jest.fn(),
  useAnimatedStyle: (read: () => unknown) => read(),
}));
jest.mock('../../navigation/sheetProgress', () => ({ createSheetProgress: { value: 0 } }));
jest.mock('../../ui', () => ({ ListRow: 'ListRow', Tactile: 'Tactile', IconButton: 'IconButton', Control: { target: 48 }, Motion: {}, Radius: { sheet: 16 }, Signal: { ink: '#fff' }, Text: 'Text', Space: { sm: 8, md: 16, xl: 32 }, Surface: { scrim: '#000', raised: '#17191E' } }));
import { CreateSheet } from './CreateSheet';
import { CREATE_ITEMS, showWorldCupLaunch } from '../../navigation/createMenu';

type Element = React.ReactElement<Record<string, unknown>>;
function inspect(open: boolean, measuredHeight?: number) {
  const setContentHeight = jest.fn();
  jest.mocked(React.useState).mockReset().mockReturnValueOnce([open, jest.fn()]).mockReturnValueOnce([measuredHeight, setContentHeight]);
  const onPick = jest.fn();
  const onClose = jest.fn();
  const root = CreateSheet({ open, bottom: 80, maxHeight: 650, onPick, onClose }) as Element;
  const frame = root.props.children as Element;
  const [backdrop, card] = React.Children.toArray(frame.props.children as React.ReactNode) as Element[];
  return { root, backdrop, card, onPick, onClose, setContentHeight };
}
it('presents an inset card above the Android navigation and closes with Back', () => {
  expect(inspect(false).root.props.visible).toBe(false);
  const { root, card, onClose } = inspect(true);
  expect(root.props.visible).toBe(true);
  expect(root.props.animationType).toBe('none');
  expect((card.props.style as Record<string, unknown>[])[0]).toMatchObject({ left: 8, right: 8 });
  expect(card.props.accessibilityViewIsModal).toBe(true);
  (root.props.onRequestClose as () => void)();
  expect(onClose).toHaveBeenCalledTimes(1);
});
it('gives the native scroll view a height before and after its content is measured', () => {
  const { card, setContentHeight } = inspect(true);
  expect((card.props.style as object[])[1]).toMatchObject({ height: 650 });
  const [, scroll] = React.Children.toArray(card.props.children as React.ReactNode) as Element[];
  (scroll.props.onContentSizeChange as (width: number, height: number) => void)(320, 380);
  expect(setContentHeight).toHaveBeenCalledWith(380);
  const measured = inspect(true, 380).card.props.style as object[];
  expect(measured[1]).toMatchObject({ height: 428 });
  expect(measured[2]).toMatchObject({ transform: [{ translateY: 508 }] });
  expect((inspect(true, 800).card.props.style as object[])[1]).toMatchObject({ height: 650 });
});
it('shows World Cup first and retains the other actions and dismisses from the backdrop', () => {
  const { card, backdrop, onPick, onClose } = inspect(true);
  const [, scroll] = React.Children.toArray(card.props.children as React.ReactNode) as Element[];
  const rows = React.Children.toArray(scroll.props.children as React.ReactNode) as Element[];
  expect(rows.map(row => row.props.title)).toEqual(CREATE_ITEMS.map(item => item.title));
  expect(rows[0]?.props.trailing).toBeDefined();
  rows.forEach(row => (row.props.onPress as () => void)());
  expect(onPick.mock.calls.map(call => call[0])).toEqual(['world-cup', 'luvs', 'playlist', 'blend', 'luvlink']);
  (backdrop.props.onPress as () => void)();
  expect(onClose).toHaveBeenCalledTimes(1);
});

it('shows the launch treatment through 1.82.9 inclusive', () => {
  expect(showWorldCupLaunch('1.81.99')).toBe(false);
  expect(showWorldCupLaunch('1.82.0')).toBe(true);
  expect(showWorldCupLaunch('1.82.9')).toBe(true);
  expect(showWorldCupLaunch('1.82.10')).toBe(false);
  expect(showWorldCupLaunch('1.83.0')).toBe(false);
});
