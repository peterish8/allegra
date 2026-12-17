# Technical decisions

## Neutral interface
Shared tokens and grayscale artwork sampling keep controls consistent across pages. Artwork itself retains its original colors. The Allegra mark retains green for recognition.

## Karaoke
A patterned silver track distinguishes separated coverage from played and buffered audio. The pattern supplements brightness differences.

## Windows
The main Windows window hosts the website. The native mini-player needs its own neutral styles and keyboard-accessible seek control. Increment the desktop version for distribution.

## Mobile reconciliation
Preserve current player timing and artwork. Port stale-close guards and reconcile local and online playlist membership. Version 1.75.1 and 1.75.2 changes landed through PRs #147 and #148.
