package com.peterish8.luvlyrics.ui

import androidx.compose.runtime.Composable

/** Ways to send a song or a playlist to somebody. */
@Composable fun ShareSheet(s: Sheet.Share) { val app = LocalApp.current; SheetTitle(s.title, s.text); Act(Glyph.share, "Send link") { app.share.text(s.title, "${s.title}\n${s.link}") }; Act(Glyph.link, "Copy link") { app.share.copy(s.link) } }
