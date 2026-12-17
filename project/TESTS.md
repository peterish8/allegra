# Verified test results

## 2026-12-15 — Mobile PRs
- PR #147 — typecheck, lint, 2,098 mobile tests, APK build, emulator launch and GitHub CI passed.
- PR #148 — 35 focused player tests, mobile typecheck, APK build, emulator launch and GitHub CI passed.
- Physical device gesture acceptance remains unverified.

## 2026-12-15 — Web and Windows visual changes
- Root typecheck, lint and test passed.
- Cargo test passed all 10 Windows shell tests.
- Browser automation visited 20 route types and checked representative routes at 360, 768, 1280 and 1920 pixels. No horizontal overflow was recorded in those checks.
- Initial accessibility scan found two DJ markup issues. The updated home and DJ pages returned zero axe violations for the selected WCAG A/AA rules.
- Browser keyboard checks passed for mini-player controls and seeking.
- Final populated screenshots used local fixture artwork. Native Windows visual acceptance and manual screen-reader testing remain open.
