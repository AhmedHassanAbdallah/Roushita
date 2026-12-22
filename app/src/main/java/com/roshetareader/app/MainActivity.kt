package com.roshetareader.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.roshetareader.app.ui.RoshetaViewModel
import com.roshetareader.app.ui.components.FirstLaunchDisclaimerDialog
import com.roshetareader.app.ui.screens.CameraScreen
import com.roshetareader.app.ui.screens.DrugDetailScreen
import com.roshetareader.app.ui.screens.HistoryScreen
import com.roshetareader.app.ui.screens.HomeScreen
import com.roshetareader.app.ui.screens.ManualSearchScreen
import com.roshetareader.app.ui.screens.ResultsScreen
import com.roshetareader.app.ui.screens.SettingsScreen
import com.roshetareader.app.ui.theme.RoshetaReaderTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RoshetaReaderTheme {
                // Force Arabic RTL layout across all screens
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val navController = rememberNavController()
                    val vm: RoshetaViewModel = viewModel()
                    val uiState by vm.uiState.collectAsState()
                    val context = LocalContext.current

                    val galleryLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.PickVisualMedia()
                    ) { uri ->
                        if (uri != null) {
                            vm.analyzePrescriptionImage(uri)
                            navController.navigate("results") {
                                launchSingleTop = true
                            }
                        }
                    }

                    val cameraPermissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission()
                    ) { granted ->
                        if (granted) {
                            navController.navigate("camera")
                        } else {
                            Toast.makeText(
                                context,
                                "يرجى السماح بصلاحية الكاميرا لتصوير الروشتة.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }

                    if (uiState.showDisclaimerDialog) {
                        FirstLaunchDisclaimerDialog(onAccept = { vm.acceptDisclaimer() })
                    }

                    NavHost(navController = navController, startDestination = "home") {
                        composable("home") {
                            HomeScreen(
                                uiState = uiState,
                                onOpenCamera = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        navController.navigate("camera")
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                onPickFromGallery = {
                                    galleryLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onOpenManualSearch = { navController.navigate("search") },
                                onOpenHistory = { navController.navigate("history") },
                                onOpenSettings = { navController.navigate("settings") },
                                onSelectReadingMode = { mode -> vm.updateAiReadingMode(mode) },
                                onQuickSaveApiKey = { key ->
                                    vm.saveApiKey(key)
                                    vm.testApiKeyConnection(key)
                                    Toast.makeText(context, "تم حفظ مفتاح Gemini وجاري التحقق من الاتصال...", Toast.LENGTH_SHORT).show()
                                },
                                onRetryDb = { vm.initializeDatabase() }
                            )
                        }

                        composable("camera") {
                            CameraScreen(
                                onImageCaptured = { uri ->
                                    vm.analyzePrescriptionImage(uri)
                                    navController.navigate("results") {
                                        popUpTo("camera") { inclusive = true }
                                    }
                                },
                                onPickFromGallery = {
                                    galleryLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable("results") {
                            ResultsScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                                onOpenDrugDetails = { drug ->
                                    vm.selectDrugForDetails(drug)
                                    navController.navigate("details")
                                },
                                onRetryGeminiAnalysis = { vm.reanalyzeCurrentBitmapWithGemini() },
                                onRunUltraDeepMode = { hint ->
                                    vm.reanalyzeCurrentBitmapWithGemini(
                                        forceUltraDeep = true,
                                        userHintAr = hint
                                    )
                                },
                                onRotateImage90 = { vm.rotateCurrentImage90AndReanalyze() },
                                onSelectCandidateForLine = { lineIdx, candIdx ->
                                    vm.selectCandidateForLine(lineIdx, candIdx)
                                },
                                onSaveApiKeyAndAnalyze = { key ->
                                    vm.saveApiKey(key, autoRetryPendingBitmap = true)
                                },
                                onRunEmergencyOfflineFallback = { vm.runEmergencyOfflineFallback() },
                                onAddManualLine = { line -> vm.analyzeManualLine(line) },
                                onOpenManualSearch = { navController.navigate("search") },
                                onShareSummary = { vm.buildShareablePrescriptionSummary() }
                            )
                        }

                        composable("history") {
                            HistoryScreen(
                                uiState = uiState,
                                onOpenDrugById = { pid ->
                                    vm.openDrugDetailsById(pid) {
                                        navController.navigate("details")
                                    }
                                },
                                onDeleteRecord = { id -> vm.deleteHistoryRecord(id) },
                                onClearAll = { vm.clearAllHistory() },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable("details") {
                            val selected = uiState.selectedDrug
                            if (selected != null) {
                                DrugDetailScreen(
                                    drug = selected,
                                    controlledInfos = uiState.selectedDrugControlledInfo,
                                    alternatives = uiState.selectedDrugAlternatives,
                                    onBack = { navController.popBackStack() },
                                    onSelectAlternative = { alt -> vm.selectDrugForDetails(alt) }
                                )
                            }
                        }

                        composable("search") {
                            ManualSearchScreen(
                                uiState = uiState,
                                onQueryChange = { q -> vm.updateSearch(q) },
                                onToggleControlledOnly = { only -> vm.updateSearch(uiState.searchQuery, only) },
                                onOpenDrugDetails = { drug ->
                                    vm.selectDrugForDetails(drug)
                                    navController.navigate("details")
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable("settings") {
                            SettingsScreen(
                                uiState = uiState,
                                onSaveApiKey = { key -> vm.saveApiKey(key) },
                                onTestApiKey = { key -> vm.testApiKeyConnection(key) },
                                onSelectReadingMode = { mode -> vm.updateAiReadingMode(mode) },
                                onUpdateCustomModel = { model -> vm.updateCustomModelId(model) },
                                onRefreshModels = { vm.refreshAvailableModels() },
                                onToggleDualEnhancedVision = { enabled -> vm.updateDualEnhancedVision(enabled) },
                                onTogglePass2Verification = { enabled -> vm.updateEnablePass2Verification(enabled) },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
