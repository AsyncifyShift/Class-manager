package com.example.ui.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DEFAULT_CLASS_NAME
import com.example.data.FeeStats
import com.example.data.StandardItem
import com.example.data.ThemeMode
import com.example.data.computeFeeStats
import com.example.data.formatFeeAmount
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatTile
import com.example.ui.state.ClassDataSnapshot
import com.example.ui.theme.BrandIndigo
import com.example.ui.theme.extColors

@Composable
fun HomeScreen(
    snapshot: ClassDataSnapshot,
    currentThemeMode: ThemeMode,
    isDarkNow: Boolean,
    isCloudSignedIn: Boolean = false,
    cloudSynced: Boolean = false,
    isMigrating: Boolean = false,
    syncError: String? = null,
    onMigrateLocalToCloud: () -> Unit = {},
    onToggleTheme: () -> Unit,
    onSwitchAccount: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenFeesOverview: () -> Unit,
    onOpenStandard: (String) -> Unit,
    onAddStandard: (String) -> Unit,
    onRenameStandard: (String, String) -> Unit,
    onDeleteStandard: (String) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingStandard by remember { mutableStateOf<StandardItem?>(null) }
    var deletingStandard by remember { mutableStateOf<StandardItem?>(null) }

    val teacherName = snapshot.profile?.displayName?.ifBlank { "Teacher" } ?: "Teacher"
    val schoolName = snapshot.profile?.schoolName?.ifBlank { DEFAULT_CLASS_NAME } ?: DEFAULT_CLASS_NAME
    val overallFeeStats = remember(snapshot.students) { computeFeeStats(snapshot.students) }
    val standardSummaries = remember(
        snapshot.standards,
        snapshot.students,
        snapshot.subjects,
        snapshot.attendanceSheets,
        snapshot.tests,
    ) {
        val studentsByStd = snapshot.students.groupBy { it.standardId }
        val subjectsByStd = snapshot.subjects.groupingBy { it.standardId }.eachCount()
        val sheetsByStd = snapshot.attendanceSheets.groupingBy { it.standardId }.eachCount()
        val testsByStd = snapshot.tests.groupingBy { it.standardId }.eachCount()
        snapshot.standards.map { std ->
            val clsStudents = studentsByStd[std.id].orEmpty()
            StandardCardSummary(
                standard = std,
                studentCount = clsStudents.size,
                subjectCount = subjectsByStd[std.id] ?: 0,
                sheetCount = sheetsByStd[std.id] ?: 0,
                testCount = testsByStd[std.id] ?: 0,
                feeStats = computeFeeStats(clsStudents),
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Add Standard", fontWeight = FontWeight.SemiBold) },
                containerColor = BrandIndigo,
                contentColor = Color.White,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("add_standard_fab"),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Blue → Purple Gradient Header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.extColors.headerGradient)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .align(Alignment.Center),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = schoolName,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFE0E7FF),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Hello, $teacherName",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = onToggleTheme,
                            modifier = Modifier.testTag("theme_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (isDarkNow) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = "Toggle theme (${currentThemeMode.label})",
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = onSwitchAccount,
                            modifier = Modifier.testTag("switch_account_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "Switch login or log out",
                                tint = Color.White,
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.22f),
                            onClick = onOpenProfile,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("profile_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Open settings and profile",
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Cloud / Local Storage Status Pill
                    val (statusIcon, statusText) = when {
                        isMigrating -> Icons.Rounded.CloudSync to "Syncing to Cloud..."
                        isCloudSignedIn && cloudSynced -> Icons.Rounded.CloudDone to "Cloud synced • $schoolName"
                        isCloudSignedIn && syncError != null -> Icons.Rounded.CloudOff to "Sync paused • Saved offline"
                        isCloudSignedIn -> Icons.Rounded.CloudSync to "Connecting to Cloud..."
                        else -> Icons.Rounded.PhoneAndroid to "Saved on this phone"
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.18f),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = statusIcon,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Content Body
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .align(Alignment.CenterHorizontally),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Summary Strip
                item(key = "overview_strip", contentType = "overview") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StatTile(
                            label = "Standards",
                            value = snapshot.standards.size.toString(),
                            valueColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        StatTile(
                            label = "Students",
                            value = snapshot.students.size.toString(),
                            valueColor = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f),
                        )
                        StatTile(
                            label = "Tests",
                            value = snapshot.tests.size.toString(),
                            valueColor = MaterialTheme.extColors.greenText,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Class-wise Fees Overview Shortcut
                item(key = "fees_overview_card", contentType = "fees_banner") {
                    FeesOverviewBannerCard(
                        stats = overallFeeStats,
                        standardCount = snapshot.standards.size,
                        onClick = onOpenFeesOverview,
                    )
                }

                // One-Click Cloud Migration Banner (when signed in or local data exists and sync isn't active yet)
                if ((snapshot.standards.isNotEmpty() || snapshot.students.isNotEmpty()) && (!cloudSynced || syncError != null)) {
                    item(key = "cloud_migrate_banner", contentType = "migrate_banner") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(enabled = !isMigrating) {
                                    if (isCloudSignedIn) onMigrateLocalToCloud() else onOpenProfile()
                                }
                                .testTag("home_migrate_cloud_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudSync,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isCloudSignedIn) "Migrate Local Data to Cloud" else "Back up your data to Cloud",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = if (isCloudSignedIn) {
                                            "Tap to push all classes, students, marks, attendance & parent PINs to Firestore."
                                        } else {
                                            "Open Settings to sign in with Google and sync across devices."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "section_label", contentType = "section_label") {
                    Text(
                        text = "Your Standards",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                    )
                }

                if (standardSummaries.isEmpty()) {
                    item(key = "empty_standards", contentType = "empty") {
                        EmptyStateCard(
                            icon = Icons.Rounded.School,
                            title = "No standards yet",
                            subtitle = "Create a class like \"Science 12th\" or \"Commerce 11th\" to manage students, attendance, and marks.",
                            actionLabel = "Create First Standard",
                            onAction = { showAddDialog = true },
                        )
                    }
                } else {
                    items(
                        items = standardSummaries,
                        key = { it.standard.id },
                        contentType = { "standard_card" },
                    ) { summary ->
                        StandardCard(
                            standard = summary.standard,
                            studentCount = summary.studentCount,
                            subjectCount = summary.subjectCount,
                            sheetCount = summary.sheetCount,
                            testCount = summary.testCount,
                            feeStats = summary.feeStats,
                            onClick = { onOpenStandard(summary.standard.id) },
                            onRename = { editingStandard = summary.standard },
                            onDelete = { deletingStandard = summary.standard },
                            modifier = Modifier.animateItem(fadeInSpec = tween(180), fadeOutSpec = tween(150)),
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        StandardNameDialog(
            title = "Add Standard",
            initialName = "",
            confirmLabel = "Create",
            onConfirm = { name ->
                onAddStandard(name)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false },
        )
    }

    editingStandard?.let { target ->
        StandardNameDialog(
            title = "Rename Standard",
            initialName = target.name,
            confirmLabel = "Save",
            onConfirm = { newName ->
                onRenameStandard(target.id, newName)
                editingStandard = null
            },
            onDismiss = { editingStandard = null },
        )
    }

    deletingStandard?.let { target ->
        ConfirmDeleteDialog(
            title = "Delete \"${target.name}\"?",
            message = "Are you sure? All students, subjects, attendance sheets, and marks inside this standard will be permanently deleted.",
            confirmLabel = "Yes, Delete",
            onConfirm = {
                onDeleteStandard(target.id)
                deletingStandard = null
            },
            onDismiss = { deletingStandard = null },
        )
    }
}

private data class StandardCardSummary(
    val standard: StandardItem,
    val studentCount: Int,
    val subjectCount: Int,
    val sheetCount: Int,
    val testCount: Int,
    val feeStats: FeeStats,
)

@Composable
private fun StandardCard(
    standard: StandardItem,
    studentCount: Int,
    subjectCount: Int,
    sheetCount: Int,
    testCount: Int,
    feeStats: FeeStats,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("standard_card_${standard.id}"),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.extColors.headerGradient),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.School,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = standard.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$sheetCount attendance • $testCount marks test${if (testCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onRename) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Rename ${standard.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete ${standard.name}",
                        tint = MaterialTheme.extColors.redText,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    InfoPill(
                        icon = Icons.Rounded.Groups,
                        text = "$studentCount Student${if (studentCount == 1) "" else "s"}",
                    )
                    InfoPill(
                        icon = Icons.Rounded.Book,
                        text = "$subjectCount Subject${if (subjectCount == 1) "" else "s"}",
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                    contentDescription = "Open ${standard.name}",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }

            if (feeStats.totalExpected > 0.0) {
                Spacer(modifier = Modifier.height(8.dp))
                val isPaidAll = feeStats.totalPending <= 0.0
                val feeBg = if (isPaidAll) MaterialTheme.extColors.greenBg else MaterialTheme.extColors.redBg
                val feeFg = if (isPaidAll) MaterialTheme.extColors.greenText else MaterialTheme.extColors.redText
                val feeLabel = if (isPaidAll) {
                    "Fees paid • ${formatFeeAmount(feeStats.totalCollected)}"
                } else {
                    "Fees due ${formatFeeAmount(feeStats.totalPending)} • ${feeStats.unpaidOrPartialCount} student${if (feeStats.unpaidOrPartialCount == 1) "" else "s"}"
                }
                Surface(shape = RoundedCornerShape(50), color = feeBg) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountBalanceWallet,
                            contentDescription = null,
                            tint = feeFg,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = feeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = feeFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeesOverviewBannerCard(
    stats: FeeStats,
    standardCount: Int,
    onClick: () -> Unit,
) {
    val hasFees = stats.totalExpected > 0.0
    val targetFraction = if (!hasFees) 0f else (stats.totalCollected / stats.totalExpected).toFloat().coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "home_fees_progress",
    )
    val percent = (targetFraction * 100f).toInt()

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("fees_by_class_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountBalanceWallet,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Fees by Class",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (hasFees) {
                            "Paid ${formatFeeAmount(stats.totalCollected)} • Due ${formatFeeAmount(stats.totalPending)}"
                        } else {
                            "View & update fees across $standardCount class${if (standardCount == 1) "" else "es"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                    contentDescription = "Open fees by class",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }

            if (hasFees) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LinearProgressIndicator(
                        progress = { animatedFraction },
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = if (stats.totalPending <= 0.0) {
                            MaterialTheme.extColors.greenText
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                    )
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (stats.totalPending <= 0.0) {
                            MaterialTheme.extColors.greenText
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoPill(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StandardNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initialName) { mutableStateOf(initialName) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    error = null
                },
                label = { Text("Standard name (e.g. Science 12th)") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { msg -> { Text(msg) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("standard_name_input"),
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (text.trim().isEmpty()) {
                        error = "Please enter a name."
                    } else {
                        onConfirm(text.trim())
                    }
                },
                modifier = Modifier.testTag("save_standard_button"),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
