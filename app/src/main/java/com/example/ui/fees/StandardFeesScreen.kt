package com.example.ui.fees

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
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
import com.example.data.FeeStats
import com.example.data.FeeStatus
import com.example.data.StandardItem
import com.example.data.StudentItem
import com.example.data.computeFeeStats
import com.example.data.formatFeeAmount
import com.example.export.ParentMessageItem
import com.example.export.ParentMessenger
import com.example.ui.components.AddFeePaymentDialog
import com.example.ui.components.BulkSetFeesDialog
import com.example.ui.components.EditStudentFeesDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MessageQueueDialog
import com.example.ui.components.QuickAddUpdateFeePickerDialog
import com.example.ui.components.StatTile
import com.example.ui.state.ClassDataSnapshot
import com.example.ui.theme.BrandIndigo
import com.example.ui.theme.extColors
import kotlin.math.roundToInt

private enum class ClassFeeFilter(val label: String) {
    ALL("All"),
    PENDING("With Due"),
    PAID("Fully Paid"),
    NOT_SET("Not Set"),
}

private enum class ClassFeeSort(val label: String) {
    HIGHEST_DUE("Highest due"),
    NAME("Name"),
    COLLECTION_PCT("Lowest %"),
}

private data class StandardFeeSummary(
    val standard: StandardItem,
    val students: List<StudentItem>,
    val stats: FeeStats,
    val notSetCount: Int,
    val pendingStudents: List<StudentItem>,
) {
    val hasFeesConfigured: Boolean get() = stats.totalExpected > 0.0
    val isFullyPaid: Boolean get() = hasFeesConfigured && stats.totalPending <= 0.0
    val collectionFraction: Float
        get() = if (stats.totalExpected <= 0.0) 0f
        else (stats.totalCollected / stats.totalExpected).toFloat().coerceIn(0f, 1f)
    val collectionPercent: Int get() = (collectionFraction * 100f).roundToInt()
}

@Composable
fun StandardFeesScreen(
    snapshot: ClassDataSnapshot,
    onBack: () -> Unit,
    onOpenStandardFees: (String) -> Unit,
    onUpdateStudentFees: (StudentItem, String, Double, Double, String) -> Unit,
    onAddFeePayment: (StudentItem, Double, String?) -> Unit,
    onBulkSetFees: (String, Double, String, Boolean) -> Unit,
    onMessage: (String) -> Unit,
) {
    BackHandler(onBack = onBack)

    var activeFilter by remember { mutableStateOf(ClassFeeFilter.ALL) }
    var activeSort by remember { mutableStateOf(ClassFeeSort.HIGHEST_DUE) }
    var queueTitle by remember { mutableStateOf("Fee Reminders") }
    var queueSubtitle by remember { mutableStateOf("") }
    var reminderItems by remember { mutableStateOf<List<ParentMessageItem>?>(null) }

    var showQuickPicker by remember { mutableStateOf(false) }
    var bulkTargetStandard by remember { mutableStateOf<StandardItem?>(null) }
    var editingStudent by remember { mutableStateOf<StudentItem?>(null) }
    var payingStudent by remember { mutableStateOf<StudentItem?>(null) }

    val schoolName = snapshot.profile?.schoolName.orEmpty()

    val summaries by remember(snapshot.standards, snapshot.students) {
        derivedStateOf {
            snapshot.standards.map { std ->
                val classStudents = snapshot.students.filter { it.standardId == std.id }
                StandardFeeSummary(
                    standard = std,
                    students = classStudents,
                    stats = computeFeeStats(classStudents),
                    notSetCount = classStudents.count { it.feeStatus == FeeStatus.NOT_SET },
                    pendingStudents = classStudents.filter { it.totalFees > 0.0 && it.pendingFees > 0.0 },
                )
            }
        }
    }

    val overallStats by remember(snapshot.students) {
        derivedStateOf { computeFeeStats(snapshot.students) }
    }

    val allPendingPairs by remember(summaries) {
        derivedStateOf {
            summaries.flatMap { summary ->
                summary.pendingStudents.map { stu -> summary.standard.name to stu }
            }
        }
    }

    val overallFraction = if (overallStats.totalExpected <= 0.0) 0f
    else (overallStats.totalCollected / overallStats.totalExpected).toFloat().coerceIn(0f, 1f)
    val overallPercent = (overallFraction * 100f).roundToInt()

    val filteredSummaries by remember(summaries, activeFilter, activeSort) {
        derivedStateOf {
            val filtered = when (activeFilter) {
                ClassFeeFilter.ALL -> summaries
                ClassFeeFilter.PENDING -> summaries.filter { it.stats.totalPending > 0.0 }
                ClassFeeFilter.PAID -> summaries.filter { it.isFullyPaid }
                ClassFeeFilter.NOT_SET -> summaries.filter { !it.hasFeesConfigured }
            }
            when (activeSort) {
                ClassFeeSort.HIGHEST_DUE -> filtered.sortedWith(
                    compareByDescending<StandardFeeSummary> { it.stats.totalPending }
                        .thenBy { it.standard.name.lowercase() }
                )
                ClassFeeSort.NAME -> filtered.sortedBy { it.standard.name.lowercase() }
                ClassFeeSort.COLLECTION_PCT -> filtered.sortedWith(
                    compareBy<StandardFeeSummary> { if (it.hasFeesConfigured) it.collectionPercent else 101 }
                        .thenByDescending { it.stats.totalPending }
                        .thenBy { it.standard.name.lowercase() }
                )
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            if (snapshot.standards.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { showQuickPicker = true },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Add / Update Fee", fontWeight = FontWeight.SemiBold) },
                    containerColor = BrandIndigo,
                    contentColor = Color.White,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .testTag("add_update_fee_fab"),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Blue → Purple Gradient Top Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.extColors.headerGradient)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .align(Alignment.Center),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("fees_overview_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to home",
                            tint = Color.White,
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Fees by Class",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${snapshot.standards.size} standard${if (snapshot.standards.size == 1) "" else "s"} • ${overallStats.paidCount} paid • ${overallStats.unpaidOrPartialCount} due",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE0E7FF),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .align(Alignment.CenterHorizontally),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Overall Summary Card
                item(key = "overall_fees_card", contentType = "overall_summary") {
                    val animOverall by animateFloatAsState(
                        targetValue = overallFraction,
                        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
                        label = "overall_fee_progress",
                    )
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(22.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AccountBalanceWallet,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "All Standards Summary",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = if (overallStats.totalExpected > 0.0) {
                                                "$overallPercent% collected across all classes"
                                            } else {
                                                "No fees assigned yet"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (overallStats.totalExpected > 0.0) {
                                    val pctColor = when {
                                        overallPercent >= 100 -> MaterialTheme.extColors.greenText
                                        overallPercent >= 50 -> MaterialTheme.extColors.yellowText
                                        else -> MaterialTheme.extColors.redText
                                    }
                                    val pctBg = when {
                                        overallPercent >= 100 -> MaterialTheme.extColors.greenBg
                                        overallPercent >= 50 -> MaterialTheme.extColors.yellowBg
                                        else -> MaterialTheme.extColors.redBg
                                    }
                                    Surface(shape = RoundedCornerShape(50), color = pctBg) {
                                        Text(
                                            text = "$overallPercent%",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = pctColor,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                StatTile(
                                    label = "Total",
                                    value = formatFeeAmount(overallStats.totalExpected),
                                    valueColor = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                StatTile(
                                    label = "Collected",
                                    value = formatFeeAmount(overallStats.totalCollected),
                                    valueColor = MaterialTheme.extColors.greenText,
                                    bgColor = MaterialTheme.extColors.greenBg,
                                    modifier = Modifier.weight(1f),
                                )
                                StatTile(
                                    label = "Pending",
                                    value = formatFeeAmount(overallStats.totalPending),
                                    valueColor = MaterialTheme.extColors.redText,
                                    bgColor = MaterialTheme.extColors.redBg,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            LinearProgressIndicator(
                                progress = { animOverall },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = if (overallPercent >= 100 && overallStats.totalExpected > 0.0) {
                                    MaterialTheme.extColors.greenText
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                strokeCap = StrokeCap.Round,
                            )

                            if (allPendingPairs.isNotEmpty()) {
                                Button(
                                    onClick = {
                                        queueTitle = "All Pending Fee Reminders"
                                        val classCount = summaries.count { it.pendingStudents.isNotEmpty() }
                                        queueSubtitle = "${allPendingPairs.size} student${if (allPendingPairs.size == 1) "" else "s"} across $classCount class${if (classCount == 1) "" else "es"}"
                                        reminderItems = allPendingPairs.map { (stdName, stu) ->
                                            ParentMessageItem(
                                                studentId = stu.id,
                                                studentName = "${stu.name} ($stdName)",
                                                parentPhone = stu.parentPhone,
                                                message = ParentMessenger.buildFeeReminderMessage(stu, stdName, schoolName),
                                                badgeText = "${formatFeeAmount(stu.pendingFees)} due",
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("remind_all_classes_button"),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Remind All Due (${allPendingPairs.size})",
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Filter & Sort Chips
                item(key = "fees_filter_sort", contentType = "filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ClassFeeFilter.entries.forEach { filter ->
                                val count = when (filter) {
                                    ClassFeeFilter.ALL -> summaries.size
                                    ClassFeeFilter.PENDING -> summaries.count { it.stats.totalPending > 0.0 }
                                    ClassFeeFilter.PAID -> summaries.count { it.isFullyPaid }
                                    ClassFeeFilter.NOT_SET -> summaries.count { !it.hasFeesConfigured }
                                }
                                FilterChip(
                                    selected = activeFilter == filter,
                                    onClick = { activeFilter = filter },
                                    label = { Text("${filter.label} ($count)") },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "Sort classes",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Sort:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ClassFeeSort.entries.forEach { sort ->
                                FilterChip(
                                    selected = activeSort == sort,
                                    onClick = { activeSort = sort },
                                    label = { Text(sort.label, style = MaterialTheme.typography.labelMedium) },
                                )
                            }
                        }
                    }
                }

                if (filteredSummaries.isEmpty()) {
                    item(key = "empty_class_fees", contentType = "empty") {
                        EmptyStateCard(
                            icon = Icons.Rounded.School,
                            title = if (summaries.isEmpty()) "No classes added yet" else "No classes match this filter",
                            subtitle = if (summaries.isEmpty()) {
                                "Add a standard on the Home screen and assign student fees to track class-wise updates here."
                            } else {
                                "Switch to another filter above to see all standards."
                            },
                        )
                    }
                } else {
                    items(
                        items = filteredSummaries,
                        key = { it.standard.id },
                        contentType = { "class_fee_card" },
                    ) { item ->
                        StandardFeeCard(
                            summary = item,
                            onOpenFees = { onOpenStandardFees(item.standard.id) },
                            onSetOrUpdateClassFees = {
                                if (item.students.isEmpty()) {
                                    onMessage("Add students in ${item.standard.name} first.")
                                } else {
                                    bulkTargetStandard = item.standard
                                }
                            },
                            onRemindPending = {
                                if (item.pendingStudents.isEmpty()) {
                                    onMessage("No pending fees in ${item.standard.name}.")
                                } else {
                                    queueTitle = "${item.standard.name} Fee Reminders"
                                    queueSubtitle = "${item.pendingStudents.size} pending student${if (item.pendingStudents.size == 1) "" else "s"}"
                                    reminderItems = item.pendingStudents.map { stu ->
                                        ParentMessageItem(
                                            studentId = stu.id,
                                            studentName = stu.name,
                                            parentPhone = stu.parentPhone,
                                            message = ParentMessenger.buildFeeReminderMessage(stu, item.standard.name, schoolName),
                                            badgeText = "${formatFeeAmount(stu.pendingFees)} due",
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.animateItem(fadeInSpec = tween(180), fadeOutSpec = tween(150)),
                        )
                    }
                }
            }
        }
    }

    if (showQuickPicker) {
        QuickAddUpdateFeePickerDialog(
            standards = snapshot.standards,
            students = snapshot.students,
            onPickBulkForStandard = { std ->
                showQuickPicker = false
                bulkTargetStandard = std
            },
            onPickAddPayment = { stu ->
                showQuickPicker = false
                payingStudent = stu
            },
            onPickEditStudentFee = { stu ->
                showQuickPicker = false
                editingStudent = stu
            },
            onDismiss = { showQuickPicker = false },
        )
    }

    bulkTargetStandard?.let { std ->
        val classStudents = snapshot.students.filter { it.standardId == std.id }
        val unset = classStudents.count { it.feeStatus == FeeStatus.NOT_SET }
        BulkSetFeesDialog(
            standardName = std.name,
            totalStudentCount = classStudents.size,
            unsetStudentCount = unset,
            onApply = { total, dueDate, onlyUnset ->
                onBulkSetFees(std.id, total, dueDate, onlyUnset)
                bulkTargetStandard = null
            },
            onDismiss = { bulkTargetStandard = null },
        )
    }

    editingStudent?.let { target ->
        EditStudentFeesDialog(
            student = target,
            onSave = { phone, total, paid, dueDate ->
                onUpdateStudentFees(target, phone, total, paid, dueDate)
                editingStudent = null
            },
            onDismiss = { editingStudent = null },
        )
    }

    payingStudent?.let { target ->
        AddFeePaymentDialog(
            student = target,
            onAddPayment = { amount, note ->
                onAddFeePayment(target, amount, note)
                payingStudent = null
            },
            onDismiss = { payingStudent = null },
        )
    }

    reminderItems?.let { list ->
        MessageQueueDialog(
            title = queueTitle,
            subtitle = queueSubtitle,
            items = list,
            onMessage = onMessage,
            onDismiss = { reminderItems = null },
        )
    }
}

@Composable
private fun StandardFeeCard(
    summary: StandardFeeSummary,
    onOpenFees: () -> Unit,
    onSetOrUpdateClassFees: () -> Unit,
    onRemindPending: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (badgeBg, badgeFg, badgeText) = when {
        !summary.hasFeesConfigured -> Triple(
            MaterialTheme.extColors.grayBg,
            MaterialTheme.extColors.grayText,
            "Not set",
        )
        summary.isFullyPaid -> Triple(
            MaterialTheme.extColors.greenBg,
            MaterialTheme.extColors.greenText,
            "All Paid • 100%",
        )
        summary.collectionPercent >= 50 -> Triple(
            MaterialTheme.extColors.yellowBg,
            MaterialTheme.extColors.yellowText,
            "${summary.collectionPercent}% Collected",
        )
        else -> Triple(
            MaterialTheme.extColors.redBg,
            MaterialTheme.extColors.redText,
            "${summary.collectionPercent}% Collected",
        )
    }

    val progressColor = when {
        !summary.hasFeesConfigured -> MaterialTheme.colorScheme.outlineVariant
        summary.isFullyPaid -> MaterialTheme.extColors.greenText
        summary.collectionPercent >= 50 -> MaterialTheme.extColors.yellowText
        else -> MaterialTheme.extColors.redText
    }
    val animProgress by animateFloatAsState(
        targetValue = summary.collectionFraction,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "class_fee_progress_${summary.standard.id}",
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenFees)
            .testTag("class_fee_card_${summary.standard.id}"),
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
                        .background(MaterialTheme.extColors.headerGradient),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.School,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.standard.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append("${summary.students.size} student${if (summary.students.size == 1) "" else "s"}")
                            if (summary.hasFeesConfigured) {
                                append(" • ${summary.stats.paidCount} paid • ${summary.stats.unpaidOrPartialCount} due")
                            }
                            if (summary.notSetCount > 0 && summary.hasFeesConfigured) {
                                append(" • ${summary.notSetCount} unset")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(shape = RoundedCornerShape(50), color = badgeBg) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            if (summary.hasFeesConfigured) {
                LinearProgressIndicator(
                    progress = { animProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(50)),
                    color = progressColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MiniAmountBox(
                        label = "Total",
                        value = formatFeeAmount(summary.stats.totalExpected),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    MiniAmountBox(
                        label = "Paid",
                        value = formatFeeAmount(summary.stats.totalCollected),
                        color = MaterialTheme.extColors.greenText,
                        modifier = Modifier.weight(1f),
                    )
                    MiniAmountBox(
                        label = "Due",
                        value = formatFeeAmount(summary.stats.totalPending),
                        color = MaterialTheme.extColors.redText,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onSetOrUpdateClassFees,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Icon(
                        imageVector = if (summary.hasFeesConfigured) Icons.Rounded.Edit else Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (summary.hasFeesConfigured) "Update Fees" else "Add Fees",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (summary.pendingStudents.isNotEmpty()) {
                    Button(
                        onClick = onRemindPending,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Remind (${summary.pendingStudents.size})",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Button(
                        onClick = onOpenFees,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = "Open Fees",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniAmountBox(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
