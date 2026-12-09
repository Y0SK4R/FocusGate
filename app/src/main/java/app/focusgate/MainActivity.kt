package app.focusgate

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.focusgate.ui.FocusGateApp
import app.focusgate.ui.FocusGateTheme
import app.focusgate.ui.MainViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge to edge with transparent bars: the glass scene runs under the status and navigation bars, whose icons stay light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            val vm: MainViewModel = viewModel()
            val simplifyGlass by vm.simplifyGlass.collectAsStateWithLifecycle()
            FocusGateTheme(simplifyGlass = simplifyGlass) {
                FocusGateApp(vm)
            }
        }
    }
}
