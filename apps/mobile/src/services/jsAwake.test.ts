jest.mock('react-native', () => ({ AppRegistry: { registerHeadlessTask: jest.fn() }, Platform: { OS: 'android' } }));

import { awakeMs } from './jsAwake';

test('the background task keeps JavaScript awake only as long as asked, within a minute', () => {
  expect(awakeMs({ ms: 20_000 })).toBe(20_000);
  expect(awakeMs({ ms: 10 * 60_000 })).toBe(60_000);
  expect(awakeMs({ ms: -5 })).toBe(0);
  expect(awakeMs({ ms: 'soon' })).toBe(0);
  expect(awakeMs(null)).toBe(0);
});
