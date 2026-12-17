# Allegra project guide

## Scope
Allegra includes the Next.js website, Express API, Windows WebView2 shell, LuvLyrics Android app, Convex backend, and shared packages.

## Working rules
- Read ../AGENTS.md and ../CLAUDE.md before changes. Follow nested mobile rules for Android work.
- Use ../docs/current-codebase.md for ownership and ../docs/README.md for contracts.
- Preserve existing changes. Keep one root npm lockfile and the separate mobile lockfile.
- Preserve the single audio element, playback request funnel, seek-resume behavior, and HTTP 206 range responses.
- Keep secrets server-side. Convex Auth owns users; listener data belongs in profiles.
- Use semantic design tokens, keyboard focus, accessible names and reduced-motion support. Keep the web and Windows interface neutral, with green reserved for the Allegra mark. Preserve original artwork.
- Run typecheck, lint and tests. Verify visible changes in a browser at 360, 768, 1280 and 1920 pixels.
- Follow the version rules for desktop and mobile builds. Merge only with user approval and passing CI.
