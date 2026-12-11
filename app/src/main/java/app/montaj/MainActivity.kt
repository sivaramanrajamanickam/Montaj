package app.montaj

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.media3.common.util.UnstableApi
import app.montaj.ui.EditorScreen
import app.montaj.ui.MontajTheme
import app.montaj.ui.MontajViewModel
import app.montaj.ui.PickScreen
import app.montaj.ui.Screen
import app.montaj.ui.TemplateScreen

@UnstableApi
class MainActivity : ComponentActivity() {
    private val vm: MontajViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MontajTheme {
                BackHandler(enabled = vm.screen != Screen.PICK) {
                    vm.screen = if (vm.screen == Screen.EDITOR) Screen.TEMPLATE else Screen.PICK
                }
                AnimatedContent(vm.screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { s ->
                    when (s) {
                        Screen.PICK -> PickScreen(vm)
                        Screen.TEMPLATE -> TemplateScreen(vm)
                        Screen.EDITOR -> EditorScreen(vm)
                    }
                }
            }
        }
    }
}
