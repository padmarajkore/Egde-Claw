package ai.androidclaw.app

import ai.androidclaw.ui.navigation.AndroidClawApp
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Draw the app content behind system bars (status + nav bar).
        // Combined with our navigationBarsPadding() in the nav bar composable,
        // this makes the bottom nav seamlessly fill the entire bar area with appBg.
        enableEdgeToEdge()

        // Ensure the window fits the full screen (no extra padding from the system)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val container = (application as AndroidClawApplication).container
        setContent {
            AndroidClawApp(container = container)
        }
    }
}
