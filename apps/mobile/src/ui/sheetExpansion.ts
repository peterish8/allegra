export interface SheetKeyboardGeometry {
  /** Keyboard overlap relative to the current window (zero when Android already resized it). */
  keyboardOffset: number;
  /** Space from the safe top edge to the keyboard or window bottom. */
  availableHeight: number;
  /** The card's maximum height inside that space. */
  maxHeight: number;
}

/** Resolve both Android adjustResize and keyboard-overlay/pan layouts into one usable viewport. */
export function sheetKeyboardGeometry(
  windowHeight: number,
  fullWindowHeight: number,
  keyboardHeight: number,
  safeTop: number,
  maxHeightRatio: number,
): SheetKeyboardGeometry {
  const resizeAmount = Math.max(0, fullWindowHeight - windowHeight);
  const keyboardOffset = Math.max(0, keyboardHeight - resizeAmount);
  const availableHeight = Math.max(0, windowHeight - keyboardOffset - safeTop);
  return {
    keyboardOffset,
    availableHeight,
    maxHeight: Math.min(fullWindowHeight * maxHeightRatio, availableHeight),
  };
}
