package com.cosmasbio.mark1.ui

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.Modifier
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.data.local.PersonListRow
import com.cosmasbio.mark1.data.local.ReaderPreferences
import com.cosmasbio.mark1.model.CaptureResult
import com.cosmasbio.mark1.model.PersonInfo
import kotlinx.coroutines.launch
import com.cosmasbio.mark1.ui.screens.AddDiagnosisDetailsScreen
import com.cosmasbio.mark1.ui.screens.DiagnosisDetailsInput
import com.cosmasbio.mark1.ui.screens.AppInitScreen
import com.cosmasbio.mark1.ui.screens.DiagnosisManagementScreen
import com.cosmasbio.mark1.ui.screens.DiagnosisReportScreen
import com.cosmasbio.mark1.ui.screens.GrayScaleResultScreen
import com.cosmasbio.mark1.ui.screens.HomeScreen
import com.cosmasbio.mark1.ui.screens.KitDetailsScreen
import com.cosmasbio.mark1.ui.screens.InsertSampleScreen
import com.cosmasbio.mark1.ui.screens.NearbyDoctorsScreen
import com.cosmasbio.mark1.ui.screens.TestInfoScreen
import com.cosmasbio.mark1.ui.screens.ConnectDeviceScreen
import com.cosmasbio.mark1.ui.screens.DiagnoseScreen
import com.cosmasbio.mark1.ui.screens.DiagnosisProfile
import com.cosmasbio.mark1.ui.screens.ReadingReportRoute
import com.cosmasbio.mark1.ui.screens.KitInputScreen
import com.cosmasbio.mark1.ui.screens.ScanScreen
import com.cosmasbio.mark1.ui.screens.AnalysisProgressScreen
import com.cosmasbio.mark1.ui.screens.ReportResultScreen
import com.cosmasbio.mark1.ui.screens.IntroScreen
import com.cosmasbio.mark1.ui.screens.LoginScreen
import com.cosmasbio.mark1.ui.screens.rememberBiometricLoginController
import com.cosmasbio.mark1.ui.screens.MenuScreen
import com.cosmasbio.mark1.ui.screens.NotificationsScreen
import com.cosmasbio.mark1.ui.screens.PostTestActionScreen
import com.cosmasbio.mark1.ui.screens.ProductsScreen
import com.cosmasbio.mark1.ui.screens.ReaderInfoScreen
import com.cosmasbio.mark1.ui.screens.ReaderNameScreen
import com.cosmasbio.mark1.ui.screens.ReaderSettingsScreen
import com.cosmasbio.mark1.ui.screens.SaveCompleteScreen

@Composable
fun Mark1App(
    viewModel: Mark1ViewModel = viewModel(),
) {
    val navController = rememberNavController()
    val offlineDemo = BuildConfig.OFFLINE_DEMO
    // [임시] SKIP_LOGIN_AND_UPLOAD 가 켜져 있으면 인트로 · 로그인 없이 홈으로 시작한다(gradle.properties 의 skipLoginAndUpload).
    val startDestination = if (offlineDemo || BuildConfig.SKIP_LOGIN_AND_UPLOAD) "home" else "intro"
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun openDemoHome() {
        navController.navigate("home") {
            popUpTo(navController.graph.id) { inclusive = true }
            launchSingleTop = true
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { snackbarHostState.showSnackbar(it) }
    }

    LaunchedEffect(Unit) {
        viewModel.captureResults.collect {
            // 기존 GIST 테스트 경로(insertSample)에서만 원본 결과 화면으로 이동한다.
            // 진단 플로우는 analysisProgress 화면이 직접 다음 화면을 결정한다.
            if (navController.currentDestination?.route == "insertSample") {
                navController.navigate("result")
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // [임시 숨김] 오프라인 데모 빌드 상단의 안내 줄("DEMO · 기기 없는 화면 테스트 · 실제 검사 아님"). 화면 전체를 아래로 밀어
        // 시안과 위치가 어긋나서 뺐다. 다시 쓰려면 아래 줄의 주석을 풀고, NavHost 의 padding 도 같이 되돌린다.
        // topBar = { if (com.cosmasbio.mark1.BuildConfig.OFFLINE_DEMO) Text("DEMO · 기기 없는 화면 테스트 · 실제 검사 아님", modifier = Modifier.statusBarsPadding()) }
    ) { demoPadding ->
        NavHost(
            // modifier = if (com.cosmasbio.mark1.BuildConfig.OFFLINE_DEMO) Modifier.padding(demoPadding) else Modifier,
            modifier = Modifier,
            navController = navController,
//            startDestination = if (uiState.loading) "init" else "home",
            startDestination = startDestination,
        ) {
            composable("intro") {
                if (offlineDemo) {
                    LaunchedEffect(Unit) { openDemoHome() }
                    return@composable
                }
                IntroScreen(
                    onLogin = { navController.navigate("login") },
                )
            }

            composable("login") {
                if (offlineDemo) {
                    LaunchedEffect(Unit) { openDemoHome() }
                    return@composable
                }
                val loginState by viewModel.loginState.collectAsState()
                val biometric = rememberBiometricLoginController()

                val recentEmails by viewModel.recentEmails.collectAsState()

                LoginScreen(
                    uiState = loginState,
                    recentEmails = recentEmails,
                    onRemoveRecentEmail = viewModel::removeRecentEmail,
                    onBack = { navController.popBackStack() },
                    onClearError = viewModel::clearLoginError,
                    onShowMessage = { message ->
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    },
                    onSubmit = { email, password, saveBiometric ->
                        val goHome = {
                            navController.navigate("home") {
                                popUpTo("intro") { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                        viewModel.login(email, password) {
                            // 비밀번호가 맞는 것을 확인한 뒤에만 생체인증으로 잠가 저장한다.
                            if (saveBiometric) {
                                biometric.save(email, password) { goHome() }
                            } else {
                                goHome()
                            }
                        }
                    },
                )
            }

            composable("init") {
                AppInitScreen(
                    onReady = {
                        navController.navigate("home") {
                            popUpTo("init") { inclusive = true }
                        }
                    },
                    loading = uiState.loading,
                    deviceStatus = uiState.deviceStatus,
                )
            }

            composable("home") {
                HomeScreen(
                    deviceStatus = uiState.deviceStatus,
                    onReconnect = viewModel::reconnectDevice,
                    onCapture = viewModel::captureImage,
                    onToggleLight = viewModel::toggleBacklight,
                    onReadTemperature = viewModel::readTemperature,
                    onApplySetting = { groupCode, key, value ->
                        viewModel.applySetting(groupCode, key, value)
                    },
                    onStartDiagnosis = { navController.navigate("connectDevice") },
                    onNotificationClick = { navController.navigate("notifications") },
                    onMenuClick = { navController.navigate("menu") },
                    onSettingsClick = { navController.navigate("products") },
                    onDocumentClick = { navController.navigate("diagnosisReport") },
                    onChecklistClick = { navController.navigate("diagnosisManagement") },
                )
            }

            composable("products") {
                val context = LocalContext.current
                ProductsScreen(
                    onMenuClick = { navController.navigate("menu") },
                    onNotificationClick = { navController.navigate("notifications") },
                    onBackToHome = {
                        navController.navigate("home") {
                            popUpTo("home") { inclusive = false }
                        }
                    },
                    onOpenReaderSettings = { navController.navigate("readerSettings") },
                    onAddNewReader = { navController.navigate("connectDevice") },
                    onOpenKitDetails = { navController.navigate("kitDetails") },
                    onOpenDiagnosisReport = { navController.navigate("diagnosisReport") },
                    onOpenDiagnosisManagement = { navController.navigate("diagnosisManagement") },
                    // 화면에 재진입할 때마다 새로 읽어서, 이름을 바꾸거나 기기를 삭제하고
                    // 돌아오면 바로 반영된다.
                    readerName = remember { ReaderPreferences.getReaderName(context) },
                    isReaderRegistered = remember { ReaderPreferences.isReaderRegistered(context) },
                )
            }

            composable("kitDetails") {
                KitDetailsScreen(onBack = { navController.popBackStack() })
            }

            composable("diagnosisReport") {
                val latestExamTime by remember(viewModel) { viewModel.latestExamTime() }.collectAsState(initial = null)
                DiagnosisReportScreen(
                    loadHistory = viewModel::examHistory,
                    latestExamTime = latestExamTime,
                    onMenuClick = { navController.navigate("menu") },
                    onAddClick = { navController.navigate("diagnose") },
                    onItemClick = { row ->
                        val id = Uri.encode(row.captureId)
                        navController.navigate(row.readingRevision?.let { "readingReport/$id/$it" } ?: "reportResult?captureId=$id")
                    },
                    onMoreClick = { row ->
                        scope.launch {
                            val info = viewModel.loadPersonInfo(row.personId)
                                ?: PersonInfo(name = row.personName)
                            viewModel.setEditTarget(row.personId, row.captureId, info)
                            navController.navigate("editDiagnosisDetails")
                        }
                    },
                    onHomeClick = {
                        navController.navigate("home") {
                            popUpTo("home") { inclusive = false }
                        }
                    },
                    onChecklistClick = { navController.navigate("diagnosisManagement") },
                    onSettingsClick = { navController.navigate("products") },
                    onRetrySync = viewModel::retrySync,
                )
            }

            composable("diagnosisManagement") {
                DiagnosisManagementScreen(
                    loadHistory = viewModel::examHistory,
                    onMenuClick = { navController.navigate("menu") },
                    onNotificationClick = { navController.navigate("notifications") },
                    onCreateClick = { navController.navigate("diagnose") },
                    onItemClick = { row ->
                        val id = Uri.encode(row.captureId)
                        navController.navigate(row.readingRevision?.let { "readingReport/$id/$it" } ?: "reportResult?captureId=$id")
                    },
                    onMoreClick = { row ->
                        scope.launch {
                            val info = viewModel.loadPersonInfo(row.personId)
                                ?: PersonInfo(name = row.personName)
                            viewModel.setEditTarget(row.personId, row.captureId, info)
                            navController.navigate("editDiagnosisDetails")
                        }
                    },
                    onHomeClick = {
                        navController.navigate("home") {
                            popUpTo("home") { inclusive = false }
                        }
                    },
                    onDocumentClick = { navController.navigate("diagnosisReport") },
                    onSettingsClick = { navController.navigate("products") },
                )
            }

            composable("readerSettings") {
                val context = LocalContext.current
                ReaderSettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenReaderName = { navController.navigate("readerName") },
                    onOpenReaderInfo = { navController.navigate("readerInfo") },
                    onDeleteConfirmed = {
                        ReaderPreferences.setReaderRegistered(context, false)
                        navController.popBackStack("products", inclusive = false)
                    },
                    readerName = remember { ReaderPreferences.getReaderName(context) },
                )
            }

            composable("readerName") {
                val context = LocalContext.current
                ReaderNameScreen(
                    initialName = remember { ReaderPreferences.getReaderName(context) },
                    onBack = { navController.popBackStack() },
                    onSave = { newName ->
                        ReaderPreferences.setReaderName(context, newName)
                        navController.popBackStack()
                    },
                )
            }

            composable("readerInfo") {
                ReaderInfoScreen(onBack = { navController.popBackStack() })
            }

            composable("notifications") {
                NotificationsScreen(onBack = { navController.popBackStack() })
            }

            composable("menu") {
                MenuScreen(
                    onBack = { navController.popBackStack() },
                    onNotifications = { navController.navigate("notifications") },
                    // [임시] 로그인을 건너뛰는 동안에는 로그아웃 행도 숨긴다.
                    onLogout = if (BuildConfig.SKIP_LOGIN_AND_UPLOAD) null else ({
                        // 서버 세션과 저장된 토큰을 지우고 로그인 화면으로 돌아간다.
                        viewModel.logout {
                            navController.navigate("login") {
                                popUpTo(navController.graph.id) { inclusive = true }
                            }
                        }
                    }),
                )
            }

            composable("connectDevice") {
                val context = LocalContext.current
                var demoConnected by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    viewModel.restoreKnownDeviceConnection()
                }

                ConnectDeviceScreen(
                    isConnected = if (com.cosmasbio.mark1.BuildConfig.OFFLINE_DEMO || com.cosmasbio.mark1.BuildConfig.SKIP_DEVICE_CONNECTION) demoConnected else uiState.deviceStatus.socketConnected,

                    onClose = {
                        navController.popBackStack()
                    },

                    onConnect = {
                        if (com.cosmasbio.mark1.BuildConfig.OFFLINE_DEMO || com.cosmasbio.mark1.BuildConfig.SKIP_DEVICE_CONNECTION) demoConnected = true
                        else viewModel.connectCosmasWifi(
                            onConnected = {
                                // 실제 리더기와 연결됐으니 Products 화면 기준으로도 등록된 것으로 저장한다.
                                ReaderPreferences.setReaderRegistered(context, true)
                                // 연결 성공 후 바로 이동하지 않고
                                // 현재 화면에서 체크와 Continue 버튼을 보여줌
//                                navController.navigate("testInfo") {
//                                    popUpTo("connectDevice") {
//                                        inclusive = true
//                                    }
//                                }
//                                // 여기까지 GIST 테스트용 => 안쓸 땐 주석처리
                            }
                        )
                    },

                    onContinue = {
                        navController.navigate("diagnose") {
                        // GIST 테스트용
//                        navController.navigate("testInfo") {
                            popUpTo("connectDevice") {
                                inclusive = true
                            }
                        }
                    },
                )
            }

            composable("diagnose") {
                val registered by viewModel.registeredPersons.collectAsState()
                val profiles = remember(registered) { registered.map { it.toProfile() } }
                DiagnoseScreen(
                    profiles = profiles,
                    onClose = { navController.popBackStack() },
                    onProfileClick = { profile ->
                        viewModel.updateDraft(
                            type = profile.diagnosisType,
                            info = profile.diagnosisItems,
                        )
                        // 이름만 넘기면 서버 persons 테이블에 생년월일/연락처가 비게 되므로
                        // 목록에서 고른 대상자도 상세 정보를 함께 채워 보낸다.
                        viewModel.updatePersonInfo(
                            PersonInfo(
                                name = profile.name,
                                dateOfBirth = profile.dateOfBirth,
                                email = profile.email,
                                phoneNumber = profile.phoneNumber,
                                organization = profile.organization,
                                personId = profile.personId,
                            )
                        )
                        navController.navigate("scan")
                    },
                    onAddClick = {
                        viewModel.updateDraft(
                            name = "",
                            type = "Multi-Panel Drug Test",
                            info = "",
                        )
                        navController.navigate("addDiagnosisDetails")
                    },
                    onDeleteClick = { profile -> profile.personId?.let(viewModel::deletePerson) },
                    onMoreClick = { profile ->
                        scope.launch {
                            val stored = viewModel.loadPersonInfo(profile.personId)
                            viewModel.setEditTarget(
                                personId = profile.personId,
                                captureId = null,
                                info = stored ?: PersonInfo(
                                    name = profile.name,
                                    dateOfBirth = profile.dateOfBirth,
                                    email = profile.email,
                                    phoneNumber = profile.phoneNumber,
                                    organization = profile.organization,
                                ),
                            )
                            navController.navigate("editDiagnosisDetails")
                        }
                    },
                )
            }

            composable("addDiagnosisDetails") {
                AddDiagnosisDetailsScreen(
                    onClose = { navController.popBackStack() },
                    onRegister = { details ->
                        scope.launch {
                            // 등록한 사람은 바로 저장해서 대상자 목록에 남는다.
                            viewModel.registerPerson(
                                PersonInfo(
                                    name = details.name,
                                    dateOfBirth = details.dateOfBirth,
                                    email = details.email,
                                    phoneNumber = details.phoneNumber,
                                    organization = details.company,
                                    registrationLocation = details.registrationLocation,
                                )
                            )
                            // 등록이 끝나면 대상자 선택 화면으로 돌아가 방금 등록한 사람이 목록에 보이게 한다.
                            navController.popBackStack()
                        }
                    },
                )
            }

            composable("editDiagnosisDetails") {
                val editTarget by viewModel.editTarget.collectAsState()
                val target = editTarget
                if (target != null) {
                    AddDiagnosisDetailsScreen(
                        initialValue = DiagnosisDetailsInput(
                            name = target.info.name,
                            dateOfBirth = target.info.dateOfBirth,
                            email = target.info.email,
                            phoneNumber = target.info.phoneNumber,
                            company = target.info.organization,
                            registrationLocation = target.info.registrationLocation,
                        ),
                        onClose = {
                            viewModel.clearEditTarget()
                            navController.popBackStack()
                        },
                        onRegister = { details ->
                            scope.launch {
                                viewModel.savePersonInfo(
                                    PersonInfo(
                                        name = details.name,
                                        dateOfBirth = details.dateOfBirth,
                                        email = details.email,
                                        phoneNumber = details.phoneNumber,
                                        organization = details.company,
                                        registrationLocation = details.registrationLocation,
                                    ),
                                    personId = target.personId,
                                    captureId = target.captureId,
                                )
                                viewModel.clearEditTarget()
                                navController.popBackStack()
                            }
                        },
                    )
                }
            }

            composable("scan") {
                if (!com.cosmasbio.mark1.BuildConfig.OFFLINE_DEMO) {
                    KitInputScreen(
                        validate = viewModel::checkKit,
                        capture = viewModel::captureKitInput,
                        lookup = viewModel::kitInput,
                        listSaved = viewModel::savedKitInputs,
                        onReport = { id, rev -> navController.navigate("readingReport/${Uri.encode(id)}/$rev") },
                        onLegacy = { navController.navigate("analysisProgress") },
                        onClose = { navController.popBackStack() },
                    )
                } else ScanScreen(
                    onClose = {
                        navController.navigate("home") {
                            popUpTo("home") { inclusive = false }
                        }
                    },
                    onCancel = { navController.popBackStack() },
                    onContinue = { navController.navigate("analysisProgress") },
                )
            }

            composable("analysisProgress") {
                var analysisDone by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    viewModel.captureResults.collect { analysisDone = true }
                }

                AnalysisProgressScreen(
                    captureUiState = uiState.capture,
                    analysisDone = analysisDone,
                    onStartCapture = viewModel::startFlutterStyleCapture,
                    onDismissError = viewModel::clearCaptureError,
                    onClose = {
                        viewModel.cancelCapture()
                        navController.navigate("home") {
                            popUpTo("home") { inclusive = false }
                        }
                    },
                    onCancel = {
                        viewModel.cancelCapture()
                        navController.popBackStack()
                    },
                    onComplete = {
                        navController.navigate("reportResult") {
                            popUpTo("analysisProgress") { inclusive = true }
                        }
                    },
                )
            }

            composable("readingReport/{id}/{revision}", arguments = listOf(navArgument("revision") { type = NavType.IntType })) { entry ->
                ReadingReportRoute(entry.arguments?.getString("id").orEmpty(), entry.arguments!!.getInt("revision"),
                    viewModel::reportRevision, onBack = { navController.popBackStack() })
            }

            composable(
                route = "reportResult?captureId={captureId}",
                arguments = listOf(
                    navArgument("captureId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                ),
            ) { backStackEntry ->
                val captureId = backStackEntry.arguments?.getString("captureId")

                // captureId가 있으면(Diagnosis Report에서 과거 기록을 눌러 들어온 경우)
                // 저장된 결과를 불러오고, 없으면(방금 촬영을 마친 흐름) 기존처럼 최신 결과를 그대로 쓴다.
                var historicalResult by remember(captureId) { mutableStateOf<CaptureResult?>(null) }
                LaunchedEffect(captureId) {
                    if (captureId != null) {
                        historicalResult = viewModel.loadCaptureResult(captureId)
                    }
                }

                val captureResult = if (captureId != null) historicalResult else uiState.latestCaptureResult
                val profileName = if (captureId != null) {
                    historicalResult?.name.orEmpty()
                } else {
                    uiState.draft.name
                }

                // 방금 끝낸 검사의 결과에서 뒤로가기·취소(시스템 뒤로가기 포함)는 홈으로 간다.
                // 진단 리포트에서 과거 기록을 열어 본 경우(captureId 있음)에는 목록으로 돌아간다.
                val leaveResult: () -> Unit = {
                    if (captureId == null) {
                        navController.navigate("home") {
                            popUpTo("home") { inclusive = false }
                        }
                    } else {
                        navController.popBackStack()
                    }
                }
                BackHandler(onBack = leaveResult)

                ReportResultScreen(
                    profileName = profileName,
                    captureResult = captureResult,
                    showStoredSpotReplay = captureId == null && captureResult != null,
                    onSaveAndAct = {
                        captureResult?.let { navController.navigate("postTestAction/${Uri.encode(it.captureId)}") }
                    },
                    onOpenResultImage = {
                        captureResult?.let { navController.navigate("resultImage/${Uri.encode(it.captureId)}") }
                    },
                    onBack = leaveResult,
                    onRestart = {
                        navController.navigate("diagnose") {
                            popUpTo("diagnose") { inclusive = true }
                        }
                    },
                    onFindDoctor = { query ->
                        navController.navigate("nearbyDoctors?query=${Uri.encode(query)}")
                    },
                )
            }

            composable(
                route = "nearbyDoctors?query={query}",
                arguments = listOf(navArgument("query") { type = NavType.StringType; defaultValue = "" }),
            ) { backStackEntry ->
                val query = backStackEntry.arguments?.getString("query").orEmpty()
                NearbyDoctorsScreen(
                    query = query,
                    onBack = { navController.popBackStack() },
                )
            }

            composable("postTestAction/{captureId}") { entry ->
                val captureId = requireNotNull(entry.arguments?.getString("captureId"))
                PostTestActionScreen(
                    onBack = { navController.popBackStack() },
                    onCancel = { navController.popBackStack() },
                    onRestart = {
                        navController.navigate("diagnose") {
                            popUpTo("diagnose") { inclusive = true }
                        }
                    },
                    onSave = { _, _ ->
                        if (offlineDemo) viewModel.submitDemoCapture(captureId)
                        navController.navigate("saveComplete/${Uri.encode(captureId)}") { launchSingleTop = true }
                    },
                )
            }

            composable("demoDashboardLogin/{captureId}") { entry ->
                if (!offlineDemo) return@composable
                val captureId = entry.arguments?.getString("captureId").orEmpty()
                val dashboardLogin by viewModel.loginState.collectAsState()
                LoginScreen(
                    uiState = dashboardLogin,
                    onBack = {
                        viewModel.clearLoginError()
                        navController.popBackStack()
                    },
                    onSubmit = { email, password, _ ->
                        viewModel.connectDemoDashboard(email, password) {
                            if (navController.currentBackStackEntry == entry) navController.popBackStack()
                            viewModel.submitDemoCapture(captureId)
                        }
                    },
                    onClearError = viewModel::clearLoginError,
                    onShowMessage = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
                )
            }

            composable("saveComplete/{examId}") { entry ->
                val examId = entry.arguments?.getString("examId").orEmpty()
                val demoCapture = if (offlineDemo) {
                    val captureFlow = remember(examId) { viewModel.observeDemoCapture(examId) }
                    captureFlow.collectAsState(initial = null).value
                } else null
                val sendingDemoId by viewModel.demoUploadInProgress.collectAsState()
                val dashboardConnected by viewModel.demoDashboardConnected.collectAsState()
                val needsDashboardLogin = !dashboardConnected || demoCapture?.lastHttpStatus == 401
                SaveCompleteScreen(
                    examId = examId,
                    demoSyncStatus = demoCapture?.syncStatus,
                    demoSyncError = demoCapture?.syncError,
                    demoUploading = sendingDemoId == examId,
                    demoSyncActionLabel = if (needsDashboardLogin) "Connect Dashboard" else "Retry Dashboard Upload",
                    onRetryDemoUpload = if (offlineDemo) ({
                        if (needsDashboardLogin) navController.navigate("demoDashboardLogin/$examId")
                        else viewModel.submitDemoCapture(examId)
                    }) else null,
                    onBack = { navController.popBackStack() },
                    onStartNewExam = {
                        navController.navigate("diagnose") {
                            popUpTo("diagnose") { inclusive = true }
                        }
                    },
                    onViewRecords = {
                        // 검사 흐름 화면을 모두 닫고 홈 아래에 진단 리포트(하단 메뉴의 진단 리포트)만 남긴다.
                        navController.navigate("diagnosisReport") {
                            popUpTo("home") { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable("testInfo") {
                TestInfoScreen(
                    draft = uiState.draft,
                    onBack = { navController.popBackStack() },
                    onDraftChange = viewModel::updateDraft,
                    onNext = { navController.navigate("insertSample") },
                )
            }

            composable("insertSample") {
                InsertSampleScreen(
                    draft = uiState.draft,
                    captureUiState = uiState.capture,
                    onBack = { navController.popBackStack() },
                    onStartCapture = viewModel::startFlutterStyleCapture,
                    onDismissError = viewModel::clearCaptureError,
                )
            }

            composable("resultImage/{captureId}") { entry ->
                val id = requireNotNull(entry.arguments?.getString("captureId"))
                var savedResult by remember(id) { mutableStateOf<CaptureResult?>(null) }
                LaunchedEffect(id) { savedResult = viewModel.loadCaptureResult(id) }
                savedResult?.let { result ->
                    GrayScaleResultScreen(
                        captureResult = result,
                        onPrepareResult = viewModel::prepareResultImage,
                        onRetry = { navController.navigate("diagnose") },
                        onBackHome = { navController.popBackStack() },
                    )
                }
            }

            composable("result") {
                val result = uiState.latestCaptureResult
                if (result != null) {
                    GrayScaleResultScreen(
                        captureResult = result,
                        onPrepareResult = viewModel::prepareResultImage,
                        onRetry = {
                            navController.popBackStack("insertSample", inclusive = false)
                        },
                        onBackHome = {
                            navController.navigate("home") {
                                popUpTo("home") { inclusive = false }
                            }
                        },
                    )
                }
            }
        }
    }
}

/** 검사 기록 ID. 예: TS-2026-0823-0007 */
/** 저장된 대상자를 대상자 선택 화면의 카드로 바꾼다. 아직 검사한 적 없는 사람에게는 N 표시가 붙는다. */
private fun PersonListRow.toProfile() = DiagnosisProfile(
    date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(person.createdAt)),
    name = person.name,
    diagnosisType = "Multi-Panel Drug Test",
    diagnosisItems = "THC, FYL",
    isNew = captureCount == 0,
    personId = person.personId,
    dateOfBirth = person.dateOfBirth,
    email = person.email,
    phoneNumber = person.phoneNumber,
    organization = person.organization,
)
