package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import com.example.ui.auth.AuthScreen
import com.example.ui.home.HomeScreen
import com.example.ui.profile.ProfileScreen
import com.example.ui.standard.StandardDetailScreen
import com.example.ui.state.ClassViewModel
import com.example.ui.theme.ClassManagementTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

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
                AppContent(
                    themePrefs = themePrefs,
                    themeMode = savedTheme,
                    isDarkNow = isDark,
                )
            }
        }
    }
}

@Composable
private fun AppContent(
    themePrefs: ThemePreferences,
    themeMode: ThemeMode,
    isDarkNow: Boolean,
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        // Key composition and ViewModel by UID so signing out / switching accounts tears down state cleanly
        key(user.uid) {
            AuthenticatedClassApp(
                userId = user.uid,
                userDisplayName = user.displayName.orEmpty(),
                userEmail = user.email.orEmpty(),
                themePrefs = themePrefs,
                themeMode = themeMode,
                isDarkNow = isDarkNow,
            )
        }
    }
}

@Composable
private fun AuthenticatedClassApp(
    userId: String,
    userDisplayName: String,
    userEmail: String,
    themePrefs: ThemePreferences,
    themeMode: ThemeMode,
    isDarkNow: Boolean,
) {
    val vm: ClassViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                ClassViewModel(
                    repository = ClassRepository(app),
                    themePrefs = themePrefs,
                    currentUserId = userId,
                    userDisplayNameFallback = userDisplayName,
                    userEmailFallback = userEmail,
                )
            }
        },
    )

    val snapshot by vm.dataState.collectAsStateWithLifecycle()
    val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()
    val selectedStandardId by vm.selectedStandardId.collectAsStateWithLifecycle()
    var showProfile by remember { mutableStateOf(false) }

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

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                showProfile -> {
                    ProfileScreen(
                        snapshot = snapshot,
                        syncStatus = syncStatus,
                        themeMode = themeMode,
                        onBack = { showProfile = false },
                        onSaveProfile = { name, school, mode -> vm.updateProfile(name, school, mode) },
                        onSetTheme = { vm.setThemeMode(it) },
                        onSyncNow = { vm.startSync() },
                        onBuildBackupJson = { vm.buildBackupJson() },
                        onImportBackupJson = { vm.importBackupJson(it) },
                        onDeleteAccountData = { cb -> vm.deleteAccountData(cb) },
                        onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                    )
                }

                activeStandard != null -> {
                    val stdId = activeStandard.id
                    StandardDetailScreen(
                        schoolName = snapshot.profile?.schoolName.orEmpty(),
                        standard = activeStandard,
                        subjects = snapshot.subjects.filter { it.standardId == stdId },
                        students = snapshot.students.filter { it.standardId == stdId },
                        attendanceSheets = snapshot.attendanceSheets.filter { it.standardId == stdId },
                        tests = snapshot.tests.filter { it.standardId == stdId },
                        onBack = { vm.openStandard(null) },
                        onAddStudent = { name, subs, onErr -> vm.addStudent(stdId, name, subs, onErr) },
                        onBulkAddStudents = { raw, subs -> vm.bulkAddStudents(stdId, raw, subs) },
                        onUpdateStudent = { stu, name, subs, onErr -> vm.updateStudent(stu, name, subs, onErr) },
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
                    )
                }

                else -> {
                    HomeScreen(
                        snapshot = snapshot,
                        syncStatus = syncStatus,
                        currentThemeMode = themeMode,
                        isDarkNow = isDarkNow,
                        onToggleTheme = {
                            val next = if (isDarkNow) ThemeMode.LIGHT else ThemeMode.DARK
                            vm.setThemeMode(next)
                        },
                        onOpenProfile = { showProfile = true },
                        onOpenStandard = { vm.openStandard(it) },
                        onAddStandard = { vm.addStandard(it) },
                        onRenameStandard = { id, name -> vm.renameStandard(id, name) },
                        onDeleteStandard = { vm.deleteStandard(it) },
                    )
                }
            }
        }
    }
}
