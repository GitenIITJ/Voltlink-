package com.example

import android.Manifest
import android.appwidget.AppWidgetManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.bluetooth.BluetoothBatteryMonitor
import com.example.bluetooth.BluetoothBatteryReceiver
import com.example.bluetooth.BluetoothPermissionsHelper
import com.example.ui.VoltLinkViewModel
import com.example.ui.screens.AlertsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DeviceDetailScreen
import com.example.ui.screens.WidgetScreen
import com.example.ui.theme.VoltLinkTheme
import com.example.widget.BatteryWidgetProvider
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object VoltLinkRoutes {
    const val ROUTE_DASHBOARD = "dashboard"
    const val ROUTE_ALERTS = "alerts"
    const val ROUTE_WIDGET = "widget"
    const val ROUTE_DETAIL = "detail/{address}"

    fun detailRoute(address: String): String {
        val encoded = URLEncoder.encode(address, StandardCharsets.UTF_8.toString())
        return "detail/$encoded"
    }
}

private data class NavItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialDeviceAddress = intent?.getStringExtra(EXTRA_DEVICE_ADDRESS)

        setContent {
            VoltLinkTheme {
                VoltLinkRootApp(initialDeviceAddress = initialDeviceAddress)
            }
        }
    }

    companion object {
        const val EXTRA_DEVICE_ADDRESS = "extra_device_address"
    }
}

@Composable
private fun VoltLinkRootApp(
    initialDeviceAddress: String?,
    viewModel: VoltLinkViewModel = viewModel(),
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var hasNotifPermission by remember {
        mutableStateOf(BluetoothPermissionsHelper.hasNotificationPermission(context))
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasNotifPermission = BluetoothPermissionsHelper.hasNotificationPermission(context)
                viewModel.refreshNotificationSyncStatus()
                viewModel.checkStatusAndRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Dynamic receiver while foregrounded for instant real-time battery level & connection updates
    DisposableEffect(context) {
        val receiver = BluetoothBatteryReceiver()
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothBatteryMonitor.ACTION_BATTERY_LEVEL_CHANGED)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    // Navigate directly to a device if launched from a low-battery notification
    LaunchedEffect(initialDeviceAddress) {
        if (!initialDeviceAddress.isNullOrBlank()) {
            navController.navigate(VoltLinkRoutes.detailRoute(initialDeviceAddress)) {
                launchSingleTop = true
            }
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasNotifPermission = BluetoothPermissionsHelper.hasNotificationPermission(context)
        viewModel.checkStatusAndRefresh()
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotifPermission = granted
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.checkStatusAndRefresh()
    }

    val requestPermissions: () -> Unit = {
        val perms = buildList {
            addAll(BluetoothPermissionsHelper.requiredBluetoothPermissions())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        btPermissionLauncher.launch(perms)
    }

    val enableBluetooth: () -> Unit = {
        try {
            enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } catch (_: Exception) {
            scope.launch {
                snackbarHostState.showSnackbar("Open device Settings to enable Bluetooth")
            }
        }
    }

    val pinWidget: () -> Unit = {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val provider = ComponentName(context, BatteryWidgetProvider::class.java)
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            appWidgetManager.isRequestPinAppWidgetSupported
        if (supported && appWidgetManager.requestPinAppWidget(provider, null, null)) {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.widget_pin_requested))
            }
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.widget_pin_unavailable))
            }
        }
    }

    val navItems = remember {
        listOf(
            NavItem(
                route = VoltLinkRoutes.ROUTE_DASHBOARD,
                labelRes = R.string.nav_dashboard,
                selectedIcon = Icons.Rounded.Dashboard,
                unselectedIcon = Icons.Outlined.Dashboard,
            ),
            NavItem(
                route = VoltLinkRoutes.ROUTE_ALERTS,
                labelRes = R.string.nav_alerts,
                selectedIcon = Icons.Rounded.Notifications,
                unselectedIcon = Icons.Outlined.Notifications,
            ),
            NavItem(
                route = VoltLinkRoutes.ROUTE_WIDGET,
                labelRes = R.string.nav_widget,
                selectedIcon = Icons.Rounded.Widgets,
                unselectedIcon = Icons.Outlined.Widgets,
            ),
        )
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTopLevelNav = currentRoute in navItems.map { it.route }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        navItems.forEach { item ->
                            val selected = currentRoute == item.route
                            val badgeCount = if (item.route == VoltLinkRoutes.ROUTE_ALERTS) {
                                uiState.lowConnectedCount
                            } else {
                                0
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navController.navigate(item.route) {
                                            popUpTo(VoltLinkRoutes.ROUTE_DASHBOARD) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (badgeCount > 0) {
                                                Badge { Text(badgeCount.toString()) }
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = stringResource(item.labelRes),
                                        )
                                    }
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag("nav_${item.route}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        navItems.forEach { item ->
                            val selected = currentRoute == item.route
                            val badgeCount = if (item.route == VoltLinkRoutes.ROUTE_ALERTS) {
                                uiState.lowConnectedCount
                            } else {
                                0
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navController.navigate(item.route) {
                                            popUpTo(VoltLinkRoutes.ROUTE_DASHBOARD) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (badgeCount > 0) {
                                                Badge { Text(badgeCount.toString()) }
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = stringResource(item.labelRes),
                                        )
                                    }
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag("rail_${item.route}"),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = VoltLinkRoutes.ROUTE_DASHBOARD,
                    ) {
                        composable(VoltLinkRoutes.ROUTE_DASHBOARD) {
                            DashboardScreen(
                                state = uiState,
                                onRefresh = { viewModel.checkStatusAndRefresh() },
                                onRequestPermissions = requestPermissions,
                                onEnableBluetooth = enableBluetooth,
                                onSelectFilter = viewModel::updateFilter,
                                onDeviceClick = { address ->
                                    navController.navigate(VoltLinkRoutes.detailRoute(address))
                                },
                                onOpenWidgetTab = {
                                    navController.navigate(VoltLinkRoutes.ROUTE_WIDGET) {
                                        popUpTo(VoltLinkRoutes.ROUTE_DASHBOARD) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                onEnableWatchSync = {
                                    com.example.bluetooth.WatchNotificationListener.openNotificationAccessSettings(context)
                                },
                            )
                        }

                        composable(VoltLinkRoutes.ROUTE_ALERTS) {
                            AlertsScreen(
                                state = uiState,
                                hasNotificationPermission = hasNotifPermission,
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onAlertsEnabledChange = viewModel::setAlertsEnabled,
                                onThresholdChange = viewModel::setLowBatteryThreshold,
                                onCooldownChange = viewModel::setAlertCooldownMinutes,
                                onSoundEnabledChange = viewModel::setSoundEnabled,
                                onVibrationEnabledChange = viewModel::setVibrationEnabled,
                                onBackgroundMonitorChange = { enable ->
                                    if (enable && !BluetoothPermissionsHelper.hasBluetoothPermission(context)) {
                                        requestPermissions()
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Grant Bluetooth permission to start live monitor")
                                        }
                                    } else {
                                        val ok = viewModel.setBackgroundMonitorEnabled(enable)
                                        if (!ok && enable) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Could not start live monitor service")
                                            }
                                        }
                                    }
                                },
                                onSendTestAlert = {
                                    if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        val sent = viewModel.sendTestAlert()
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                if (sent) {
                                                    context.getString(R.string.alerts_test_sent)
                                                } else {
                                                    "Enable notification permission to receive alerts"
                                                },
                                            )
                                        }
                                    }
                                },
                                onDismissAlert = viewModel::dismissAlert,
                                onClearAllAlerts = viewModel::dismissAllAlerts,
                            )
                        }

                        composable(VoltLinkRoutes.ROUTE_WIDGET) {
                            WidgetScreen(
                                state = uiState,
                                onSelectWidgetTheme = viewModel::setWidgetTheme,
                                onShowPhoneChange = viewModel::setShowPhoneInWidget,
                                onRetainDisconnectedChange = viewModel::setRetainDisconnectedLevels,
                                onPinWidget = pinWidget,
                                onRefreshWidgets = {
                                    viewModel.refreshWidgets()
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.widget_refreshed),
                                        )
                                    }
                                },
                            )
                        }

                        composable(
                            route = VoltLinkRoutes.ROUTE_DETAIL,
                            arguments = listOf(navArgument("address") { type = NavType.StringType }),
                        ) { entry ->
                            val raw = entry.arguments?.getString("address").orEmpty()
                            val address = URLDecoder.decode(raw, StandardCharsets.UTF_8.toString())
                            val device by viewModel.observeDevice(address)
                                .collectAsStateWithLifecycle(initialValue = null)
                            val readings by viewModel.observeReadingsForDevice(address)
                                .collectAsStateWithLifecycle(initialValue = emptyList())
                            val discoveredServices by viewModel.discoveredServices
                                .collectAsStateWithLifecycle()
                            val watchAppIntent = remember(context) {
                                com.example.bluetooth.WatchAppLauncher.findWatchAppIntent(context)
                            }

                            DeviceDetailScreen(
                                device = device,
                                readings = readings,
                                globalThreshold = uiState.settings.lowBatteryThreshold,
                                notificationSyncEnabled = uiState.notificationSyncEnabled,
                                lastProbeMessage = uiState.lastProbeMessage,
                                discoveredServices = discoveredServices,
                                hasInstalledWatchApp = watchAppIntent != null,
                                onBack = {
                                    viewModel.clearProbeMessage()
                                    navController.popBackStack()
                                },
                                onUpdateAlertSettings = { enabled, customThreshold ->
                                    viewModel.updateDeviceAlertSettings(address, enabled, customThreshold)
                                },
                                onDeepBleProbe = {
                                    viewModel.forceDeepBleProbe(address)
                                },
                                onOpenWatchApp = {
                                    watchAppIntent?.let { intent ->
                                        try {
                                            context.startActivity(intent)
                                        } catch (_: Exception) {
                                        }
                                    }
                                },
                                onOpenWatchSyncSettings = {
                                    com.example.bluetooth.WatchNotificationListener.openNotificationAccessSettings(context)
                                },
                                onRecordManualReading = { level ->
                                    viewModel.recordManualBatteryReading(address, level)
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Saved $level% to history & widget")
                                    }
                                },
                                onRemoveDevice = {
                                    viewModel.removeDevice(address)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
