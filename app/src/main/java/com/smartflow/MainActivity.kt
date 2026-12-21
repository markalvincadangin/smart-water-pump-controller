package com.smartflow

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Build
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessaging
import com.polidea.rxandroidble3.RxBleClient
import com.smartflow.data.BleProvisioningClient
import com.smartflow.data.DeviceRepository
import com.smartflow.data.FirebaseCloudStore
import com.smartflow.data.AccountSession
import com.smartflow.data.DurableAccountState
import com.smartflow.presentation.DashboardScreen
import com.smartflow.presentation.DeviceListScreen
import com.smartflow.presentation.DeviceOwnershipScreen
import com.smartflow.presentation.AccountManagementScreen
import com.smartflow.presentation.LoginScreen
import com.smartflow.presentation.ProvisioningScreen
import com.smartflow.presentation.NotificationsScreen
import com.smartflow.presentation.NotificationSettingsScreen
import com.smartflow.presentation.NotificationPermissionDialog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smartflow.viewmodel.DashboardViewModel
import com.smartflow.viewmodel.ProvisioningViewModel
import com.smartflow.viewmodel.DeviceListViewModel
import com.smartflow.viewmodel.NotificationsViewModel
import com.smartflow.viewmodel.NotificationSettingsViewModel
import com.smartflow.service.FcmTokenRegistrar
import com.smartflow.service.NotificationChannels
import com.smartflow.service.NotificationRouteTarget
import com.smartflow.service.NotificationPermissionPrompt
import com.smartflow.service.notificationRouteTarget
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.navigation.compose.currentBackStackEntryAsState
import com.smartflow.data.repository.SettingsRepository
import com.smartflow.presentation.SettingsScreen
import com.smartflow.viewmodel.SettingsViewModel
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi

private fun hasEligibleAccount(): Boolean {
    return AccountSession.state(FirebaseAuth.getInstance().currentUser) == DurableAccountState.ELIGIBLE
}

private inline fun <reified T : ViewModel> singleViewModelFactory(
    crossinline creator: () -> T
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <VM : ViewModel> create(modelClass: Class<VM>): VM {
        return creator() as VM
    }
}

class MainActivity : ComponentActivity() {
    private val notificationRouteState = mutableStateOf<NotificationRouteTarget?>(null)

    private val firebaseAuth = FirebaseAuth.getInstance()
    private val authStateListener = FirebaseAuth.AuthStateListener { auth ->
        if (auth.currentUser != null) {
            prepareNotificationPermissionPrompt()
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (!task.isSuccessful) {
                    android.util.Log.w("FCM", "Fetching FCM registration token failed", task.exception)
                    return@addOnCompleteListener
                }
                FcmTokenRegistrar.registerToken(task.result)
            }
        }
    }


    private lateinit var rxBleClient: RxBleClient
    private lateinit var bleProvisioningClient: BleProvisioningClient
    private lateinit var cloudStore: FirebaseCloudStore
    private lateinit var deviceRepository: DeviceRepository
    private lateinit var settingsRepository: SettingsRepository

    private val notificationPermissionPrompt = mutableStateOf(NotificationPermissionPrompt.NONE)
    private val notificationPermissionPrefs by lazy { getSharedPreferences("smartflow_permission_state", MODE_PRIVATE) }

    private val requestPermissionLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        notificationPermissionPrompt.value = if (isGranted) {
            NotificationPermissionPrompt.NONE
        } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS)
        ) {
            NotificationPermissionPrompt.EXPLAIN
        } else {
            NotificationPermissionPrompt.SETTINGS
        }
    }

    private fun createNotificationChannel() {
        NotificationChannels.create(this)
    }

    private fun prepareNotificationPermissionPrompt() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return

        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        if (granted) {
            notificationPermissionPrompt.value = NotificationPermissionPrompt.NONE
            return
        }

        val requestedBefore = notificationPermissionPrefs.getBoolean(
            "notification_permission_requested",
            false
        )

        notificationPermissionPrompt.value = when {
            !requestedBefore -> NotificationPermissionPrompt.EXPLAIN
            shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS) ->
                NotificationPermissionPrompt.EXPLAIN
            else -> NotificationPermissionPrompt.SETTINGS
        }
    }

    private fun requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionPrefs.edit()
                .putBoolean("notification_permission_requested", true)
                .apply()
            requestPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openNotificationSettings() {
        startActivity(
            Intent(
                Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                Uri.parse("package:$packageName")
            )
        )
        notificationPermissionPrompt.value = NotificationPermissionPrompt.NONE
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        
        rxBleClient = RxBleClient.create(this)
        bleProvisioningClient = BleProvisioningClient(rxBleClient)
        cloudStore = FirebaseCloudStore()
        deviceRepository = DeviceRepository(cloudStore)

        createNotificationChannel()
        if (firebaseAuth.currentUser != null) {
            prepareNotificationPermissionPrompt()
        }
        notificationRouteState.value = notificationRouteTarget(intent)
        firebaseAuth.addAuthStateListener(authStateListener)

        settingsRepository = SettingsRepository(applicationContext)

        setContent {
            val themePreference by settingsRepository.themePreferenceFlow.collectAsState(
                initial = com.smartflow.ui.theme.ThemePreference.SYSTEM_DEFAULT
            )
            val snackbarHostState = remember { SnackbarHostState() }
            val windowWidthSizeClass = calculateWindowSizeClass(this).widthSizeClass
            
            com.smartflow.ui.theme.SmartFlowTheme(themePreference = themePreference) {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalSnackbarHostState provides snackbarHostState
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        AppNavigation(
                            bleProvisioningClient = bleProvisioningClient,
                            deviceRepository = deviceRepository,
                            cloudStore = cloudStore,
                            settingsRepository = settingsRepository,
                            snackbarHostState = snackbarHostState,
                            windowWidthSizeClass = windowWidthSizeClass,
                            notificationPermissionPrompt = notificationPermissionPrompt.value,
                            onRequestNotificationPermission = { requestNotificationPermission() },
                            onOpenNotificationSettings = { openNotificationSettings() },
                            onDismissNotificationPermissionPrompt = { notificationPermissionPrompt.value = NotificationPermissionPrompt.NONE },
                            notificationRouteTarget = notificationRouteState.value,
                            onNotificationRouteConsumed = { notificationRouteState.value = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationRouteState.value = notificationRouteTarget(intent)
    }

    override fun onDestroy() {
        firebaseAuth.removeAuthStateListener(authStateListener)
        super.onDestroy()
    }
}

val LocalSnackbarHostState = androidx.compose.runtime.staticCompositionLocalOf<SnackbarHostState> {
    error("No SnackbarHostState provided")
}

@Composable
fun AppNavigation(
    bleProvisioningClient: BleProvisioningClient,
    deviceRepository: DeviceRepository,
    cloudStore: FirebaseCloudStore,
    settingsRepository: SettingsRepository,
    snackbarHostState: SnackbarHostState,
    windowWidthSizeClass: WindowWidthSizeClass,
    notificationPermissionPrompt: NotificationPermissionPrompt = NotificationPermissionPrompt.NONE,
    onRequestNotificationPermission: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onDismissNotificationPermissionPrompt: () -> Unit = {},
    notificationRouteTarget: NotificationRouteTarget? = null,
    onNotificationRouteConsumed: () -> Unit = {}
) {
    val navController = rememberNavController()
    val auth = FirebaseAuth.getInstance()
    val startDestination = if (hasEligibleAccount()) "device_list" else "login"

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val bottomNavRoutes = listOf("device_list", "notifications", "settings")
    val showBottomNav = currentRoute in bottomNavRoutes

    LaunchedEffect(notificationRouteTarget, currentRoute, auth.currentUser?.uid) {
        val target = notificationRouteTarget ?: return@LaunchedEffect
        val uid = auth.currentUser?.uid ?: return@LaunchedEffect

        if (target.deviceId != null) {
            deviceRepository.getUserDevicesStream(uid).first { deviceIds ->
                if (target.deviceId in deviceIds) {
                    navController.navigate("dashboard/" + target.deviceId) {
                        launchSingleTop = true
                    }
                } else {
                    navController.navigate("notifications") {
                        launchSingleTop = true
                    }
                }
                onNotificationRouteConsumed()
                true
            }
        } else {
            navController.navigate("notifications") {
                launchSingleTop = true
            }
            onNotificationRouteConsumed()
        }
    }

    if (notificationPermissionPrompt != NotificationPermissionPrompt.NONE) {
        NotificationPermissionDialog(
            state = notificationPermissionPrompt,
            onRequestPermission = onRequestNotificationPermission,
            onOpenSettings = onOpenNotificationSettings,
            onDismiss = onDismissNotificationPermissionPrompt
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomNav) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.Home, contentDescription = "Devices") },
                        label = { Text("Devices") },
                        selected = currentRoute == "device_list",
                        onClick = {
                            if (currentRoute != "device_list") {
                                navController.navigate("device_list") {
                                    popUpTo("device_list") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.Notifications, contentDescription = "Alerts") },
                        label = { Text("Alerts") },
                        selected = currentRoute == "notifications",
                        onClick = {
                            if (currentRoute != "notifications") {
                                navController.navigate("notifications") {
                                    popUpTo("device_list") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                        label = { Text("Settings") },
                        selected = currentRoute == "settings",
                        onClick = {
                            if (currentRoute != "settings") {
                                navController.navigate("settings") {
                                    popUpTo("device_list") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController, 
            startDestination = startDestination,
            modifier = Modifier.padding(innerPadding)
        ) {
        composable("login") {
            LoginScreen(
                onLoginSuccess = {
                    navController.navigate("device_list") {
                        popUpTo("login") { inclusive = true }
                    }
                }
            )
        }
        
        composable("device_list") {
            var sessionValidated by remember { mutableStateOf(false) }
            var uid by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(Unit) {
                if (AccountSession.refreshDurableState(auth) == DurableAccountState.ELIGIBLE) {
                    uid = auth.currentUser?.uid
                    sessionValidated = true
                } else {
                    navController.navigate("login") {
                        popUpTo("device_list") { inclusive = true }
                    }
                }
            }

            if (!sessionValidated) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) { androidx.compose.material3.CircularProgressIndicator() }
            } else if (uid != null) {
                val authenticatedUid = requireNotNull(uid)
                val deviceListViewModel: DeviceListViewModel = viewModel(
                    key = "device_list_$authenticatedUid",
                    factory = singleViewModelFactory { DeviceListViewModel(authenticatedUid, deviceRepository) }
                )
                val claimedDevices by deviceListViewModel.devices.collectAsState(initial = null)
                val hasUnreadNotifications by deviceListViewModel.hasUnreadNotifications.collectAsState(initial = false)

                if (claimedDevices == null) {
                    // Loading state
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        androidx.compose.material3.CircularProgressIndicator()
                    }
                } else {
                    DeviceListScreen(
                        devices = claimedDevices!!,
                        hasUnreadNotifications = hasUnreadNotifications,
                        onDeviceSelected = { deviceId ->
                            navController.navigate("dashboard/$deviceId")
                        },
                        onAddNewDevice = {
                            navController.navigate("provisioning")
                        },
                        onManageOwnership = { deviceId -> navController.navigate("device_ownership/$deviceId") }
                    )
                }
            } else {
                // If uid is null, fallback to login
                LaunchedEffect(Unit) {
                    navController.navigate("login") {
                        popUpTo("device_list") { inclusive = true }
                    }
                }
            }
        }
        
        composable("provisioning") {
            val viewModel: ProvisioningViewModel = viewModel(
                key = "provisioning",
                factory = singleViewModelFactory { ProvisioningViewModel(bleProvisioningClient, cloudStore) }
            )
            ProvisioningScreen(
                viewModel = viewModel,
                onProvisioningSuccess = {
                    navController.navigate("device_list") {
                        popUpTo("device_list") { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }
        
        composable("dashboard/{deviceId}") { backStackEntry ->
            val deviceId = backStackEntry.arguments?.getString("deviceId") ?: ""
            val viewModel: DashboardViewModel = viewModel(
                key = "dashboard_$deviceId",
                factory = singleViewModelFactory {
                    val firebaseRepo = com.smartflow.data.repository.FirebaseDeviceRepository(deviceId)
                    DashboardViewModel(firebaseRepo)
                }
            )
            DashboardScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                windowWidthSizeClass = windowWidthSizeClass
            )
        }

        composable("settings") {
            val viewModel: SettingsViewModel = viewModel(
                key = "settings",
                factory = singleViewModelFactory { SettingsViewModel(settingsRepository) }
            )
            SettingsScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onManageAccount = { navController.navigate("account") },
                onNotificationSettings = { navController.navigate("notification_settings") }
            )
        }

        composable("device_ownership/{deviceId}") { backStackEntry ->
            val deviceId = backStackEntry.arguments?.getString("deviceId") ?: return@composable
            DeviceOwnershipScreen(
                deviceId = deviceId,
                onStartTransfer = { recipientUid -> cloudStore.startOwnershipTransfer(deviceId, recipientUid) },
                onRelease = { cloudStore.releaseDevice(deviceId) },
                onCancelPairing = { cloudStore.cancelOwnershipPairing(deviceId) },
                onRequestWifiRecovery = { cloudStore.requestWifiReprovision(deviceId) },
                onOpenProvisioning = {
                    navController.navigate("provisioning") {
                        popUpTo("device_ownership/$deviceId") { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable("account") {
            AccountManagementScreen(
                accountLabel = auth.currentUser?.email ?: auth.currentUser?.uid.orEmpty(),
                onSignOut = {
                    auth.signOut()
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }
        
        composable("notifications") {
            val authenticatedUid = auth.currentUser?.uid
            if (authenticatedUid != null) {
                val viewModel: NotificationsViewModel = viewModel(
                    key = "notifications_$authenticatedUid",
                    factory = singleViewModelFactory { NotificationsViewModel(authenticatedUid, deviceRepository) }
                )
                NotificationsScreen(
                    viewModel = viewModel,
                    onNavigateSettings = { navController.navigate("notification_settings") },
                    onBack = { navController.popBackStack() }
                )
            }
        }

        composable("notification_settings") {
            val authenticatedUid = auth.currentUser?.uid
            if (authenticatedUid != null) {
                val viewModel: NotificationSettingsViewModel = viewModel(
                    key = "notification_settings_$authenticatedUid",
                    factory = singleViewModelFactory { NotificationSettingsViewModel(authenticatedUid, deviceRepository) }
                )
                NotificationSettingsScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() }
                )
            }
        }
        }
    }
}
