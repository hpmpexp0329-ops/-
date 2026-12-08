package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.projection.MediaProjectionManager
import android.net.Uri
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AgentRunState
import com.example.service.ScreenCaptureService
import com.example.ui.ApexViewModel
import com.example.ui.screens.ArmoryAndBrainScreen
import com.example.ui.screens.LiveControlScreen
import com.example.ui.screens.SimulationScreen
import com.example.ui.screens.VisionStudioScreen
import com.example.ui.theme.ApexPilotTheme
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.ThreatCoral
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppTab(
    val title: String,
    val icon: ImageVector,
    val testTag: String
) {
    LIVE_CONTROL("실시간 제어", Icons.Default.Radar, "nav_live_control"),
    SIMULATION("가상 훈련", Icons.Default.Gamepad, "nav_simulation"),
    VISION_STUDIO("객체 인식", Icons.Default.CenterFocusStrong, "nav_vision_studio"),
    ARMORY_BRAIN("AI·무기", Icons.Default.Psychology, "nav_armory_brain")
}

class MainActivity : ComponentActivity() {
    private val viewModel: ApexViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ApexPilotTheme {
                ApexPilotRoot(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun ApexPilotRoot(viewModel: ApexViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val brain by viewModel.brain.collectAsStateWithLifecycle()
    val episodes by viewModel.recentEpisodes.collectAsStateWithLifecycle()
    val weapons by viewModel.weapons.collectAsStateWithLifecycle()
    val synergies by viewModel.synergies.collectAsStateWithLifecycle()
    val profiles by viewModel.objectProfiles.collectAsStateWithLifecycle()
    val liveTelemetry by viewModel.liveTelemetry.collectAsStateWithLifecycle()
    val controlConfig by viewModel.controlConfig.collectAsStateWithLifecycle()
    val simSnapshot by viewModel.simSnapshot.collectAsStateWithLifecycle()
    val turboState by viewModel.turboState.collectAsStateWithLifecycle()
    val screenshotState by viewModel.screenshotState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusBannerMessage.collectAsStateWithLifecycle()

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var accessibilityEnabled by remember { mutableStateOf(viewModel.isAccessibilityEnabled()) }

    val needsNotifPerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun checkNotifGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    // Refresh permission states whenever user returns from Settings
    LaunchedEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityEnabled = viewModel.isAccessibilityEnabled()
                viewModel.refreshSystemPermissionStates(checkNotifGranted())
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    // Back navigation returns from secondary tabs to Live Control tab
    BackHandler(enabled = selectedTabIndex != 0) {
        selectedTabIndex = 0
    }

    // Notification Permission Launcher
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemPermissionStates(granted)
    }

    // MediaProjection Screen Capture Launcher
    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val svcIntent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START_CAPTURE
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, result.data)
            }
            ContextCompat.startForegroundService(context, svcIntent)
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("화면 캡처 권한이 거부되었습니다.")
            }
        }
    }

    // Zero-permission Photo Picker for Vision Studio screenshot calibration
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val bmp = decodeScaledBitmap(context, uri)
                if (bmp != null) {
                    viewModel.loadScreenshotForCalibration(bmp)
                } else {
                    snackbarHostState.showSnackbar("이미지를 불러올 수 없습니다.")
                }
            }
        }
    }

    // SAF JSON Backup Export & Import
    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val json = viewModel.exportBrainJson()
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        }
                        true
                    }.getOrDefault(false)
                }
                snackbarHostState.showSnackbar(
                    if (ok) "AI 학습 데이터를 저장했습니다." else "파일 저장에 실패했습니다."
                )
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (text != null) {
                    viewModel.importBrainJson(text)
                }
            }
        }
    }

    val currentTab = AppTab.entries[selectedTabIndex.coerceIn(0, AppTab.entries.lastIndex)]
    val showGlobalEmergencyFab = liveTelemetry.runState == AgentRunState.RUNNING_LIVE ||
        liveTelemetry.mediaProjectionActive

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (showGlobalEmergencyFab && currentTab != AppTab.LIVE_CONTROL) {
                    ExtendedFloatingActionButton(
                        onClick = { viewModel.emergencyStop("빠른 긴급 중지 버튼") },
                        containerColor = ThreatCoral,
                        contentColor = Color.White,
                        icon = { Icon(Icons.Default.Stop, contentDescription = "긴급 중지") },
                        text = { Text("긴급 중지") },
                        modifier = Modifier.testTag("global_emergency_fab")
                    )
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = SlateSurface) {
                        AppTab.entries.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = selectedTabIndex == idx,
                                onClick = { selectedTabIndex = idx },
                                icon = { Icon(tab.icon, contentDescription = tab.title) },
                                label = { Text(tab.title, maxLines = 1) },
                                modifier = Modifier.testTag(tab.testTag)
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
                if (useRail) {
                    NavigationRail(
                        containerColor = SlateSurface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        AppTab.entries.forEachIndexed { idx, tab ->
                            NavigationRailItem(
                                selected = selectedTabIndex == idx,
                                onClick = { selectedTabIndex = idx },
                                icon = { Icon(tab.icon, contentDescription = tab.title) },
                                label = { Text(tab.title) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        AppTab.LIVE_CONTROL -> LiveControlScreen(
                            telemetry = liveTelemetry,
                            config = controlConfig,
                            accessibilityEnabled = accessibilityEnabled,
                            needsNotificationPermission = needsNotifPerm,
                            onRequestAccessibilitySettings = {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            },
                            onRequestMediaProjection = {
                                val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
                            },
                            onStopMediaProjection = {
                                context.startService(
                                    Intent(context, ScreenCaptureService::class.java).apply {
                                        action = ScreenCaptureService.ACTION_STOP_CAPTURE
                                    }
                                )
                            },
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onStartOrPause = {
                                if (liveTelemetry.runState == AgentRunState.RUNNING_LIVE) {
                                    viewModel.pauseLiveAutomation()
                                } else {
                                    viewModel.startLiveAutomation()
                                }
                            },
                            onEmergencyStop = {
                                viewModel.emergencyStop("메인 제어 화면 긴급 중지")
                            },
                            onClearEmergency = {
                                viewModel.clearEmergencyState()
                            },
                            onUpdateConfig = viewModel::updateControlConfig
                        )

                        AppTab.SIMULATION -> SimulationScreen(
                            snapshot = simSnapshot,
                            brain = brain,
                            turboState = turboState,
                            onStartOrPause = {
                                if (simSnapshot.isRunning) {
                                    viewModel.pauseSimulation()
                                } else {
                                    viewModel.startOrResumeSimulation()
                                }
                            },
                            onReset = viewModel::resetSimulation,
                            onToggleAutopilot = viewModel::toggleSimAutopilot,
                            onSelectSpeed = viewModel::setSimSpeedMultiplier,
                            onManualDrag = viewModel::setManualMoveDirection,
                            onChooseLevelUpOffer = viewModel::chooseSimLevelUpOffer,
                            onRunTurboTraining = viewModel::runTurboTraining
                        )

                        AppTab.VISION_STUDIO -> VisionStudioScreen(
                            profiles = profiles,
                            screenshotState = screenshotState,
                            onPickScreenshot = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onSampleScreenshotPoint = viewModel::sampleScreenshotColorAt,
                            onReanalyzeScreenshot = viewModel::reanalyzeLoadedScreenshot,
                            onAddProfile = viewModel::addCustomObjectProfile,
                            onToggleProfile = viewModel::toggleProfileEnabled,
                            onDeleteProfile = viewModel::deleteObjectProfile
                        )

                        AppTab.ARMORY_BRAIN -> ArmoryAndBrainScreen(
                            brain = brain,
                            episodes = episodes,
                            weapons = weapons,
                            synergies = synergies,
                            onUpdatePolicy = viewModel::updateBrainPolicyManually,
                            onAddCustomWeapon = viewModel::addCustomWeapon,
                            onAddWeaponSynergy = viewModel::addWeaponSynergy,
                            onExportJson = { exportJsonLauncher.launch("apexpilot_brain_backup.json") },
                            onImportJson = { importJsonLauncher.launch(arrayOf("application/json")) },
                            onResetBrain = viewModel::resetAllLearning
                        )
                    }
                }
            }
        }
    }
}

private suspend fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val src = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxDim = maxOf(info.size.width, info.size.height)
                    if (maxDim > 960) {
                        val scale = 960f / maxDim
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(100),
                            (info.size.height * scale).toInt().coerceAtLeast(100)
                        )
                    }
                }
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
            raw?.let {
                if (it.config != Bitmap.Config.ARGB_8888) {
                    it.copy(Bitmap.Config.ARGB_8888, false)
                } else it
            }
        }.getOrNull()
    }
