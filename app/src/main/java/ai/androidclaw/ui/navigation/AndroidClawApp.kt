package ai.androidclaw.ui.navigation

import ai.androidclaw.app.AppContainer
import ai.androidclaw.feature.chat.ChatScreen
import ai.androidclaw.feature.chat.ChatViewModel
import ai.androidclaw.feature.control.ControlScreen
import ai.androidclaw.feature.onboarding.OnboardingDialog
import ai.androidclaw.feature.onboarding.OnboardingViewModel
import ai.androidclaw.feature.settings.SettingsScreen
import ai.androidclaw.feature.settings.SettingsViewModel
import ai.androidclaw.feature.guide.GuideScreen
import ai.androidclaw.feature.health.HealthScreen
import ai.androidclaw.feature.health.HealthViewModel
import ai.androidclaw.data.ThemePreference
import ai.androidclaw.ui.theme.AndroidClawTheme
import ai.androidclaw.ui.theme.BrandViolet
import ai.androidclaw.ui.theme.InkDeep
import ai.androidclaw.ui.theme.SlateMuted
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

@Composable
fun AndroidClawApp(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()

    val settingsViewModel: SettingsViewModel =
        viewModel(factory = SettingsViewModel.factory(container.settingsDependencies))
    val onboardingViewModel: OnboardingViewModel =
        viewModel(factory = OnboardingViewModel.factory(container.onboardingDependencies))
    val chatViewModel: ChatViewModel =
        viewModel(factory = ChatViewModel.factory(container.chatDependencies))
    val settingsState by settingsViewModel.state.collectAsStateWithLifecycle()
    val onboardingState by onboardingViewModel.state.collectAsStateWithLifecycle()

    val isDark = when (settingsState.themePreference) {
        ThemePreference.Dark   -> true
        ThemePreference.Light  -> false
        ThemePreference.System -> isSystemInDarkTheme()
    }

    // Single source of truth — nav bar MUST use this same value
    val appBg: Color = if (isDark) InkDeep else Color(0xFFF1F5FF)

    AndroidClawTheme(themePreference = settingsState.themePreference) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Fill the entire window including behind system bars with appBg
                .background(appBg),
        ) {
            Scaffold(
                // Match Scaffold background to appBg so there's no white flash
                containerColor = appBg,
                // Give the Scaffold zero window-insets — we handle them ourselves
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    // Wrap in a Box that fills behind the system navigation bar
                    // so there's no white strip below the tabs
                    Box(
                        modifier = Modifier
                            .background(appBg)
                            .navigationBarsPadding(),
                    ) {
                        NavigationBar(
                            modifier = Modifier.testTag("topLevelNav"),
                            // Exact same colour as the app background — no tonal shift
                            containerColor = appBg,
                            // Kill Material3's tonal elevation overlay (it adds white tint)
                            tonalElevation = 0.dp,
                            // Also zero out NavigationBar's own window insets
                            windowInsets = WindowInsets(0, 0, 0, 0),
                        ) {
                            TopLevelDestination.entries.forEach { destination ->
                                val selected =
                                    backStackEntry?.destination?.hierarchy?.any {
                                        it.route == destination.route
                                    } == true

                                val iconColor by animateColorAsState(
                                    targetValue = if (selected) {
                                        if (isDark) Color(0xFF9F75FF) else BrandViolet
                                    } else {
                                        if (isDark) SlateMuted else Color(0xFF9CA3AF)
                                    },
                                    animationSpec = tween(220),
                                    label = "navTint",
                                )

                                NavigationBarItem(
                                    modifier = Modifier.testTag("navItem-${destination.route}"),
                                    selected = selected,
                                    onClick = {
                                        if (!selected) {
                                            navController.navigate(destination.route) {
                                                launchSingleTop = true
                                                restoreState = true
                                                popUpTo(navController.graph.startDestinationId) {
                                                    saveState = true
                                                }
                                            }
                                        }
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        // Indicator pill behind the selected icon
                                        indicatorColor      = if (isDark) Color(0xFF2D1B4E) else Color(0xFFEDE9FE),
                                        selectedIconColor   = if (isDark) Color(0xFF9F75FF) else BrandViolet,
                                        selectedTextColor   = if (isDark) Color(0xFF9F75FF) else BrandViolet,
                                        unselectedIconColor = if (isDark) SlateMuted else Color(0xFF9CA3AF),
                                        unselectedTextColor = if (isDark) SlateMuted else Color(0xFF9CA3AF),
                                    ),
                                    icon = {
                                        Icon(
                                            painter = painterResource(destination.iconRes),
                                            contentDescription = null,
                                            modifier = Modifier.size(22.dp),
                                            tint = iconColor,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = destination.label,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 10.sp,
                                            color = iconColor,
                                        )
                                    },
                                    alwaysShowLabel = true,
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = TopLevelDestination.Control.route,
                    modifier = Modifier.padding(innerPadding),
                ) {
                    composable(TopLevelDestination.Chat.route) {
                        ChatScreen(viewModel = chatViewModel)
                    }
                    composable(TopLevelDestination.Control.route) {
                        ControlScreen(chatViewModel = chatViewModel)
                    }
                    composable(TopLevelDestination.Guide.route) {
                        GuideScreen()
                    }
                    composable(TopLevelDestination.Settings.route) {
                        SettingsScreen(
                            viewModel = settingsViewModel,
                            onOpenSetupGuide = onboardingViewModel::showProviderSetup,
                            onOpenDiagnostics = { navController.navigate("health") },
                        )
                    }
                    composable("health") {
                        val viewModel: HealthViewModel =
                            viewModel(factory = HealthViewModel.factory(container.healthDependencies))
                        HealthScreen(viewModel = viewModel)
                    }
                }
            }

            if (onboardingState.visible) {
                OnboardingDialog(
                    onboardingState = onboardingState,
                    settingsState = settingsState,
                    onConfigureRealProvider = {
                        onboardingViewModel.showProviderSetup()
                        navController.navigate(TopLevelDestination.Settings.route) {
                            launchSingleTop = true
                        }
                    },
                    onUseFakeMode = onboardingViewModel::useFakeMode,
                    onCompleteLater = onboardingViewModel::completeLater,
                    onBackToWelcome = onboardingViewModel::showWelcome,
                    onSelectProvider = settingsViewModel::selectProviderType,
                    onBaseUrlChanged = settingsViewModel::onBaseUrlChanged,
                    onModelIdChanged = settingsViewModel::onModelIdChanged,
                    onTimeoutChanged = settingsViewModel::onTimeoutChanged,
                    onApiKeyChanged = settingsViewModel::onApiKeyChanged,
                    onStartOpenAiCodexSignIn = settingsViewModel::startOpenAiCodexDeviceCodeSignIn,
                    onCancelOpenAiCodexSignIn = settingsViewModel::cancelOpenAiCodexDeviceCodeSignIn,
                    onClearOpenAiCodexSignIn = settingsViewModel::clearOpenAiCodexSignIn,
                    onValidateConnection = settingsViewModel::validateConnection,
                    onFinish = onboardingViewModel::finish,
                )
            }
        }
    }
}
