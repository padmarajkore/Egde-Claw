package ai.androidclaw.ui.navigation

import ai.androidclaw.R
import androidx.annotation.DrawableRes

enum class TopLevelDestination(
    val route: String,
    val label: String,
    @param:DrawableRes val iconRes: Int,
) {
    Control(route = "control", label = "Control", iconRes = R.drawable.ic_nav_control),
    Chat(route = "chat", label = "History", iconRes = R.drawable.ic_nav_chat),
    Guide(route = "guide", label = "Guide", iconRes = R.drawable.ic_nav_tasks),
    Settings(route = "settings", label = "Settings", iconRes = R.drawable.ic_nav_settings),
}
