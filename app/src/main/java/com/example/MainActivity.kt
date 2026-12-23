package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.docs.StationEsp32Assets
import com.example.model.StationTab
import com.example.ui.screens.BleScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.MusicScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ReferenceTextDialog
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SystemScreen
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.PhoneStationTheme
import com.example.ui.theme.PitchBlack
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalRedDim
import com.example.ui.theme.SurfaceObsidian
import com.example.ui.theme.TextMuted
import com.example.util.DevicePermissions
import com.example.viewmodel.PhoneStationUiState
import com.example.viewmodel.PhoneStationViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
        )
        setContent {
            PhoneStationTheme {
                PhoneStationApp()
            }
        }
    }
}

private data class NavDestination(
    val tab: StationTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val destinations = listOf(
    NavDestination(StationTab.DASHBOARD, Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
    NavDestination(StationTab.BLE, Icons.Rounded.Bluetooth, Icons.Outlined.Bluetooth, "nav_ble"),
    NavDestination(
        StationTab.NOTIFICATIONS,
        Icons.Rounded.Notifications,
        Icons.Outlined.Notifications,
        "nav_notifs",
    ),
    NavDestination(StationTab.MUSIC, Icons.Rounded.MusicNote, Icons.Outlined.MusicNote, "nav_music"),
    NavDestination(StationTab.SYSTEM, Icons.Rounded.Memory, Icons.Outlined.Memory, "nav_system"),
    NavDestination(StationTab.SETTINGS, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings"),
)

@Composable
fun PhoneStationApp(
    viewModel: PhoneStationViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        viewModel.refreshPermissionsAndTelemetry()
        if (DevicePermissions.hasBleScanPermission(viewModel.getApplication()) &&
            DevicePermissions.hasBleConnectPermission(viewModel.getApplication()) &&
            state.settings.autoConnect
        ) {
            viewModel.startBackgroundService()
        }
    }

    // Refresh permissions & telemetry on resume and track foreground visibility for joystick actions
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> com.example.service.PhoneStationRuntime.setAppInForeground(true)
                Lifecycle.Event.ON_RESUME -> {
                    com.example.service.PhoneStationRuntime.setAppInForeground(true)
                    viewModel.refreshPermissionsAndTelemetry()
                }
                Lifecycle.Event.ON_STOP -> com.example.service.PhoneStationRuntime.setAppInForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            com.example.service.PhoneStationRuntime.setAppInForeground(false)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Request runtime BLE & POST_NOTIFICATIONS permissions nicely on first launch if missing
    LaunchedEffect(Unit) {
        val missing = !state.permissions.bleReady
        if (missing) {
            permissionLauncher.launch(DevicePermissions.requiredStartupPermissions())
        } else if (state.settings.autoConnect && !state.connection.isServiceRunning) {
            viewModel.startBackgroundService()
        }
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    // Handle system Back button from secondary tabs
    BackHandler(enabled = state.selectedTab != StationTab.DASHBOARD) {
        viewModel.selectTab(StationTab.DASHBOARD)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(PitchBlack),
    ) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = PitchBlack,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = SurfaceObsidian,
                        contentColor = CrispWhite,
                        actionColor = SignalRed,
                    )
                }
            },
            bottomBar = {
                if (!useNavigationRail) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PitchBlack)
                            .windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        HorizontalDivider(color = BorderHairline, thickness = 1.dp)
                        NavigationBar(
                            containerColor = PitchBlack,
                            contentColor = CrispWhite,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets(0, 0, 0, 0),
                        ) {
                            destinations.forEach { dest ->
                                val selected = state.selectedTab == dest.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    modifier = Modifier.testTag(dest.testTag),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.tab.label,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = dest.tab.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Clip,
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = SignalRed,
                                        selectedTextColor = CrispWhite,
                                        indicatorColor = SignalRedDim,
                                        unselectedIconColor = TextMuted,
                                        unselectedTextColor = TextMuted,
                                    ),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = PitchBlack,
                        contentColor = CrispWhite,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        destinations.forEach { dest ->
                            val selected = state.selectedTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.tab.label,
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = SignalRed,
                                    selectedTextColor = CrispWhite,
                                    indicatorColor = SignalRedDim,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                ),
                            )
                        }
                    }
                    VerticalDivider(color = BorderHairline, thickness = 1.dp)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    StationScreenContent(
                        state = state,
                        viewModel = viewModel,
                        onRequestBlePermissions = {
                            permissionLauncher.launch(DevicePermissions.requiredStartupPermissions())
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp),
                    )
                }
            }
        }
    }

    if (state.showFirmwareSheet) {
        ReferenceTextDialog(
            title = "ESP32-WROOM-32 Firmware",
            subtitle = "Full sketch at esp32/phone_station_esp32.ino",
            bodyText = StationEsp32Assets.ESP32_FIRMWARE_SUMMARY,
            onDismiss = { viewModel.setShowFirmwareSheet(false) },
            monospaceHorizontalScroll = true,
        )
    }

    if (state.showBuildGuideSheet) {
        ReferenceTextDialog(
            title = "Build, Install & Setup Guide",
            subtitle = "Complete steps at INSTRUCTIONS.md",
            bodyText = StationEsp32Assets.SETUP_GUIDE,
            onDismiss = { viewModel.setShowBuildGuideSheet(false) },
            monospaceHorizontalScroll = false,
        )
    }
}

@Composable
private fun StationScreenContent(
    state: PhoneStationUiState,
    viewModel: PhoneStationViewModel,
    onRequestBlePermissions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state.selectedTab) {
        StationTab.DASHBOARD -> DashboardScreen(
            state = state,
            onReconnect = viewModel::manualReconnect,
            onSendNow = viewModel::sendPacketNow,
            onRequestBlePermissions = onRequestBlePermissions,
            onOpenNotificationAccess = viewModel::openNotificationListenerSettings,
            onStepLcdPage = viewModel::stepLcdPage,
            onHomeLcdPage = { viewModel.setLcdPage(state.settings.defaultPage) },
            onNavigateTab = viewModel::selectTab,
            modifier = modifier,
        )
        StationTab.BLE -> BleScreen(
            state = state,
            onStartScan = viewModel::startScan,
            onStopScan = viewModel::stopScan,
            onConnectDevice = viewModel::connectToDevice,
            onReconnect = viewModel::manualReconnect,
            onDisconnect = viewModel::disconnect,
            onSendNow = viewModel::sendPacketNow,
            onClearLogs = viewModel::clearLogs,
            onOpenBluetoothSettings = viewModel::openBluetoothSettings,
            modifier = modifier,
        )
        StationTab.NOTIFICATIONS -> NotificationsScreen(
            state = state,
            onOpenNotificationAccess = viewModel::openNotificationListenerSettings,
            onToggleShareNotifications = viewModel::setShareNotifications,
            onToggleMutedPackage = viewModel::toggleMutedNotificationPackage,
            modifier = modifier,
        )
        StationTab.MUSIC -> MusicScreen(
            state = state,
            onOpenNotificationAccess = viewModel::openNotificationListenerSettings,
            onToggleShareMusic = viewModel::setShareMusic,
            modifier = modifier,
        )
        StationTab.SYSTEM -> SystemScreen(
            state = state,
            onStartService = viewModel::startBackgroundService,
            onStopService = viewModel::stopBackgroundService,
            onShowFirmware = { viewModel.setShowFirmwareSheet(true) },
            onShowBuildGuide = { viewModel.setShowBuildGuideSheet(true) },
            modifier = modifier,
        )
        StationTab.SETTINGS -> SettingsScreen(
            state = state,
            onAutoConnectChange = viewModel::setAutoConnect,
            onAutoReconnectChange = viewModel::setAutoReconnect,
            onShareNotificationsChange = viewModel::setShareNotifications,
            onShareMusicChange = viewModel::setShareMusic,
            onShareBatteryChange = viewModel::setShareBattery,
            onShareMobileDataChange = viewModel::setShareMobileData,
            onBacklightSleepChange = viewModel::setBacklightSleepSeconds,
            onQuietHoursEnabledChange = viewModel::setQuietHoursEnabled,
            onQuietHoursStartChange = viewModel::setQuietHoursStartHour,
            onQuietHoursEndChange = viewModel::setQuietHoursEndHour,
            onNotifPopupChange = viewModel::setNotifPopupSeconds,
            onAutoCycleChange = viewModel::setAutoCycleSeconds,
            onScrollSpeedChange = viewModel::setScrollSpeed,
            onMarqueeWrapChange = viewModel::setMarqueeWrap,
            onUse24HourClockChange = viewModel::setUse24HourClock,
            onShowDateOnHomeChange = viewModel::setShowDateOnHome,
            onLowBatteryFlashChange = viewModel::setLowBatteryFlashEnabled,
            onLowBatteryThresholdChange = viewModel::setLowBatteryThreshold,
            onToggleMutedPackage = viewModel::toggleMutedNotificationPackage,
            onAddMutedPackage = viewModel::addMutedNotificationPackage,
            onRemoveMutedPackage = viewModel::removeMutedNotificationPackage,
            onDefaultPageChange = viewModel::setDefaultPage,
            onResetDisplaySettings = viewModel::resetDisplaySettings,
            onClearPreferredDevice = viewModel::clearPreferredDevice,
            onOpenAppSettings = viewModel::openAppSettings,
            onOpenNotificationAccess = viewModel::openNotificationListenerSettings,
            modifier = modifier,
        )
    }
}
