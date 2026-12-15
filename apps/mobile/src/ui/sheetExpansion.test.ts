import { sheetKeyboardGeometry } from './sheetExpansion';

describe('sheet keyboard geometry', () => {
  it('keeps the header and actions inside the viewport with a tall keyboard at several screen sizes', () => {
    for (const [height, keyboard, safeTop] of [[800, 320, 24], [720, 280, 30], [600, 300, 24]]) {
      const frame = sheetKeyboardGeometry(height, height, keyboard, safeTop, 0.88);
      expect(frame.keyboardOffset).toBe(keyboard);
      expect(frame.availableHeight).toBe(height - keyboard - safeTop);
      expect(frame.maxHeight).toBe(frame.availableHeight);
      expect(height - frame.keyboardOffset - frame.maxHeight).toBe(safeTop);
    }
  });

  it('uses the same usable viewport when Android resizes the root or the keyboard overlays it', () => {
    const resized = sheetKeyboardGeometry(480, 800, 320, 24, 0.88);
    const overlaid = sheetKeyboardGeometry(800, 800, 320, 24, 0.88);
    expect(resized.keyboardOffset).toBe(0);
    expect(resized.availableHeight).toBe(overlaid.availableHeight);
    expect(resized.maxHeight).toBe(overlaid.maxHeight);
  });
});
