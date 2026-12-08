package dev.luniko.thorsheet

import android.app.ActivityOptions
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.luniko.thorsheet.ui.SheetScreen
import dev.luniko.thorsheet.ui.ThorTheme

/**
 * Top screen: a native character sheet built from Archivist's data (no web view).
 * On start it opens the companion panel on the other display (the Thor's bottom screen).
 */
class MainActivity : ComponentActivity() {
    private val session get() = (application as ThorSheetApp).session
    private val singleScreen = mutableStateOf(false)

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) { singleScreen.value = otherDisplay() == null }
        override fun onDisplayRemoved(displayId: Int) { singleScreen.value = otherDisplay() == null }
        override fun onDisplayChanged(displayId: Int) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ThorTheme {
                Box(Modifier.fillMaxSize()) {
                    SheetScreen(session, openSignIn = { PanelActivity.openSignIn(this@MainActivity, it) })
                    // Without a second screen, the panel opens on top of the sheet instead.
                    if (singleScreen.value) {
                        SmallFloatingActionButton(
                            onClick = { startActivity(Intent(this@MainActivity, PanelActivity::class.java)) },
                            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                        ) { Text("Panel", Modifier.padding(horizontal = 12.dp)) }
                    }
                }
            }
        }
        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, null)
        singleScreen.value = otherDisplay() == null
        if (savedInstanceState == null) openPanelOnOtherScreen()
    }

    private fun otherDisplay(): Display? {
        val dm = getSystemService(DisplayManager::class.java)
        val here = display?.displayId ?: Display.DEFAULT_DISPLAY
        return dm.displays.firstOrNull { it.displayId != here && it.state != Display.STATE_OFF }
    }

    private fun openPanelOnOtherScreen() {
        val target = otherDisplay() ?: return
        val intent = Intent(this, PanelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(target.displayId)
        try {
            startActivity(intent, options.toBundle())
        } catch (e: SecurityException) {
            Toast.makeText(this, "Couldn't open the panel on the other screen", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        super.onDestroy()
    }
}
