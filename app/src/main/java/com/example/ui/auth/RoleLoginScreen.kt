package com.example.ui.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CloudParentReport
import com.example.data.DEFAULT_CLASS_NAME
import com.example.data.StudentItem
import com.example.data.ThemeMode
import com.example.data.UserRole
import com.example.data.isValidParentPin
import com.example.data.normalizeCustomId
import com.example.data.sanitizeParentPin
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandIndigo
import com.example.ui.theme.BrandPurple
import com.example.ui.theme.extColors
import kotlinx.coroutines.launch

@Composable
fun RoleLoginScreen(
    teacherName: String,
    schoolName: String,
    studentCount: Int,
    hasOwnerPin: Boolean,
    cloudUserEmail: String?,
    isCloudSignedIn: Boolean,
    isGoogleSigningIn: Boolean,
    currentThemeMode: ThemeMode,
    isDarkNow: Boolean,
    onToggleTheme: () -> Unit,
    onGoogleSignIn: () -> Unit,
    onVerifyOwnerPin: suspend (String) -> Boolean,
    onFindStudentByCustomIdAndPin: (String, String) -> StudentItem?,
    onFetchCloudParentReport: suspend (String, String) -> Result<CloudParentReport?>,
    onOwnerLoginSuccess: () -> Unit,
    onParentLoginSuccess: (StudentItem) -> Unit,
    onCloudParentLoginSuccess: (String, String, CloudParentReport) -> Unit,
) {
    var selectedRole by rememberSaveable { mutableStateOf(UserRole.OWNER) }
    var ownerPin by remember { mutableStateOf("") }
    var pinVisible by remember { mutableStateOf(false) }
    var ownerError by remember { mutableStateOf<String?>(null) }
    var verifyingPin by remember { mutableStateOf(false) }

    var studentIdInput by rememberSaveable { mutableStateOf("") }
    var parentPinInput by rememberSaveable { mutableStateOf("") }
    var parentPinVisible by remember { mutableStateOf(false) }
    var parentError by remember { mutableStateOf<String?>(null) }
    var fetchingReport by remember { mutableStateOf(false) }

    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    val heroBrush = remember {
        Brush.linearGradient(colors = listOf(BrandBlue, BrandIndigo, BrandPurple))
    }

    fun submitOwner() {
        focusManager.clearFocus()
        if (!hasOwnerPin) {
            ownerError = null
            onOwnerLoginSuccess()
            return
        }
        if (ownerPin.trim().isEmpty()) {
            ownerError = "Enter your Owner PIN."
            return
        }
        if (verifyingPin) return
        verifyingPin = true
        scope.launch {
            val ok = onVerifyOwnerPin(ownerPin)
            verifyingPin = false
            if (ok) {
                ownerError = null
                ownerPin = ""
                onOwnerLoginSuccess()
            } else {
                ownerError = "Incorrect PIN. Please try again."
            }
        }
    }

    fun submitParent() {
        focusManager.clearFocus()
        val normalized = normalizeCustomId(studentIdInput)
        val cleanPin = sanitizeParentPin(parentPinInput)
        if (normalized.isEmpty()) {
            parentError = "Enter your child's Student ID."
            return
        }
        if (!isValidParentPin(cleanPin)) {
            parentError = "Enter the 4 to 6 digit Access PIN provided by Educate Academy."
            return
        }
        if (fetchingReport) return

        // Prefer live cloud lookup when signed in with Google so parents see updates from any device.
        if (isCloudSignedIn) {
            fetchingReport = true
            parentError = null
            scope.launch {
                val res = onFetchCloudParentReport(normalized, cleanPin)
                fetchingReport = false
                val cloudReport = res.getOrNull()
                if (cloudReport != null) {
                    onCloudParentLoginSuccess(normalized, cleanPin, cloudReport)
                    return@launch
                }
                // Fallback to on-device student record if offline or not yet synced (still requires matching PIN!).
                val localMatch = onFindStudentByCustomIdAndPin(normalized, cleanPin)
                if (localMatch != null) {
                    onParentLoginSuccess(localMatch)
                } else if (res.isFailure) {
                    parentError = "Offline or unable to reach cloud right now. Check your internet connection and try again."
                } else {
                    parentError = "Invalid Student ID or Access PIN. Please verify both with Educate Academy."
                }
            }
            return
        }

        // Not signed in with Google yet: check local phone database with both ID and PIN.
        val match = onFindStudentByCustomIdAndPin(normalized, cleanPin)
        if (match != null) {
            parentError = null
            onParentLoginSuccess(match)
        } else {
            parentError = if (studentCount == 0) {
                "Sign in with Google above to load your child's live report from the cloud."
            } else {
                "Invalid Student ID or Access PIN on this device. Sign in with Google for live cloud lookup."
            }
        }
    }

    val titleName = schoolName.ifBlank { DEFAULT_CLASS_NAME }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Gradient Hero Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                .background(heroBrush),
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f),
                    radius = size.width * 0.36f,
                    center = Offset(size.width * 0.14f, size.height * 0.15f),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.07f),
                    radius = size.width * 0.42f,
                    center = Offset(size.width * 0.9f, size.height * 0.88f),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier.testTag("login_theme_toggle"),
                    ) {
                        Icon(
                            imageVector = if (isDarkNow) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "Toggle theme (${currentThemeMode.label})",
                            tint = Color.White,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.White,
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.School,
                            contentDescription = titleName,
                            tint = BrandIndigo,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = titleName,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Sign in as Owner or Parent",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFE0E7FF),
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Login Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Segmented Role Switcher
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(18.dp)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RoleTabButton(
                        label = "Owner Login",
                        icon = Icons.Rounded.AdminPanelSettings,
                        selected = selectedRole == UserRole.OWNER,
                        onClick = {
                            selectedRole = UserRole.OWNER
                            parentError = null
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("login_tab_owner"),
                    )
                    RoleTabButton(
                        label = "Parent Login",
                        icon = Icons.Rounded.FamilyRestroom,
                        selected = selectedRole == UserRole.PARENT,
                        onClick = {
                            selectedRole = UserRole.PARENT
                            ownerError = null
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("login_tab_parent"),
                    )
                }
            }

            // Animated Form Card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(24.dp)),
            ) {
                AnimatedContent(
                    targetState = selectedRole,
                    transitionSpec = {
                        val forward = targetState == UserRole.PARENT
                        (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { if (forward) it / 5 else -it / 5 } +
                            fadeIn(tween(180))) togetherWith
                            (slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { if (forward) -it / 5 else it / 5 } +
                                fadeOut(tween(140)))
                    },
                    label = "login_role_transition",
                ) { role ->
                    if (role == UserRole.OWNER) {
                        OwnerLoginPanel(
                            teacherName = teacherName,
                            schoolName = titleName,
                            hasOwnerPin = hasOwnerPin,
                            cloudUserEmail = cloudUserEmail,
                            isCloudSignedIn = isCloudSignedIn,
                            isGoogleSigningIn = isGoogleSigningIn,
                            ownerPin = ownerPin,
                            pinVisible = pinVisible,
                            error = ownerError,
                            verifying = verifyingPin,
                            onPinChange = {
                                ownerPin = it.filter(Char::isDigit).take(6)
                                ownerError = null
                            },
                            onTogglePinVisible = { pinVisible = !pinVisible },
                            onGoogleSignIn = onGoogleSignIn,
                            onSubmit = { submitOwner() },
                        )
                    } else {
                        ParentLoginPanel(
                            studentIdInput = studentIdInput,
                            parentPinInput = parentPinInput,
                            pinVisible = parentPinVisible,
                            isCloudSignedIn = isCloudSignedIn,
                            cloudUserEmail = cloudUserEmail,
                            isGoogleSigningIn = isGoogleSigningIn,
                            fetching = fetchingReport,
                            error = parentError,
                            onStudentIdChange = {
                                studentIdInput = normalizeCustomId(it)
                                parentError = null
                            },
                            onParentPinChange = {
                                parentPinInput = sanitizeParentPin(it)
                                parentError = null
                            },
                            onTogglePinVisible = { parentPinVisible = !parentPinVisible },
                            onGoogleSignIn = onGoogleSignIn,
                            onSubmit = { submitParent() },
                        )
                    }
                }
            }

            // Cloud Storage Info Note
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (selectedRole == UserRole.OWNER) {
                            if (isCloudSignedIn) {
                                "Cloud sync is active for $titleName. Your existing students, marks, attendance, and fees are backed up automatically and work offline too."
                            } else {
                                "Sign in with Google to back up $titleName to the cloud and sync across phones. Your existing on-device records are uploaded automatically."
                            }
                        } else {
                            if (isCloudSignedIn) {
                                "Connected to cloud. Enter your child's Student ID and 4–6 digit Access PIN to view live updates automatically. No list of other students is ever shown."
                            } else {
                                "Sign in with Google to stream your child's live report from any phone, or enter their Student ID & Access PIN if saved on this device."
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoleTabButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        shadowElevation = if (selected) 2.dp else 0.dp,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OwnerLoginPanel(
    teacherName: String,
    schoolName: String,
    hasOwnerPin: Boolean,
    cloudUserEmail: String?,
    isCloudSignedIn: Boolean,
    isGoogleSigningIn: Boolean,
    ownerPin: String,
    pinVisible: Boolean,
    error: String?,
    verifying: Boolean,
    onPinChange: (String) -> Unit,
    onTogglePinVisible: () -> Unit,
    onGoogleSignIn: () -> Unit,
    onSubmit: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AdminPanelSettings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Welcome, ${teacherName.ifBlank { "Teacher" }}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$schoolName • Full Access",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Cloud Backup Status / Google Sign-In
        if (isCloudSignedIn) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.extColors.greenBg,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.extColors.greenText,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Cloud Sync Active • ${cloudUserEmail.orEmpty().ifBlank { "Google Account" }}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.extColors.greenText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            OutlinedButton(
                onClick = onGoogleSignIn,
                enabled = !isGoogleSigningIn,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("owner_google_signin_button"),
            ) {
                if (isGoogleSigningIn) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Connecting to Google...")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Sign in with Google (Cloud Sync)",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (hasOwnerPin) {
            OutlinedTextField(
                value = ownerPin,
                onValueChange = onPinChange,
                label = { Text("Owner PIN") },
                placeholder = { Text("Enter 4–6 digit PIN") },
                leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = onTogglePinVisible) {
                        Icon(
                            imageVector = if (pinVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (pinVisible) "Hide PIN" else "Show PIN",
                        )
                    }
                },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { msg -> { Text(msg) } },
                visualTransformation = if (pinVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("owner_pin_input"),
            )
        } else {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Default Owner access is ready. You can set an optional Owner PIN in Settings to lock editing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        Button(
            onClick = onSubmit,
            enabled = !verifying,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrandIndigo, contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("owner_login_button"),
        ) {
            Text(
                text = if (hasOwnerPin) "Unlock Owner Access" else "Continue as Owner",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ParentLoginPanel(
    studentIdInput: String,
    parentPinInput: String,
    pinVisible: Boolean,
    isCloudSignedIn: Boolean,
    cloudUserEmail: String?,
    isGoogleSigningIn: Boolean,
    fetching: Boolean,
    error: String?,
    onStudentIdChange: (String) -> Unit,
    onParentPinChange: (String) -> Unit,
    onTogglePinVisible: () -> Unit,
    onGoogleSignIn: () -> Unit,
    onSubmit: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.FamilyRestroom,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Parent Portal",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Read-only • Attendance, Marks & Fees",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (isCloudSignedIn) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.extColors.greenBg,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.extColors.greenText,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Live Cloud Lookup Ready (${cloudUserEmail.orEmpty().ifBlank { "Google" }})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.extColors.greenText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            OutlinedButton(
                onClick = onGoogleSignIn,
                enabled = !isGoogleSigningIn,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("parent_google_signin_button"),
            ) {
                if (isGoogleSigningIn) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Signing in...")
                } else {
                    Icon(Icons.Rounded.CloudQueue, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Sign in with Google for Live Report",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        OutlinedTextField(
            value = studentIdInput,
            onValueChange = onStudentIdChange,
            label = { Text("Child's Student ID") },
            placeholder = { Text("e.g. CLS-2026-042") },
            leadingIcon = { Icon(Icons.Rounded.Badge, contentDescription = null) },
            singleLine = true,
            isError = error != null && studentIdInput.isBlank(),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Next,
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("parent_student_id_input"),
        )

        OutlinedTextField(
            value = parentPinInput,
            onValueChange = onParentPinChange,
            label = { Text("Access PIN (4–6 digits)") },
            placeholder = { Text("Enter child's access PIN") },
            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
            trailingIcon = {
                IconButton(onClick = onTogglePinVisible) {
                    Icon(
                        imageVector = if (pinVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (pinVisible) "Hide PIN" else "Show PIN",
                    )
                }
            },
            singleLine = true,
            isError = error != null,
            supportingText = error?.let { msg -> { Text(msg) } }
                ?: { Text("Both Student ID and Access PIN are required for private access.") },
            visualTransformation = if (pinVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("parent_pin_input"),
        )

        Button(
            onClick = onSubmit,
            enabled = !fetching,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("parent_login_button"),
        ) {
            if (fetching) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Loading Report...", fontWeight = FontWeight.Bold)
            } else {
                Text(
                    text = "View My Child's Report",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
