package com.example

import android.Manifest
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.navigation.AudioFileRoute
import com.example.ui.navigation.DashboardRoute
import com.example.ui.navigation.ModelsRoute
import com.example.ui.navigation.NativeGuideRoute
import com.example.ui.navigation.OverlayImeRoute
import com.example.ui.navigation.SettingsRoute
import com.example.ui.navigation.WorkspaceRoute
import com.example.ui.screens.AudioFileScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ModelManagerScreen
import com.example.ui.screens.NativeGuideScreen
import com.example.ui.screens.OverlayImeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceWorkspaceScreen
import com.example.ui.theme.VoxBridgeTheme
import com.example.ui.viewmodel.VoxBridgeViewModel

private data class TopNavItem(
    val label: String,
    val icon: ImageVector,
    val route: Any,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: VoxBridgeViewModel = viewModel()
            val state by vm.uiState.collectAsStateWithLifecycle()

            VoxBridgeTheme(themeMode = state.settings.themeMode) {
                VoxBridgeAppShell(vm = vm)
            }
        }
    }
}

@Composable
fun VoxBridgeAppShell(vm: VoxBridgeViewModel) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.refreshPermissionsAndStatus()
        if (granted) {
            vm.toggleVoiceTyping(insertIntoIme = false)
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        vm.refreshPermissionsAndStatus()
    }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.consumeSnackbar()
        }
    }

    val topItems = remember {
        listOf(
            TopNavItem("Home", Icons.Filled.Dashboard, DashboardRoute, "nav_home"),
            TopNavItem("Voice", Icons.Filled.Mic, WorkspaceRoute, "nav_voice"),
            TopNavItem("Pill/KB", Icons.Filled.Keyboard, OverlayImeRoute, "nav_pill_kb"),
            TopNavItem("Audio", Icons.Filled.AudioFile, AudioFileRoute, "nav_audio"),
            TopNavItem("Models", Icons.Filled.Storage, ModelsRoute, "nav_models")
        )
    }

    fun navigateTop(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        topItems.forEach { item ->
                            val selected = backStackEntry?.destination?.hasRoute(item.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTop(item.route) },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag)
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
                    NavigationRail {
                        topItems.forEach { item ->
                            val selected = backStackEntry?.destination?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTop(item.route) },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = DashboardRoute
                    ) {
                        composable<DashboardRoute> {
                            DashboardScreen(
                                state = state,
                                onNavigateTool = { toolId ->
                                    when (toolId) {
                                        "voice_workspace" -> navigateTop(WorkspaceRoute)
                                        "overlay_ime" -> navigateTop(OverlayImeRoute)
                                        "audio_file" -> navigateTop(AudioFileRoute)
                                        "model_manager" -> navigateTop(ModelsRoute)
                                    }
                                },
                                onOpenSettings = { navController.navigate(SettingsRoute) },
                                onOpenModels = { navigateTop(ModelsRoute) },
                                onOpenNativeGuide = { navController.navigate(NativeGuideRoute) },
                                onToggleFavorite = vm::toggleFavoriteTool,
                                onToggleFloatingPill = {
                                    if (state.isOverlayRunning) vm.stopFloatingOverlay()
                                    else if (!state.permissionState.microphoneGranted) {
                                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        vm.startFloatingOverlay()
                                    }
                                },
                                onRequestMicAndDictate = {
                                    navigateTop(WorkspaceRoute)
                                }
                            )
                        }

                        composable<WorkspaceRoute> {
                            VoiceWorkspaceScreen(
                                state = state,
                                onToggleMic = {
                                    if (!state.permissionState.microphoneGranted) {
                                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        vm.toggleVoiceTyping(insertIntoIme = false)
                                    }
                                },
                                onSetInputLangs = vm::setInputLanguages,
                                onSelectTargetLang = vm::setFixedTargetLanguage,
                                onDownloadMlKitModel = vm::downloadMlKitModel,
                                onToggleTranslation = vm::setEnableTranslation,
                                onAddManualText = vm::addManualTextToWorkspace,
                                onEditSegment = vm::editWorkspaceSegment,
                                onRetranslateAll = vm::retranslateAllWorkspace,
                                onCopyText = vm::copyText,
                                onInsertIntoEditor = vm::insertTextIntoActiveEditor,
                                onClearWorkspace = vm::clearWorkspace,
                                onExportTxtUri = { uri -> vm.writeExportToUri(uri, asSrt = false, fromFileScreen = false) },
                                onShareTxt = {
                                    vm.shareExportIntent(asSrt = false, fromFileScreen = false)?.let { intent ->
                                        context.startActivity(android.content.Intent.createChooser(intent, "Share Transcript"))
                                    }
                                },
                                onOpenModels = { navigateTop(ModelsRoute) },
                                onOpenNativeGuide = { navController.navigate(NativeGuideRoute) }
                            )
                        }

                        composable<AudioFileRoute> {
                            AudioFileScreen(
                                state = state,
                                onTranscribeFile = vm::transcribeAudioFile,
                                onEditSegment = vm::editFileSegment,
                                onCopyText = vm::copyText,
                                onInsertIntoEditor = vm::insertTextIntoActiveEditor,
                                onExportFileUri = { uri, asSrt ->
                                    vm.writeExportToUri(uri, asSrt = asSrt, fromFileScreen = true)
                                },
                                onShareFile = { asSrt ->
                                    vm.shareExportIntent(asSrt = asSrt, fromFileScreen = true)?.let { intent ->
                                        context.startActivity(android.content.Intent.createChooser(intent, "Share Export"))
                                    }
                                },
                                onOpenModels = { navigateTop(ModelsRoute) },
                                onOpenNativeGuide = { navController.navigate(NativeGuideRoute) }
                            )
                        }

                        composable<ModelsRoute> {
                            ModelManagerScreen(
                                state = state,
                                onImportUri = vm::importPackFromUri,
                                onSyncCatalog = vm::syncRemoteCatalog,
                                onAutoSetupModels = vm::setupCoreAndSelectedModels,
                                onDownloadCatalogPack = vm::downloadCatalogPack,
                                onDismissPackError = vm::dismissPackError,
                                onDeleteInstalledPack = vm::deleteInstalledPack,
                                onDownloadMlKit = vm::downloadMlKitModel,
                                onDeleteMlKit = vm::deleteMlKitModel,
                                onOpenNativeGuide = { navController.navigate(NativeGuideRoute) }
                            )
                        }

                        composable<OverlayImeRoute> {
                            OverlayImeScreen(
                                state = state,
                                onRequestMicPermission = {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onRequestNotifPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        vm.refreshPermissionsAndStatus()
                                    }
                                },
                                onRefreshPermissions = vm::refreshPermissionsAndStatus,
                                onToggleOverlay = {
                                    if (state.isOverlayRunning) vm.stopFloatingOverlay()
                                    else vm.startFloatingOverlay()
                                },
                                onSelectFloatingMode = vm::setFloatingMicMode,
                                onToggleAutoInsert = vm::setAutoInsertViaIme,
                                onToggleCompact = vm::setFloatingPillCompact,
                                onPillOpacityChange = vm::setFloatingPillOpacity
                            )
                        }

                        composable<SettingsRoute> {
                            SettingsScreen(
                                state = state,
                                onSetThemeMode = vm::setThemeMode,
                                onSetPerformanceProfile = vm::setPerformanceProfile,
                                onSetInputLanguages = vm::setInputLanguages,
                                onSelectTargetLanguage = vm::setFixedTargetLanguage,
                                onDownloadMlKitModel = vm::downloadMlKitModel,
                                onSetTinyPar = vm::setEnableTinyPar,
                                onSetSaveHistory = vm::setSaveLocalHistory,
                                onClearHistory = vm::clearHistory,
                                onOpenNativeGuide = { navController.navigate(NativeGuideRoute) }
                            )
                        }

                        composable<NativeGuideRoute> {
                            NativeGuideScreen(onBack = { navController.popBackStack() })
                        }
                    }
                }
            }
        }
    }
}
