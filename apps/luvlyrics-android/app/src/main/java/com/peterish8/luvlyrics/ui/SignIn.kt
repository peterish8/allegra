package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** The one way into an account. What is kept is said before Google is asked, and nothing is ticked for the listener. */
@Composable fun SignInSheet() {
    val app = LocalApp.current; val account = app.account; var agreed by remember { mutableStateOf(false) }
    SheetTitle("Keep your music", "Your likes, playlists and what you listen to are kept in your Allegra account with your Google name and email, so they follow you to every phone and the website. You can stop learning, take your data or delete the account at any time.")
    Row(Modifier.fillMaxWidth().toggleable(agreed, role = Role.Checkbox) { agreed = it }.padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Tick(agreed); Say("I am 18 or older and agree to the Terms and Privacy policy.", Type.row, Modifier.weight(1f), 3) }
    Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) { Pill("Terms") { app.browse("/terms") }; Pill("Privacy policy") { app.browse("/privacy") } }
    account.problem?.let { Say(it, Type.meta.copy(color = Ink.danger), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), 3) }
    Pill(if (account.busy) "Waiting for Google" else "Continue with Google", Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), main = true, enabled = agreed && !account.busy && app.online) { app.signInAgreed() }
    if (!app.online) Say("Signing in needs a connection.", Type.meta, Modifier.padding(horizontal = 20.dp))
}
