package dev.luniko.thorsheet

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import dev.luniko.thorsheet.ui.PanelScreen
import dev.luniko.thorsheet.ui.PanelViewModel
import dev.luniko.thorsheet.ui.ThorTheme

/** The bottom-screen companion: HP, conditions, dice, spell slots. */
class PanelActivity : ComponentActivity() {
    private val vm: PanelViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Cold start straight from the sign-in redirect.
        if (savedInstanceState == null) consumeRedirect(intent)
        setContent {
            ThorTheme { PanelScreen(vm, openSignIn = ::openInCustomTab) }
        }
    }

    // singleTask: the redirect from the browser arrives here while the panel is already running.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeRedirect(intent)
    }

    private fun consumeRedirect(intent: Intent?) {
        if (vm.handleRedirect(intent?.data)) setIntent(Intent(this, PanelActivity::class.java))
    }

    private fun openInCustomTab(uri: Uri) {
        try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, uri)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No browser found for Archivist sign-in", Toast.LENGTH_LONG).show()
        }
    }

    override fun onStop() {
        super.onStop()
        // Don't leave edits waiting when the panel goes away.
        vm.flushNow()
    }
}
