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
import com.example.ui.fees.StandardFeesScreen
import com.example.ui.home.HomeScreen
import com.example.ui.profile.ProfileScreen
import com.example.ui.splash.OpeningSplashScreen
import com.example.ui.standard.StandardDetailScreen
import com.example.ui.state.ClassViewModel
import com.example.ui.theme.ClassManagementTheme
import kotlinx.coroutines.launch

private sealed interface AppScreen {
    data object Splash : AppScreen
    data object Home : AppScreen
    data object FeesOverview : AppScreen
    data object Profile : AppScreen
    data class StandardDetail(val standardId: String) : AppScreen

    val depth: Int
        get() = when (this) {
            Splash -> 0
            Home -> 1
            FeesOverview, Profile -> 2
            is StandardDetail -> 3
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
    var showSplash by remember { mutableStateOf(true) }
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

    val activeStandard = remember(snapshot.standards, selectedStandardId) {
        snapshot.standards.firstOrNull { it.id == selectedStandardId }
    }

    val currentScreen: AppScreen = when {
        showSplash -> AppScreen.Splash
        showProfile -> AppScreen.Profile
        activeStandard != null -> AppScreen.StandardDetail(activeStandard.id)
        showFeesOverview -> AppScreen.FeesOverview
        else -> AppScreen.Home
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
                            onFinished = { showSplash = false },
                        )
                    }

                    AppScreen.Profile -> {
                        ProfileScreen(
                            snapshot = snapshot,
                            themeMode = themeMode,
                            onBack = { showProfile = false },
                            onSaveProfile = { name, school, mode -> vm.updateProfile(name, school, mode) },
                            onSetTheme = { vm.setThemeMode(it) },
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
                                attendanceSheets = stdSheets,
                                tests = stdTests,
                                onBack = {
                                    vm.openStandard(null)
                                    standardInitialTab = 0
                                },
                                onAddStudent = { name, subs, phone, total, paid, due, onErr ->
                                    vm.addStudent(stdId, name, subs, phone, total, paid, due, onErr)
                                },
                                onBulkAddStudents = { raw, subs -> vm.bulkAddStudents(stdId, raw, subs) },
                                onUpdateStudent = { stu, name, subs, phone, total, paid, due, onErr ->
                                    vm.updateStudent(stu, name, subs, phone, total, paid, due, onErr)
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
