package com.focusisle.timer.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focusisle.timer.core.TimerController
import com.focusisle.timer.LockScreenActivity
import com.focusisle.timer.data.TimerStatus
import com.focusisle.timer.system.OperitBridge
import com.focusisle.timer.system.AppPermissions
import com.focusisle.timer.ui.theme.FocusIsleTheme
import kotlinx.coroutines.launch

private enum class AppScreen { MAIN, SETTINGS, DISPLAY, OPERIT }

@Composable
fun FocusIsleRoot(
    controller: TimerController,
    bridge: OperitBridge,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val state by controller.state.collectAsStateWithLifecycle()
    val settings by controller.settings.collectAsStateWithLifecycle()
    val stats by controller.stats.collectAsStateWithLifecycle()
    val ready by controller.ready.collectAsStateWithLifecycle()
    val backgroundImage = rememberBackgroundImage(
        enabled = settings.backgroundImageEnabled,
        revision = settings.backgroundImageRevision,
    )
    val keepScreenOn = settings.keepScreenOn && state.status == TimerStatus.RUNNING
    val rootView = LocalView.current
    SideEffect {
        rootView.keepScreenOn = keepScreenOn
    }
    var screenName by rememberSaveable { mutableStateOf(AppScreen.MAIN.name) }
    val screen = runCatching { AppScreen.valueOf(screenName) }.getOrDefault(AppScreen.MAIN)
    val snackbarHostState = remember { SnackbarHostState() }
    var notificationsAllowed by remember { mutableStateOf(AppPermissions.notificationsAllowed(context)) }
    var exactAlarmsAllowed by remember { mutableStateOf(AppPermissions.exactAlarmsAllowed(context)) }
    var autoAsked by rememberSaveable { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { notificationsAllowed = AppPermissions.notificationsAllowed(context) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsAllowed = AppPermissions.notificationsAllowed(context)
                exactAlarmsAllowed = AppPermissions.exactAlarmsAllowed(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        controller.initialize()
        if (!autoAsked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !AppPermissions.notificationRuntimeGranted(context)
        ) {
            autoAsked = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    BackHandler(enabled = screen != AppScreen.MAIN) {
        screenName = if (screen == AppScreen.DISPLAY || screen == AppScreen.OPERIT) {
            AppScreen.SETTINGS.name
        } else {
            AppScreen.MAIN.name
        }
    }

    val showMessage: (String) -> Unit = { message ->
        if (message.isNotBlank()) {
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
            }
        }
    }

    FocusIsleTheme(themeMode = settings.themeMode) {
        val colors = MaterialTheme.colorScheme
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background),
        ) {
            val picture = backgroundImage
            if (picture != null) {
                Image(
                    bitmap = picture,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                val lightTheme = colors.background.luminance() > 0.5f
                val scrim = if (lightTheme) {
                    listOf(
                        colors.background.copy(alpha = 0.52f),
                        colors.background.copy(alpha = 0.64f),
                        colors.background.copy(alpha = 0.80f),
                    )
                } else {
                    listOf(
                        colors.background.copy(alpha = 0.42f),
                        colors.background.copy(alpha = 0.56f),
                        colors.background.copy(alpha = 0.78f),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(scrim)),
                )
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val glowBase = if (colors.background.luminance() > 0.5f) 0.11f else 0.20f
                val glowAlpha = if (picture != null) glowBase * 0.55f else glowBase
                val primaryCenter = Offset(size.width * 0.92f, size.height * 0.08f)
                val primaryRadius = size.width * 0.92f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(colors.primary.copy(alpha = glowAlpha), Color.Transparent),
                        center = primaryCenter,
                        radius = primaryRadius,
                    ),
                    radius = primaryRadius,
                    center = primaryCenter,
                )
                val secondaryCenter = Offset(size.width * 0.02f, size.height * 0.86f)
                val secondaryRadius = size.width * 0.85f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(colors.secondary.copy(alpha = glowAlpha * 0.42f), Color.Transparent),
                        center = secondaryCenter,
                        radius = secondaryRadius,
                    ),
                    radius = secondaryRadius,
                    center = secondaryCenter,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                when (screen) {
                    AppScreen.MAIN -> MainScreen(
                        state = state,
                        settings = settings,
                        stats = stats,
                        ready = ready,
                        notificationsAllowed = notificationsAllowed,
                        exactAlarmsAllowed = exactAlarmsAllowed,
                        onRequestNotifications = {
                            if (!AppPermissions.notificationRuntimeGranted(context)) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                AppPermissions.openNotificationSettings(context)
                            }
                        },
                        onOpenExactAlarmSettings = {
                            if (AppPermissions.exactAlarmsAllowed(context)) {
                                exactAlarmsAllowed = true
                            } else {
                                AppPermissions.openExactAlarmSettings(context)
                            }
                        },
                        onOpenSettings = { screenName = AppScreen.SETTINGS.name },
                        onOpenLockScreen = {
                            context.startActivity(Intent(context, LockScreenActivity::class.java))
                        },
                        controller = controller,
                        onMessage = showMessage,
                    )

                    AppScreen.SETTINGS -> SettingsScreen(
                        settings = settings,
                        controller = controller,
                        onBack = { screenName = AppScreen.MAIN.name },
                        onOpenDisplay = { screenName = AppScreen.DISPLAY.name },
                        onOpenOperit = { screenName = AppScreen.OPERIT.name },
                        onMessage = showMessage,
                    )

                    AppScreen.DISPLAY -> DisplayScreen(
                        controller = controller,
                        onBack = { screenName = AppScreen.SETTINGS.name },
                        onOpenLockScreen = {
                            context.startActivity(Intent(context, LockScreenActivity::class.java))
                        },
                        onMessage = showMessage,
                    )

                    AppScreen.OPERIT -> OperitScreen(
                        controller = controller,
                        bridge = bridge,
                        onBack = { screenName = AppScreen.SETTINGS.name },
                        onMessage = showMessage,
                    )
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp),
            )
        }
    }
}
