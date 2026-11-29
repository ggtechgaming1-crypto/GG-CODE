package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.SessionsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.GGCodeTheme
import com.example.viewmodel.GGCodeViewModel

private const val ROUTE_SESSIONS = "sessions"
private const val ROUTE_CHAT = "chat"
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

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    GGCodeTheme(
        themeMode = uiState.settings.themeMode,
        dynamicColor = uiState.settings.dynamicColor,
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        ) { _ ->
            Box(modifier = Modifier.fillMaxSize()) {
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
                            onSendMessage = { viewModel.sendMessage(it) },
                            onStopGeneration = { viewModel.stopGeneration() },
                            onClearMessages = {
                                uiState.activeSessionId?.let { viewModel.clearSessionMessages(it) }
                            },
                            onApproveTool = { rememberRule ->
                                viewModel.approvePendingTool(rememberRule)
                            },
                            onDenyTool = { viewModel.denyPendingTool() },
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
                            onUpdateEngineParams = { port, ctx, threads ->
                                viewModel.updateLocalEngineParams(port, ctx, threads)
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
