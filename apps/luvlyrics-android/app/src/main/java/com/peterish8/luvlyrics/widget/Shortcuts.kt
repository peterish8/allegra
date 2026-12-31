package com.peterish8.luvlyrics.widget

import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.R

/** The long-press menu on the app's icon. Set from code because a static file cannot name the link scheme this build uses. */
object Shortcuts {
    fun set(app: App) {
        fun to(place: String, label: String, icon: Int) = ShortcutInfoCompat.Builder(app, place).setShortLabel(label).setIcon(IconCompat.createWithResource(app, icon))
            .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse("${BuildConfig.LINK_SCHEME}://open/$place"), app, MainActivity::class.java)).build()
        // A launcher that refuses shortcuts only loses the shortcuts.
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(app, listOf(to("search", "Search", R.drawable.widget_shortcut_search), to("luvs", "Luvs", R.drawable.widget_shortcut_luvs), to("library", "Library", R.drawable.widget_shortcut_library))) }
    }
}
