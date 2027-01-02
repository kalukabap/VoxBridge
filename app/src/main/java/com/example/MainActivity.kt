package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.KeyboardVoice
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.model.ThemeMode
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

private data class TopNavTab(
    val routeKey: String,
    val route: Any,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VoxBridgeApp()
        }
    }
}

@Composable
fun VoxBridgeApp(vm: VoxBridgeViewModel = viewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val darkTheme = when (state.settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    VoxBridgeTheme(darkTheme = darkTheme) {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val navController = rememberNavController()
        val snackbarHostState = remember { SnackbarHostState() }

        LaunchedEffect(state.snackbarMessage) {
            val msg = state.snackbarMessage ?: return@LaunchedEffect
            snackbarHostState.showSnackbar(msg)
            vm.consumeSnackbar()
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    vm.refreshPermissionsAndStatus()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        val micLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { vm.refreshPermissionsAndStatus() }

        val notifLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { vm.refreshPermissionsAndStatus() }

        val navTabs = remember {
            listOf(
                TopNavTab("DashboardRoute", DashboardRoute, "Home", Icons.Filled.Dashboard, "nav_dashboard"),
                TopNavTab("WorkspaceRoute", WorkspaceRoute, "Voice", Icons.Filled.KeyboardVoice, "nav_workspace"),
                TopNavTab("AudioFileRoute", AudioFileRoute, "Files", Icons.Filled.AudioFile, "nav_files"),
                TopNavTab("ModelsRoute", ModelsRoute, "Models", Icons.Filled.FolderZip, "nav_models"),
                TopNavTab("SettingsRoute", SettingsRoute, "Settings", Icons.Filled.Settings, "nav_settings")
            )
        }

        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route.orEmpty()
        val useRail = LocalConfiguration.current.screenWidthDp >= 720

        val navigateTop: (Any) -> Unit = { destination ->
            navController.navigate(destination) {
                popUpTo(DashboardRoute) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            // Preserve system bar / display cutout insets so tabs never overlap the Android status bar
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        navTabs.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute.contains(tab.routeKey),
                                onClick = { navigateTop(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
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
                    NavigationRail {
                        navTabs.forEach { tab ->
                            NavigationRailItem(
                                selected = currentRoute.contains(tab.routeKey),
                                onClick = { navigateTop(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = DashboardRoute
                    ) {
                        composable<DashboardRoute> {
                            DashboardScreen(
                                state = state,
                                onOpenTool = { id ->
                                    when (id) {
                                        "voice_workspace" -> navigateTop(WorkspaceRoute)
                                        "overlay_ime" -> navController.navigate(OverlayImeRoute)
                                        "audio_file" -> navigateTop(AudioFileRoute)
                                        "model_manager" -> navigateTop(ModelsRoute)
                                    }
                                },
                                onToggleFavorite = vm::toggleFavoriteTool,
                                onStartOverlay = vm::startFloatingOverlay,
                                onStopOverlay = vm::stopFloatingOverlay,
                                onOpenModels = { navigateTop(ModelsRoute) },
                                onOpenNativeGuide = { navController.navigate(NativeGuideRoute) }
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
                                onExportTxtUri = { uri ->
                                    vm.writeExportToUri(uri, asSrt = false, fromFileScreen = false)
                                },
                                onShareTxt = {
                                    vm.shareExportIntent(asSrt = false, fromFileScreen = false)?.let { intent ->
                                        context.startActivity(Intent.createChooser(intent, "Share Transcript"))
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
                                        context.startActivity(Intent.createChooser(intent, "Share Export"))
                                    }
                                },
                                onOpenModels = { navigateTop(ModelsRoute) },
                                onOpenNativeGuide = { navController.navigate(NativeGuideRoute) }
                            )
                        }

                        composable<ModelsRoute> {
                            ModelManagerScreen(
                                state = state,
                                onAutoSetup = vm::setupCoreAndSelectedModels,
                                onSyncCatalog = vm::syncRemoteCatalog,
                                onImportPackUri = vm::importPackFromUri,
                                onDownloadPack = vm::downloadCatalogPack,
                                onCancelDownload = vm::cancelPackDownload,
                                onDismissPackError = vm::dismissPackError,
                                onDeletePack = vm::deleteInstalledPack,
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
