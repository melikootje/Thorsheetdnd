package dev.luniko.thorsheet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import dev.luniko.thorsheet.ui.PanelScreen
import dev.luniko.thorsheet.ui.PanelViewModel
import dev.luniko.thorsheet.ui.ThorTheme

/** The bottom-screen companion: HP, conditions, dice, spell slots. */
class PanelActivity : ComponentActivity() {
    private val vm: PanelViewModel by viewModels()

    private val signIn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        vm.completeSignIn(result.data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ThorTheme { PanelScreen(vm) { intent -> signIn.launch(intent) } }
        }
    }

    override fun onStop() {
        super.onStop()
        // Don't leave edits waiting when the panel goes away.
        vm.flushNow()
    }
}
