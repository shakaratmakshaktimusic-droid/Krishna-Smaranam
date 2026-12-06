package com.example

import android.Manifest
import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Rule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ModelStage
import com.example.service.GuardDeviceAdminReceiver
import com.example.service.LocalDnsVpnService
import com.example.service.ScreenCaptureMonitorService
import com.example.ui.AiEngineScreen
import com.example.ui.DiagnosticsScreen
import com.example.ui.GuardViewModel
import com.example.ui.RulesScreen
import com.example.ui.StatusScreen
import com.example.ui.theme.AIContentGuardTheme

enum class GuardTab(
    val titleRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    STATUS(R.string.tab_status, Icons.Filled.Shield, Icons.Outlined.Shield, "nav_tab_status"),
    AI_ENGINE(R.string.tab_ai, Icons.Filled.Memory, Icons.Outlined.Memory, "nav_tab_ai"),
    RULES(R.string.tab_rules, Icons.Filled.Rule, Icons.Outlined.Rule, "nav_tab_rules"),
    DIAGNOSTICS(R.string.tab_diagnostics, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_tab_settings")
}

class MainActivity : ComponentActivity() {

    private val viewModel: GuardViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AIContentGuardTheme {
                GuardAppShell(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemState()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuardAppShell(viewModel: GuardViewModel) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(GuardTab.STATUS) }
    var pendingModelImportStage by rememberSaveable { mutableStateOf(ModelStage.STAGE1_FAST_VISUAL.name) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Return to Status tab on back press from secondary tabs
    BackHandler(enabled = currentTab != GuardTab.STATUS) {
        currentTab = GuardTab.STATUS
    }

    LaunchedEffect(state.statusBannerMessage) {
        val msg = state.statusBannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    // Real Android permission and consent launchers (zero secret bypassing)
    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshSystemState()
    }

    val deviceAdminLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshSystemState()
    }

    val vpnConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            LocalDnsVpnService.start(context)
        }
        viewModel.refreshSystemState()
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ScreenCaptureMonitorService.start(context, result.resultCode, data)
        }
        viewModel.refreshSystemState()
    }

    val modelFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val stage = runCatching { ModelStage.valueOf(pendingModelImportStage) }
                .getOrDefault(ModelStage.STAGE1_FAST_VISUAL)
            viewModel.importLocalLiteRtModel(stage, uri)
        }
    }

    // Zero-permission Android Photo Picker for on-device image inspection self-test
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.runOnDeviceImageSelfTest(uri)
        }
    }

    val openAccessibility: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    val requestDeviceAdmin: () -> Unit = {
        val adminComponent = ComponentName(context, GuardDeviceAdminReceiver::class.java)
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                context.getString(R.string.device_admin_description)
            )
        }
        deviceAdminLauncher.launch(intent)
    }

    val requestNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.refreshSystemState()
        }
    }

    val openMediaListenerSettings: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    val toggleVpn: (Boolean) -> Unit = { enable ->
        if (enable) {
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent != null) {
                vpnConsentLauncher.launch(prepareIntent)
            } else {
                LocalDnsVpnService.start(context)
            }
        } else {
            LocalDnsVpnService.stop(context)
        }
    }

    val toggleScreenCapture: (Boolean) -> Unit = { enable ->
        if (enable) {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            val captureIntent = mgr?.createScreenCaptureIntent()
            if (captureIntent != null) {
                mediaProjectionLauncher.launch(captureIntent)
            }
        } else {
            ScreenCaptureMonitorService.stop(context)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        GuardTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.titleRes)
                                    )
                                },
                                label = { Text(stringResource(tab.titleRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        GuardTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.titleRes)
                                    )
                                },
                                label = { Text(stringResource(tab.titleRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                    ) {
                        when (currentTab) {
                            GuardTab.STATUS -> StatusScreen(
                                state = state,
                                onToggleProtection = viewModel::setProtectionEnabled,
                                onOpenAccessibilitySettings = openAccessibility,
                                onRequestDeviceAdmin = requestDeviceAdmin,
                                onRequestNotificationPermission = requestNotifications,
                                onOpenMediaListenerSettings = openMediaListenerSettings,
                                onToggleLocalDnsVpn = toggleVpn,
                                onToggleScreenCapture = toggleScreenCapture,
                                onTestRealDeviceLock = viewModel::triggerExplicitLockSelfTest,
                                onRefreshPermissions = viewModel::refreshSystemState
                            )
                            GuardTab.AI_ENGINE -> AiEngineScreen(
                                state = state,
                                onImportModel = { stage ->
                                    pendingModelImportStage = stage.name
                                    modelFilePickerLauncher.launch(arrayOf("*/*"))
                                },
                                onRunTextSelfTest = viewModel::runTextAndUrlSelfTest,
                                onPickImageSelfTest = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            )
                            GuardTab.RULES -> RulesScreen(
                                state = state,
                                onAddDomain = viewModel::addCustomDomain,
                                onToggleDomain = viewModel::toggleDomain,
                                onDeleteDomain = viewModel::deleteCustomDomain,
                                onAddPackageRule = viewModel::addCustomPackageRule,
                                onTogglePackageRule = viewModel::togglePackageRule,
                                onDeletePackageRule = viewModel::deleteCustomPackageRule,
                                onVerifyBlocklistsNow = viewModel::runLocalIntegrityVerification
                            )
                            GuardTab.DIAGNOSTICS -> DiagnosticsScreen(
                                state = state,
                                onUpdateLockPolicies = viewModel::updateLockPolicies,
                                onUpdateStrictFailClosed = viewModel::setStrictFailClosed,
                                onUpdatePlatformRules = viewModel::updatePlatformRules,
                                onSelectPerformanceProfile = viewModel::setPerformanceProfile,
                                onClearIncidentLogs = viewModel::clearIncidentLogs
                            )
                        }
                    }
                }
            }
        }
    }
}
