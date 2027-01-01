# Decision record · Allegra and LuvLyrics

This is the implementation authority for the interview. Use 01 for full options, original wording and surrounding discussion. Later user choices override earlier recommendations. Answer letters summarize free-form replies. Round 4 was accepted as a group in the final user request. Q13 is an interpretation. Technical numbers and stack details in the plans are experiments unless explicitly requested.

## Round 1

### Q1. Where exactly are you experiencing the slow opening?

**E** — Android first. The listener reports 4–5 seconds. Also optimize web and the Windows wrapper.

### Q2. What should happen within the first second of opening the application?

**B + D** — Under 1 s to useful restored interaction, stretch under 500 ms. Preserve route, selection, query, scroll, player and queue. A short gradient sweep and zoom may cover real work. Never hold the screen for the animation. Skip it on resume.

### Q3. What should the search page look like before you type anything?

**C then B + D** — Fresh Search opens discovery with keyboard down. Deliberate field activation opens personal recents and suggestions. Preserve existing sessions on return.

### Q4. How unified should Allegra and LuvLyrics become?

**A** — Identical identity and interaction model everywhere. Same names, placement logic, hierarchy, icons, motion and feedback. Adapt geometry for safe areas, screen width, keyboard and pointer.

## Round 2

### Q5. Where should Search live in the application?

**A** — A dedicated bottom Search tab alongside Stream, Luvs and Library. Keep a working shortcut where it already exists. No extra destination is required by this answer.

### Q6. How should the search bar look?

**B + D** — Elevated creative field at rest, quieter while typing. Show a useful predicted query only with sufficient confidence. Keep typing direct.

### Q7. What should happen when someone touches the search bar?

**B** — Continuous field morph. Move the existing field, coordinate keyboard and background, reverse without a sudden jump.

### Q8. How creative should the discovery page be?

**B + D** — Premium editorial art, relevant personal choices and compact discovery categories. Keep it minimal and usable on a weak connection.

### Q9. What should appear after touching the search field, before typing?

**D** — Actual recents first, then intelligent suggestions. A toggle was floated, not required. Prioritize clarity over more controls.

### Q10. How should search results behave while typing?

**D** — Progressive cached, local and live search. Debounce network requests. Exact backspace must reinstate previous results immediately. Late answers cannot steal a tap.

### Q11. What happens when someone returns from a song, album or artist?

**C + D** — Preserve filter, scope, category, query, item and offset, playback and artwork. Return through a continuous gesture where possible.

### Q12. How much personality should the application have in its animations?

**D** — Context-aware motion. Expressive for spatial transitions, restrained for frequent tasks. No lag on direct input.

## Round 3

### Q13. When you said “Wispr”, did you mean Search?

**Inferred A** — The dedicated Search tab is clear. No separate answer defined Wispr as a product. Keep voice within Search unless clarified. Do not invent a Wispr destination.

### Q14. How far should we take the Kotlin migration?

**D** — Build an independent pure Kotlin Android replacement in a separate app directory within the single retained checkout. Compare function by function. Improve each feature and keep the original shippable throughout. Supersedes incremental replacement in production.

### Q15. How should a predicted search suggestion work?

**B** — Visible dedicated arrow runs the displayed suggestion. Tap field to type. Avoid double-tap ambiguity. Never auto-play a mere suggestion.

### Q16. How intelligent should personalization become?

**D** — Advanced personalization on laptop and phone, synchronized across Allegra and LuvLyrics. Seed from existing data, learn continuously, work offline. No paid inference dependency.

### Q17. How much control should listeners have over personalization?

**C plus portable backup** — Pause learning, clear searches/history, reset taste, manage historical and recent preferences. Encrypted export/import to a new phone must preserve personalization.

### Q18. What should happen when someone taps a song in search results?

**C** — Tap a song to play while staying in Search. Tap mini player to expand. Long press for actions. Artists and albums open their details.

### Q19. How aggressive should our performance optimization be regarding audio quality?

**C with B fallback** — Start on the best sustainable version without waiting for a speed test. Unknown link starts around 128 kbps when available. 64 is an emergency tier. Upgrade smoothly and protect uninterrupted listening.

### Q20. What should happen if a listener goes through a network blackout?

**B + C, D later** — Buffer current track first, then next. Bounded permitted private cache. Optional predictive Wi-Fi offline mode is future work subject to rights and listener control.

## Round 4

### Q21. How should someone activate conversational Allegra?

**E** — Tap mic by default. Optional hands-free activation with a separate wake-word capability, opt-in, power and platform checks.

### Q22. Should Allegra actually speak back to you?

**D** — Typed requests receive visual feedback. Voice replies optional, brief and context-sensitive including headphones. Do not delay playback.

### Q23. How familiar should the application's personality feel?

**C** — Personal, warm and restrained. Use the name occasionally when appropriate. Silence is often enough.

### Q24. Which languages should conversational music control prioritize?

**D** — English, Tamil, Tanglish, Hindi and Hinglish. Deepest testing first on Tamil, Tanglish and English. Validate each device and language separately.

### Q25. Should Allegra remember personal life events?

**C** — Learn music preferences associated with a mood. Do not retain the personal story or turn life events into permanent memory.

### Q26. How adventurous should personalized music selection be?

**E** — Adaptive familiarity versus discovery with listener control. When uncertain, favor known favorites.

### Q27. How much should we redesign during the Kotlin rebuild?

**D** — Establish shared design foundations in the first end-to-end journey. Preserve behavior while improving each screen. Compare visually and functionally as it lands.

### Q28. Should this intelligent music experience have a dedicated identity?

**B** — Call the assistant Allegra inside LuvLyrics too. Preserve the two product names.

## Implementation mandate

Latest direction overrides all earlier clone proposals. Keep only the repository root and build apps/luvlyrics-android there alongside apps/mobile. Local planning handoff now. The next implementation session is to build and test in isolation. Claude Opus 5.6 owns the plan, orchestration, hardest engineering, integration and debugging. Interpret the dictated agent count as at most two concurrent Claude Sonnet 5.6 workers, each at medium effort only. These are requested labels, availability has not been verified. Credits do not remove storage, permissions, platform, budget or test constraints.

Three complete verification cycles precede replacement. A passing lab run alone never authorizes publishing. Preserve existing work, release identity and listener data. No release, production changes or deletion was performed in this conversation.
