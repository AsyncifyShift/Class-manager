package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.OwnerConfig
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOutGoogle
import com.example.data.ClassRepository
import com.example.data.CloudParentReport
import com.example.data.DEFAULT_CLASS_NAME
import com.example.data.FirestoreSyncManager
import com.example.data.ParentReportStreamEvent
import com.example.data.ThemeMode
import com.example.data.ThemePreferences
import com.example.data.UserRole
import com.example.data.normalizeCustomId
import com.example.ui.auth.ParentLoginScreen
import com.example.ui.auth.TeacherLoginScreen
import com.example.ui.fees.StandardFeesScreen
import com.example.ui.home.HomeScreen
import com.example.ui.parent.ParentPortalScreen
import com.example.ui.profile.ProfileScreen
import com.example.ui.splash.OpeningSplashScreen
import com.example.ui.standard.StandardDetailScreen
import com.example.ui.state.ClassViewModel
import com.example.ui.theme.ClassManagementTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

private sealed interface AppScreen {
    data object Splash : AppScreen
    data object ParentLogin : AppScreen
    data object TeacherLogin : AppScreen
    data class ParentPortal(val studentId: String) : AppScreen
    data class CloudParentPortal(val customId: String) : AppScreen
    data object Home : AppScreen
    data object FeesOverview : AppScreen
    data object Profile : AppScreen
    data class StandardDetail(val standardId: String) : AppScreen

    val depth: Int
        get() = when (this) {
            Splash -> 0
            ParentLogin -> 1
            TeacherLogin -> 2
            is ParentPortal, is CloudParentPortal, Home -> 2
            FeesOverview, Profile -> 3
            is StandardDetail -> 4
        }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val themePrefs = remember(context) { ThemePreferences(context.applicationContext) }
            val savedTheme by themePrefs.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val isDark = when (savedTheme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            ClassManagementTheme(darkTheme = isDark) {
                EducateAcademyApp(
                    themePrefs = themePrefs,
                    themeMode = savedTheme,
                    isDarkNow = isDark,
                )
            }
        }
    }
}

@Composable
private fun EducateAcademyApp(
    themePrefs: ThemePreferences,
    themeMode: ThemeMode,
    isDarkNow: Boolean,
) {
    val context = LocalContext.current
    val credentialManager = remember(context) { CredentialManager.create(context.applicationContext) }

    val vm: ClassViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                ClassViewModel(
                    repository = ClassRepository(app),
                    themePrefs = themePrefs,
                    syncManager = FirestoreSyncManager(app),
                )
            }
        },
    )

    val snapshot by vm.dataState.collectAsStateWithLifecycle()
    val selectedStandardId by vm.selectedStandardId.collectAsStateWithLifecycle()
    val hasOwnerPin by vm.hasOwnerPin.collectAsStateWithLifecycle(initialValue = false)

    val cloudUserEmail by vm.cloudUserEmail.collectAsStateWithLifecycle()
    val cloudSynced by vm.cloudSynced.collectAsStateWithLifecycle()
    val isMigrating by vm.isMigrating.collectAsStateWithLifecycle()
    val lastMigrationSummary by vm.lastMigrationSummary.collectAsStateWithLifecycle()
    val syncError by vm.syncError.collectAsStateWithLifecycle()

    var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }
    var isGoogleSigningIn by remember { mutableStateOf(false) }
    var teacherAccessDeniedError by remember { mutableStateOf<String?>(null) }

    var showSplash by remember { mutableStateOf(true) }
    var showTeacherLogin by remember { mutableStateOf(false) }
    var activeSessionRole by remember { mutableStateOf<UserRole?>(null) }
    var activeParentStudentId by remember { mutableStateOf<String?>(null) }
    var activeParentCreds by remember { mutableStateOf<Pair<String, String>?>(null) }
    var activeCloudParentReport by remember { mutableStateOf<CloudParentReport?>(null) }
    var parentLiveStatusMessage by remember { mutableStateOf<String?>(null) }
    var showProfile by remember { mutableStateOf(false) }
    var showFeesOverview by remember { mutableStateOf(false) }
    var standardInitialTab by remember { mutableIntStateOf(0) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val isVerifiedOwner = remember(currentUser, context) {
        OwnerConfig.isVerifiedOwner(currentUser, context)
    }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    // Only attach private Firestore owner sync when the signed-in account is the verified owner.
    LaunchedEffect(currentUser?.uid, isVerifiedOwner) {
        val user = currentUser
        if (user != null && isVerifiedOwner) {
            vm.attachCloudUser(
                uid = user.uid,
                email = user.email,
                displayName = user.displayName,
            )
        } else {
            vm.detachCloudUser()
            if (activeSessionRole == UserRole.OWNER) {
                activeSessionRole = null
                showProfile = false
                showFeesOverview = false
                vm.openStandard(null)
            }
        }
    }

    LaunchedEffect(vm) {
        vm.snackbar.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Real-time Firestore listener for active Parent Portal session (no Google Sign-In required).
    LaunchedEffect(activeParentCreds) {
        val creds = activeParentCreds ?: return@LaunchedEffect
        vm.observeCloudParentReport(creds.first, creds.second).collect { event ->
            when (event) {
                is ParentReportStreamEvent.Loaded -> {
                    activeCloudParentReport = event.report
                    parentLiveStatusMessage = null
                }
                ParentReportStreamEvent.NotFound -> {
                    parentLiveStatusMessage = "Report access was updated or revoked by the teacher. Please log in again."
                }
                is ParentReportStreamEvent.Error -> {
                    parentLiveStatusMessage = event.message
                }
            }
        }
    }

    fun exitOwnerToParentLogin(showSignedOutMsg: Boolean = false) {
        vm.openStandard(null)
        showProfile = false
        showFeesOverview = false
        showTeacherLogin = false
        activeSessionRole = null
        teacherAccessDeniedError = null
        signOutGoogle(credentialManager, scope) {
            currentUser = null
            vm.detachCloudUser()
            if (showSignedOutMsg) {
                scope.launch {
                    snackbarHostState.showSnackbar("Signed out of Teacher account")
                }
            }
        }
    }

    fun triggerOwnerGoogleSignIn() {
        if (isGoogleSigningIn) return
        isGoogleSigningIn = true
        teacherAccessDeniedError = null
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
            onAuthSuccess = { user ->
                isGoogleSigningIn = false
                if (OwnerConfig.isVerifiedOwner(user, context)) {
                    currentUser = user
                    teacherAccessDeniedError = null
                    showTeacherLogin = false
                    activeParentStudentId = null
                    activeParentCreds = null
                    activeCloudParentReport = null
                    parentLiveStatusMessage = null
                    activeSessionRole = UserRole.OWNER
                    vm.saveSession(UserRole.OWNER, null)
                    scope.launch {
                        snackbarHostState.showSnackbar("Welcome back, ${user.email ?: "Owner"}")
                    }
                } else {
                    // Reject any Google account that is not the verified Educate Academy owner.
                    val rejectedEmail = user.email.orEmpty().ifBlank { "This account" }
                    teacherAccessDeniedError = "Access denied: $rejectedEmail is not authorized as the Educate Academy owner account."
                    vm.detachCloudUser()
                    activeSessionRole = null
                    signOutGoogle(credentialManager, scope) {
                        currentUser = null
                    }
                }
            },
            onAuthError = { msg ->
                isGoogleSigningIn = false
                teacherAccessDeniedError = msg
            },
            onAuthCancelled = {
                isGoogleSigningIn = false
            },
        )
    }

    val allTakenIdsUpper = remember(snapshot.students) {
        snapshot.students.map { normalizeCustomId(it.customId) }.filter { it.isNotBlank() }.toSet()
    }

    val activeStandard = remember(snapshot.standards, selectedStandardId) {
        snapshot.standards.firstOrNull { it.id == selectedStandardId }
    }

    val activeParentStudent = remember(snapshot.students, activeParentStudentId) {
        activeParentStudentId?.let { id -> snapshot.students.firstOrNull { it.id == id } }
    }

    // Strict route guard: Owner screens can ONLY render when isVerifiedOwner == true.
    val currentScreen: AppScreen = when {
        showSplash -> AppScreen.Splash
        activeSessionRole == UserRole.PARENT && activeCloudParentReport != null ->
            AppScreen.CloudParentPortal(activeCloudParentReport!!.customId)
        activeSessionRole == UserRole.PARENT && activeParentStudent != null ->
            AppScreen.ParentPortal(activeParentStudent.id)
        isVerifiedOwner && activeSessionRole == UserRole.OWNER && showProfile -> AppScreen.Profile
        isVerifiedOwner && activeSessionRole == UserRole.OWNER && activeStandard != null ->
            AppScreen.StandardDetail(activeStandard.id)
        isVerifiedOwner && activeSessionRole == UserRole.OWNER && showFeesOverview -> AppScreen.FeesOverview
        isVerifiedOwner && activeSessionRole == UserRole.OWNER -> AppScreen.Home
        showTeacherLogin -> AppScreen.TeacherLogin
        else -> AppScreen.ParentLogin
    }

    val effectiveSchoolName = snapshot.profile?.schoolName?.ifBlank { DEFAULT_CLASS_NAME } ?: DEFAULT_CLASS_NAME
    val isCloudSignedIn = isVerifiedOwner

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = currentScreen,
                transitionSpec = {
                    when {
                        initialState is AppScreen.Splash -> {
                            (fadeIn(tween(380, easing = FastOutSlowInEasing)) +
                                scaleIn(tween(420, easing = FastOutSlowInEasing), initialScale = 0.96f)) togetherWith
                                (fadeOut(tween(320, easing = FastOutSlowInEasing)) +
                                    scaleOut(tween(320, easing = FastOutSlowInEasing), targetScale = 1.04f))
                        }
                        targetState.depth >= initialState.depth -> {
                            (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 4 } +
                                fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 8 } +
                                    fadeOut(tween(180)))
                        }
                        else -> {
                            (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 6 } +
                                fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 4 } +
                                    fadeOut(tween(180)))
                        }
                    }
                },
                label = "app_screen_transition",
            ) { screen ->
                when (screen) {
                    AppScreen.Splash -> {
                        OpeningSplashScreen(
                            isDataReady = snapshot.isLoaded,
                            onFinished = {
                                // Always open directly to the Parent Portal login screen (Student ID + PIN only).
                                showSplash = false
                            },
                        )
                    }

                    AppScreen.ParentLogin -> {
                        ParentLoginScreen(
                            schoolName = effectiveSchoolName,
                            currentThemeMode = themeMode,
                            isDarkNow = isDarkNow,
                            onToggleTheme = {
                                val next = if (isDarkNow) ThemeMode.LIGHT else ThemeMode.DARK
                                vm.setThemeMode(next)
                            },
                            onFindStudentByCustomIdAndPin = { id, pin -> vm.findStudentByCustomIdAndPin(id, pin) },
                            onFetchCloudParentReport = { id, pin -> vm.fetchCloudParentReport(id, pin) },
                            onParentLoginSuccess = { student ->
                                vm.openStandard(null)
                                showProfile = false
                                showFeesOverview = false
                                activeParentCreds = null
                                activeCloudParentReport = null
                                parentLiveStatusMessage = null
                                activeParentStudentId = student.id
                                activeSessionRole = UserRole.PARENT
                            },
                            onCloudParentLoginSuccess = { normId, cleanPin, report ->
                                vm.openStandard(null)
                                showProfile = false
                                showFeesOverview = false
                                activeParentStudentId = null
                                parentLiveStatusMessage = null
                                activeCloudParentReport = report
                                activeParentCreds = normId to cleanPin
                                activeSessionRole = UserRole.PARENT
                            },
                            onOpenTeacherLogin = {
                                teacherAccessDeniedError = null
                                if (isVerifiedOwner) {
                                    activeParentStudentId = null
                                    activeParentCreds = null
                                    activeCloudParentReport = null
                                    parentLiveStatusMessage = null
                                    showTeacherLogin = false
                                    activeSessionRole = UserRole.OWNER
                                } else {
                                    showTeacherLogin = true
                                }
                            },
                        )
                    }

                    AppScreen.TeacherLogin -> {
                        TeacherLoginScreen(
                            schoolName = effectiveSchoolName,
                            isGoogleSigningIn = isGoogleSigningIn,
                            accessDeniedError = teacherAccessDeniedError,
                            currentThemeMode = themeMode,
                            isDarkNow = isDarkNow,
                            onToggleTheme = {
                                val next = if (isDarkNow) ThemeMode.LIGHT else ThemeMode.DARK
                                vm.setThemeMode(next)
                            },
                            onGoogleSignIn = { triggerOwnerGoogleSignIn() },
                            onBack = {
                                teacherAccessDeniedError = null
                                showTeacherLogin = false
                            },
                        )
                    }

                    is AppScreen.CloudParentPortal -> {
                        val report = activeCloudParentReport
                        if (report != null) {
                            ParentPortalScreen(
                                report = report,
                                liveStatusMessage = parentLiveStatusMessage,
                                currentThemeMode = themeMode,
                                isDarkNow = isDarkNow,
                                onToggleTheme = {
                                    val next = if (isDarkNow) ThemeMode.LIGHT else ThemeMode.DARK
                                    vm.setThemeMode(next)
                                },
                                onLogout = {
                                    activeParentCreds = null
                                    activeCloudParentReport = null
                                    parentLiveStatusMessage = null
                                    activeParentStudentId = null
                                    activeSessionRole = null
                                },
                            )
                        }
                    }

                    is AppScreen.ParentPortal -> {
                        val stu = snapshot.students.firstOrNull { it.id == screen.studentId }
                        if (stu != null) {
                            val stdId = stu.standardId
                            val stdName = remember(snapshot.standards, stdId) {
                                snapshot.standards.firstOrNull { it.id == stdId }?.name.orEmpty()
                            }
                            val stdSubjects = remember(snapshot.subjects, stdId) {
                                snapshot.subjects.filter { it.standardId == stdId }
                            }
                            val stdSheets = remember(snapshot.attendanceSheets, stdId) {
                                snapshot.attendanceSheets.filter { it.standardId == stdId }
                            }
                            val stdTests = remember(snapshot.tests, stdId) {
                                snapshot.tests.filter { it.standardId == stdId }
                            }
                            ParentPortalScreen(
                                schoolName = effectiveSchoolName,
                                standardName = stdName,
                                student = stu,
                                subjects = stdSubjects,
                                attendanceSheets = stdSheets,
                                tests = stdTests,
                                currentThemeMode = themeMode,
                                isDarkNow = isDarkNow,
                                onToggleTheme = {
                                    val next = if (isDarkNow) ThemeMode.LIGHT else ThemeMode.DARK
                                    vm.setThemeMode(next)
                                },
                                onLogout = {
                                    activeParentStudentId = null
                                    activeCloudParentReport = null
                                    activeSessionRole = null
                                },
                            )
                        }
                    }

                    AppScreen.Profile -> {
                        if (isVerifiedOwner) {
                            ProfileScreen(
                                snapshot = snapshot,
                                themeMode = themeMode,
                                hasOwnerPin = hasOwnerPin,
                                cloudUserEmail = cloudUserEmail ?: currentUser?.email,
                                isCloudSignedIn = isCloudSignedIn,
                                cloudSynced = cloudSynced,
                                isMigrating = isMigrating,
                                isGoogleSigningIn = isGoogleSigningIn,
                                syncError = syncError,
                                lastMigrationSummary = lastMigrationSummary,
                                onGoogleSignIn = { triggerOwnerGoogleSignIn() },
                                onSyncAllNow = { vm.syncAllNow() },
                                onMigrateLocalToCloud = { vm.migrateLocalDataToCloud() },
                                onSignOutGoogle = { exitOwnerToParentLogin(showSignedOutMsg = true) },
                                onBack = { showProfile = false },
                                onSaveProfile = { name, school, mode -> vm.updateProfile(name, school, mode) },
                                onSetTheme = { vm.setThemeMode(it) },
                                onVerifyOwnerPin = { vm.verifyOwnerPin(it) },
                                onSetOwnerPin = { pin, done -> vm.setOwnerPin(pin, done) },
                                onBuildBackupJson = { standardId -> vm.buildBackupJson(standardId) },
                                onImportBackupJson = { vm.importBackupJson(it) },
                                onEraseAllData = { vm.eraseAllLocalData() },
                                onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                            )
                        }
                    }

                    is AppScreen.StandardDetail -> {
                        val std = snapshot.standards.firstOrNull { it.id == screen.standardId }
                        if (isVerifiedOwner && std != null) {
                            val stdId = std.id
                            val stdSubjects = remember(snapshot.subjects, stdId) {
                                snapshot.subjects.filter { it.standardId == stdId }
                            }
                            val stdStudents = remember(snapshot.students, stdId) {
                                snapshot.students.filter { it.standardId == stdId }
                            }
                            val stdSheets = remember(snapshot.attendanceSheets, stdId) {
                                snapshot.attendanceSheets.filter { it.standardId == stdId }
                            }
                            val stdTests = remember(snapshot.tests, stdId) {
                                snapshot.tests.filter { it.standardId == stdId }
                            }
                            StandardDetailScreen(
                                schoolName = effectiveSchoolName,
                                standard = std,
                                subjects = stdSubjects,
                                students = stdStudents,
                                allTakenIdsUpper = allTakenIdsUpper,
                                attendanceSheets = stdSheets,
                                tests = stdTests,
                                onBack = {
                                    vm.openStandard(null)
                                    standardInitialTab = 0
                                },
                                onAddStudent = { name, subs, phone, total, paid, due, customId, pin, remarks, onErr ->
                                    vm.addStudent(stdId, name, subs, phone, total, paid, due, customId, pin, remarks, onErr)
                                },
                                onBulkAddStudents = { raw, subs -> vm.bulkAddStudents(stdId, raw, subs) },
                                onUpdateStudent = { stu, name, subs, phone, total, paid, due, customId, pin, remarks, onErr ->
                                    vm.updateStudent(stu, name, subs, phone, total, paid, due, customId, pin, remarks, onErr)
                                },
                                onUpdateStudentFees = { stu, phone, total, paid, due ->
                                    vm.updateStudentFees(stu, phone, total, paid, due)
                                },
                                onAddFeePayment = { stu, amount, note ->
                                    vm.addStudentFeePayment(stu, amount, note)
                                },
                                onBulkSetFees = { total, due, onlyUnset ->
                                    vm.bulkSetStandardFees(stdId, total, due, onlyUnset)
                                },
                                onDeleteStudent = { stu -> vm.deleteStudent(stu) },
                                onAddSubject = { name, max, assigned -> vm.addSubject(stdId, name, max, assigned) },
                                onUpdateSubject = { sub, name, max, assigned -> vm.updateSubjectAndEnrollment(sub, name, max, assigned) },
                                onDeleteSubject = { sub -> vm.deleteSubject(sub) },
                                onCreateAttendanceSheet = { title, sub, date, cb -> vm.createAttendanceSheet(stdId, title, sub, date, cb) },
                                onSaveAttendanceSheet = { sheet -> vm.saveAttendanceSheet(sheet) },
                                onDeleteAttendanceSheet = { id -> vm.deleteAttendanceSheet(id) },
                                onCreateTest = { cls, name, date, cb -> vm.createTestRecord(stdId, cls, name, date, cb) },
                                onSaveTest = { test -> vm.saveTestRecord(test) },
                                onDeleteTest = { id -> vm.deleteTestRecord(id) },
                                onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                                initialTab = standardInitialTab,
                            )
                        }
                    }

                    AppScreen.FeesOverview -> {
                        if (isVerifiedOwner) {
                            StandardFeesScreen(
                                snapshot = snapshot,
                                onBack = { showFeesOverview = false },
                                onOpenStandardFees = { stdId ->
                                    standardInitialTab = 3
                                    vm.openStandard(stdId)
                                },
                                onUpdateStudentFees = { stu, phone, total, paid, due ->
                                    vm.updateStudentFees(stu, phone, total, paid, due)
                                },
                                onAddFeePayment = { stu, amount, note ->
                                    vm.addStudentFeePayment(stu, amount, note)
                                },
                                onBulkSetFees = { stdId, total, due, onlyUnset ->
                                    vm.bulkSetStandardFees(stdId, total, due, onlyUnset)
                                },
                                onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                            )
                        }
                    }

                    AppScreen.Home -> {
                        if (isVerifiedOwner) {
                            HomeScreen(
                                snapshot = snapshot,
                                currentThemeMode = themeMode,
                                isDarkNow = isDarkNow,
                                isCloudSignedIn = isCloudSignedIn,
                                cloudSynced = cloudSynced,
                                isMigrating = isMigrating,
                                syncError = syncError,
                                onMigrateLocalToCloud = { vm.migrateLocalDataToCloud() },
                                onToggleTheme = {
                                    val next = if (isDarkNow) ThemeMode.LIGHT else ThemeMode.DARK
                                    vm.setThemeMode(next)
                                },
                                onSwitchAccount = { exitOwnerToParentLogin(showSignedOutMsg = true) },
                                onOpenProfile = { showProfile = true },
                                onOpenFeesOverview = { showFeesOverview = true },
                                onOpenStandard = {
                                    standardInitialTab = 0
                                    vm.openStandard(it)
                                },
                                onAddStandard = { vm.addStandard(it) },
                                onRenameStandard = { id, name -> vm.renameStandard(id, name) },
                                onDeleteStandard = { vm.deleteStandard(it) },
                            )
                        }
                    }
                }
            }
        }
    }
}
