package com.example

import androidx.compose.runtime.collectAsState
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.FirstLaunchPermissionsScreen
import com.example.ui.components.PermissionHelper
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ModelsScreen
import com.example.ui.screens.SessionsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.GGCodeTheme
import com.example.viewmodel.GGCodeViewModel

private const val ROUTE_SESSIONS = "sessions"
private const val ROUTE_CHAT = "chat"
private const val ROUTE_MODELS = "models"
private const val ROUTE_SETTINGS = "settings"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GGCodeApp()
        }
    }
}

@Composable
fun GGCodeApp(
    viewModel: GGCodeViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val localLlmState by viewModel.localLlmState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    var activeModelPath by remember { mutableStateOf("") }


    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    var showPermissionSetup by remember {
        mutableStateOf(PermissionHelper.shouldShowInitialSetup(context))
    }

    GGCodeTheme(
        themeMode = uiState.settings.themeMode,
        dynamicColor = uiState.settings.dynamicColor,
    ) {
        if (showPermissionSetup) {
            FirstLaunchPermissionsScreen(
                onContinue = { showPermissionSetup = false },
            )
        } else {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (currentRoute != ROUTE_CHAT) {
                    NavigationBar(
                        containerColor = Color(0xFF0A0C10),
                        contentColor = Color.White,
                    ) {
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_SESSIONS,
                            onClick = {
                                if (currentRoute != ROUTE_SESSIONS) {
                                    navController.navigate(ROUTE_SESSIONS) {
                                        popUpTo(ROUTE_SESSIONS) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                }
                            },
                            icon = { Icon(Icons.Outlined.Code, contentDescription = "Chats") },
                            label = { Text("Chats") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color(0xFF34D399),
                                selectedTextColor = Color(0xFF34D399),
                                indicatorColor = Color(0xFF0F2E22),
                                unselectedIconColor = Color(0xFF9CA3AF),
                                unselectedTextColor = Color(0xFF9CA3AF),
                            ),
                        )
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_MODELS,
                            onClick = {
                                if (currentRoute != ROUTE_MODELS) {
                                    navController.navigate(ROUTE_MODELS) {
                                        popUpTo(ROUTE_SESSIONS)
                                        launchSingleTop = true
                                    }
                                }
                            },
                            icon = { Icon(Icons.Outlined.Memory, contentDescription = "Models") },
                            label = { Text("Models") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color(0xFF34D399),
                                selectedTextColor = Color(0xFF34D399),
                                indicatorColor = Color(0xFF0F2E22),
                                unselectedIconColor = Color(0xFF9CA3AF),
                                unselectedTextColor = Color(0xFF9CA3AF),
                            ),
                        )
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_SETTINGS,
                            onClick = {
                                if (currentRoute != ROUTE_SETTINGS) {
                                    navController.navigate(ROUTE_SETTINGS) {
                                        popUpTo(ROUTE_SESSIONS)
                                        launchSingleTop = true
                                    }
                                }
                            },
                            icon = { Icon(Icons.Outlined.Settings, contentDescription = "Settings") },
                            label = { Text("Settings") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color(0xFF34D399),
                                selectedTextColor = Color(0xFF34D399),
                                indicatorColor = Color(0xFF0F2E22),
                                unselectedIconColor = Color(0xFF9CA3AF),
                                unselectedTextColor = Color(0xFF9CA3AF),
                            ),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = ROUTE_SESSIONS,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    composable(ROUTE_SESSIONS) {
                        SessionsScreen(
                            uiState = uiState,
                            localLlmState = localLlmState,
                            onOpenSession = { sessionId ->
                                viewModel.openSession(sessionId)
                                navController.navigate(ROUTE_CHAT)
                            },
                            onCreateSession = { name, path, copyFrom ->
                                viewModel.createSession(name, path, copyFrom)
                                navController.navigate(ROUTE_CHAT)
                            },
                            onDeleteSession = { viewModel.deleteSession(it) },
                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                            onStartLocalServer = { viewModel.startLocalLlmServer() },
                            onStopLocalServer = { viewModel.stopLocalLlmServer() },
                            onResolveFolderUri = { viewModel.resolveFolderTreeUri(it) },
                        )
                    }

                    composable(ROUTE_MODELS) {
                        ModelsScreen(
                            activeModelPath = activeModelPath,
                            onNavigateBack = { navController.popBackStack() },
                            onSelectAndStartModel = { path ->
                                activeModelPath = path
                                viewModel.selectLocalModelPath(path)
                                viewModel.startLocalLlmServer()
                            },
                        )
                    }

                    composable(ROUTE_CHAT) {
                        ChatScreen(
                            uiState = uiState,
                            localLlmState = localLlmState,
                            onNavigateBack = { navController.popBackStack() },
                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                            onSelectModel = { providerId, modelId ->
                                uiState.activeSessionId?.let { sessionId ->
                                    viewModel.updateSessionModel(sessionId, providerId, modelId)
                                }
                            },
                            onSelectReasoningEffort = { effort ->
                                uiState.activeSessionId?.let { sessionId ->
                                    viewModel.updateSessionReasoningEffort(sessionId, effort)
                                }
                            },
                            onToggleToolsEnabled = { enabled ->
                                uiState.activeSessionId?.let { sessionId ->
                                    viewModel.updateSessionToolsEnabled(sessionId, enabled)
                                }
                            },
                            onToggleGitHubMode = { enabled ->
                                uiState.activeSessionId?.let { sessionId ->
                                    viewModel.updateSessionGitHubMode(sessionId, enabled)
                                }
                            },
                            onSendMessage = { text, attachments -> viewModel.sendMessage(text, attachments) },
                            onStopGeneration = { viewModel.stopGeneration() },
                            onClearMessages = {
                                uiState.activeSessionId?.let { viewModel.clearSessionMessages(it) }
                            },
                            onDeleteMessage = { messageId ->
                                uiState.activeSessionId?.let { viewModel.deleteSessionMessage(it, messageId) }
                            },
                            onRemoveAttachment = { messageId, attachmentId ->
                                uiState.activeSessionId?.let { viewModel.removeAttachmentFromMessage(it, messageId, attachmentId) }
                            },
                            onApproveTool = { rememberRule ->
                                viewModel.approvePendingTool(rememberRule)
                            },
                            onDenyTool = { viewModel.denyPendingTool() },
                            onSaveCodeFile = { path, code -> viewModel.saveSingleFileToWorkspace(path, code) },
                            onSaveAllCodeFiles = { files -> viewModel.saveMultipleFilesToWorkspace(files) },
                            voiceState = viewModel.voiceState.collectAsState().value,
                            onStartVoiceInput = { viewModel.startVoiceInput() },
                            onStopVoiceInput = { viewModel.stopVoiceInput() },
                            onClearSpokenInput = { viewModel.clearSpokenInput() },
                            onToggleAutoSpeak = { viewModel.toggleAutoSpeak() },
                            onStopSpeaking = { viewModel.stopSpeaking() },
                            onSpeakMessage = { viewModel.speakMessage(it) },
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            uiState = uiState,
                            localLlmState = localLlmState,
                            isNativeBinaryInstalled = remember {
                                viewModel.isNativeLlamaBinaryInstalled()
                            },
                            onNavigateBack = { navController.popBackStack() },
                            onSelectLocalModelUri = { viewModel.selectLocalModelUri(it) },
                            onSelectLocalModelPath = { viewModel.selectLocalModelPath(it) },
                            onUpdateEngineParams = { port, ctx, threads, useVulkan, gpuLayers ->
                                viewModel.updateLocalEngineParams(port, ctx, threads, useVulkan, gpuLayers)
                            },
                            onStartLocalServer = { viewModel.startLocalLlmServer() },
                            onStopLocalServer = { viewModel.stopLocalLlmServer() },
                            onSaveProvider = { viewModel.addOrUpdateProvider(it) },
                            onDeleteProvider = { viewModel.deleteProvider(it) },
                            onToggleProvider = { id, enabled ->
                                viewModel.toggleProviderEnabled(id, enabled)
                            },
                            onMoveProviderPriority = { id, moveUp ->
                                viewModel.moveProviderPriority(id, moveUp)
                            },
                            onFetchModels = { viewModel.fetchModelsForProvider(it) },
                            onToggleAutoFallback = { viewModel.updateAutoFallback(it) },
                            onExportBackupUri = { viewModel.exportBackupToUri(it) },
                            onImportBackupUri = { viewModel.importBackupFromUri(it) },
                            onShareBackup = {
                                viewModel.createShareBackupIntent()?.let { shareIntent ->
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, "Share GG Code Backup"),
                                    )
                                }
                            },
                            onToggleAutoApproveAll = { viewModel.updateAutoApproveAll(it) },
                            onAddPermissionRule = { viewModel.addOrUpdatePermissionRule(it) },
                            onTogglePermissionRule = { id, enabled ->
                                viewModel.togglePermissionRule(id, enabled)
                            },
                            onDeletePermissionRule = { viewModel.deletePermissionRule(it) },
                            onClearExtraPermissionRules = { viewModel.clearExtraPermissionRules() },
                            onResetDefaultPermissionRules = { viewModel.resetDefaultPermissionRules() },
                            onSaveSkill = { viewModel.addOrUpdateSkill(it) },
                            onToggleSkill = { id, enabled -> viewModel.toggleSkill(id, enabled) },
                            onDeleteSkill = { viewModel.deleteSkill(it) },
                            onRefreshProjectSkills = { viewModel.refreshProjectSkills() },
                            onSaveCommand = { viewModel.addOrUpdateCustomCommand(it) },
                            onDeleteCommand = { viewModel.deleteCustomCommand(it) },
                            onSaveMcpServer = { viewModel.addOrUpdateMcpServer(it) },
                            onToggleMcpServer = { id, enabled ->
                                viewModel.toggleMcpServer(id, enabled)
                            },
                            onDeleteMcpServer = { viewModel.deleteMcpServer(it) },
                            onUpdateThemeMode = { viewModel.updateThemeMode(it) },
                            onUpdateDynamicColor = { viewModel.updateDynamicColor(it) },
                        )
                    }
                }
            }
        }
            }
}
}
