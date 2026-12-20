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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ClassRepository
import com.example.data.ThemeMode
import com.example.data.ThemePreferences
import com.example.data.UserRole
import com.example.data.normalizeCustomId
import com.example.ui.auth.RoleLoginScreen
import com.example.ui.fees.StandardFeesScreen
import com.example.ui.home.HomeScreen
import com.example.ui.parent.ParentPortalScreen
import com.example.ui.profile.ProfileScreen
import com.example.ui.splash.OpeningSplashScreen
import com.example.ui.standard.StandardDetailScreen
import com.example.ui.state.ClassViewModel
import com.example.ui.theme.ClassManagementTheme
import kotlinx.coroutines.launch

private sealed interface AppScreen {
    data object Splash : AppScreen
    data object Login : AppScreen
    data class ParentPortal(val studentId: String) : AppScreen
    data object Home : AppScreen
    data object FeesOverview : AppScreen
    data object Profile : AppScreen
    data class StandardDetail(val standardId: String) : AppScreen

    val depth: Int
        get() = when (this) {
            Splash -> 0
            Login -> 1
            is ParentPortal, Home -> 2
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
                ClassManagementApp(
                    themePrefs = themePrefs,
                    themeMode = savedTheme,
                    isDarkNow = isDark,
                )
            }
        }
    }
}

@Composable
private fun ClassManagementApp(
    themePrefs: ThemePreferences,
    themeMode: ThemeMode,
    isDarkNow: Boolean,
) {
    val vm: ClassViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                ClassViewModel(
                    repository = ClassRepository(app),
                    themePrefs = themePrefs,
                )
            }
        },
    )

    val snapshot by vm.dataState.collectAsStateWithLifecycle()
    val selectedStandardId by vm.selectedStandardId.collectAsStateWithLifecycle()
    val hasOwnerPin by vm.hasOwnerPin.collectAsStateWithLifecycle(initialValue = false)
    val savedRole by vm.savedRole.collectAsStateWithLifecycle(initialValue = UserRole.OWNER)
    val savedParentStudentId by vm.savedParentStudentId.collectAsStateWithLifecycle(initialValue = null)

    var showSplash by remember { mutableStateOf(true) }
    var activeSessionRole by remember { mutableStateOf<UserRole?>(null) }
    var activeParentStudentId by remember { mutableStateOf<String?>(null) }
    var showProfile by remember { mutableStateOf(false) }
    var showFeesOverview by remember { mutableStateOf(false) }
    var standardInitialTab by remember { mutableIntStateOf(0) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(vm) {
        vm.snackbar.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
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

    val currentScreen: AppScreen = when {
        showSplash -> AppScreen.Splash
        activeSessionRole == UserRole.PARENT && activeParentStudent != null -> AppScreen.ParentPortal(activeParentStudent.id)
        activeSessionRole == UserRole.OWNER && showProfile -> AppScreen.Profile
        activeSessionRole == UserRole.OWNER && activeStandard != null -> AppScreen.StandardDetail(activeStandard.id)
        activeSessionRole == UserRole.OWNER && showFeesOverview -> AppScreen.FeesOverview
        activeSessionRole == UserRole.OWNER -> AppScreen.Home
        else -> AppScreen.Login
    }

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
                                if (savedRole == UserRole.PARENT && !savedParentStudentId.isNullOrBlank()) {
                                    val stillExists = snapshot.students.any { it.id == savedParentStudentId }
                                    if (stillExists) {
                                        activeSessionRole = UserRole.PARENT
                                        activeParentStudentId = savedParentStudentId
                                    } else {
                                        vm.saveSession(UserRole.OWNER, null)
                                    }
                                }
                                showSplash = false
                            },
                        )
                    }

                    AppScreen.Login -> {
                        RoleLoginScreen(
                            teacherName = snapshot.profile?.displayName?.ifBlank { "Teacher" } ?: "Teacher",
                            schoolName = snapshot.profile?.schoolName.orEmpty(),
                            studentCount = snapshot.students.size,
                            hasOwnerPin = hasOwnerPin,
                            currentThemeMode = themeMode,
                            isDarkNow = isDarkNow,
                            onToggleTheme = {
                                val next = if (isDarkNow) ThemeMode.LIGHT else ThemeMode.DARK
                                vm.setThemeMode(next)
                            },
                            onVerifyOwnerPin = { vm.verifyOwnerPin(it) },
                            onFindStudentByCustomId = { vm.findStudentByCustomId(it) },
                            onOwnerLoginSuccess = {
                                vm.saveSession(UserRole.OWNER, null)
                                activeParentStudentId = null
                                activeSessionRole = UserRole.OWNER
                            },
                            onParentLoginSuccess = { student ->
                                vm.openStandard(null)
                                showProfile = false
                                showFeesOverview = false
                                vm.saveSession(UserRole.PARENT, student.id)
                                activeParentStudentId = student.id
                                activeSessionRole = UserRole.PARENT
                            },
                        )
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
                                schoolName = snapshot.profile?.schoolName.orEmpty(),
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
                                    vm.saveSession(UserRole.OWNER, null)
                                    activeParentStudentId = null
                                    activeSessionRole = null
                                },
                            )
                        }
                    }

                    AppScreen.Profile -> {
                        ProfileScreen(
                            snapshot = snapshot,
                            themeMode = themeMode,
                            hasOwnerPin = hasOwnerPin,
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

                    is AppScreen.StandardDetail -> {
                        val std = snapshot.standards.firstOrNull { it.id == screen.standardId }
                        if (std != null) {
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
                                schoolName = snapshot.profile?.schoolName.orEmpty(),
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
                                onAddStudent = { name, subs, phone, total, paid, due, customId, onErr ->
                                    vm.addStudent(stdId, name, subs, phone, total, paid, due, customId, onErr)
                                },
                                onBulkAddStudents = { raw, subs -> vm.bulkAddStudents(stdId, raw, subs) },
                                onUpdateStudent = { stu, name, subs, phone, total, paid, due, customId, onErr ->
                                    vm.updateStudent(stu, name, subs, phone, total, paid, due, customId, onErr)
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

                    AppScreen.Home -> {
                        HomeScreen(
                            snapshot = snapshot,
                            currentThemeMode = themeMode,
                            isDarkNow = isDarkNow,
                            onToggleTheme = {
                                val next = if (isDarkNow) ThemeMode.LIGHT else ThemeMode.DARK
                                vm.setThemeMode(next)
                            },
                            onSwitchAccount = {
                                vm.openStandard(null)
                                showProfile = false
                                showFeesOverview = false
                                vm.saveSession(UserRole.OWNER, null)
                                activeSessionRole = null
                            },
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
