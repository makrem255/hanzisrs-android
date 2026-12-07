package com.example.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.os.SystemClock
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.MinTouchTarget
import com.example.data.model.StorageValues
import com.example.data.repository.UserRepository
import com.example.ui.components.DailyLimitStepper
import com.example.ui.components.SegmentedSelector
import com.example.ui.components.SwitchRow
import com.example.ui.components.rememberNotificationRequest
import com.example.ui.theme.AppTheme
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.UpdateCheckUiState
import com.example.util.ContactEmail
import com.example.util.plural
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onLogout: () -> Unit
) {
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val isSlowTts by viewModel.isSlowTts.collectAsStateWithLifecycle()

    // Deliberately its own switch rather than a third row in the TTS card above: these are
    // different settings about different sounds, and a learner who wants words read aloud but no
    // clicks - or clicks but no words - is describing a real preference, not a contradictory one.
    val soundEffectsEnabled by viewModel.soundEffectsEnabled.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val dueCount by viewModel.dueCount.collectAsStateWithLifecycle()
    val updateCheckState by viewModel.updateCheckState.collectAsStateWithLifecycle()

    // Presentation-only countdown ticker for the manual-check cooldown. The
    // controller re-validates the interval against its monotonic clock on
    // every request; this loop merely redraws the remaining seconds while
    // this screen is composed and stops when it leaves composition.
    var cooldownNowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val cooldownEndsAt = updateCheckState.cooldownEndsAtElapsedRealtimeMillis
    LaunchedEffect(cooldownEndsAt) {
        if (cooldownEndsAt != null) {
            while (true) {
                val now = SystemClock.elapsedRealtime()
                cooldownNowElapsed = now
                if (now >= cooldownEndsAt) break
                delay(250)
            }
        }
    }

    // Saveable so turning the phone sideways does not silently re-enable a setting the
    // learner just turned off. It is still not persisted across leaving the screen, which
    // is the honest state of things: this is a local preview switch, not a stored
    // preference, and pretending otherwise would mean inventing a preferences table.
    var notificationPreviewsEnabled by rememberSaveable { mutableStateOf(true) }
    var notificationMessage by remember { mutableStateOf<String?>(null) }

    // Declared here rather than next to the button. It was inside the scrolling `Column`,
    // and a `var` written in a lambda is local to that lambda — so the `AlertDialog` below
    // the column, which is what actually reads and writes it, could not see it.
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }

    // The contact section's feedback, and the snackbar it is shown in. One message at
    // a time, through the same snackbar every other screen in the app uses.
    var contactMessage by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val contactAddress = stringResource(R.string.contact_email)

    LaunchedEffect(contactMessage) {
        contactMessage?.let {
            snackbarHostState.showSnackbar(it)
            contactMessage = null
        }
    }

    // Open the learner's own mail app with the address already filled in.
    //
    // Nothing is sent. The intent opens a draft in whatever mail app the device
    // has, and the learner writes and sends it themselves - an app that quietly
    // sent mail on their behalf would be a different thing from this button.
    val openEmailApp = {
        val intent = ContactEmail.intentFor(contactAddress)
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (noMailApp: ActivityNotFoundException) {
            // A device with no mail app is a real device, not a failure of the app.
            // Say so, and repeat the address so the learner can still reach it.
            contactMessage = context.getString(R.string.contact_no_email_app, contactAddress)
        }
    }

    // Copy the address, for a learner who would rather paste it into whatever they
    // use. The system shows its own confirmation on Android 13 and above; the
    // snackbar is the one for the versions that show nothing.
    val copyEmailAddress = {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        if (clipboard != null) {
            clipboard.setPrimaryClip(
                ClipData.newPlainText("HanziSRS contact email", contactAddress)
            )
            contactMessage = context.getString(R.string.contact_copied)
        } else {
            contactMessage = context.getString(R.string.contact_copy_failed, contactAddress)
        }
    }

    // The permission check and the request live in `rememberNotificationRequest`, shared with
    // the home screen's bell. This screen had its own correct copy inline; the home screen had
    // none, which is why its bell silently did nothing on Android 13+. One rule, one
    // implementation, so the two controls cannot diverge again.
    val requestNotification = rememberNotificationRequest(
        onGranted = { viewModel.sendDueReminderNotification() },
        onDenied = {
            notificationMessage = "Notifications are off. You can enable them in Android system settings."
        }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                // This app bar does not add the status-bar inset itself: the outer
                // Scaffold in MainActivity already padded the whole NavHost by it, and the
                // insets were therefore applied twice - once by that padding and once by
                // TopAppBarDefaults.windowInsets - pushing every title down by an extra
                // ~24-48dp. AuthScreen is the reason this is fixed here rather than by
                // zeroing the outer Scaffold's contentWindowInsets: it has no app bar of its
                // own and depends on that outer padding for its top inset.
                    windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Text(
                        text = "Profile",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppTheme.colors.textPrimary
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = AppTheme.colors.background)
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = AppTheme.colors.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                // A little more room at the foot than at the head: the last control
                // on the page is the one a thumb reaches for on the way out, and the
                // navigation bar sits below it.
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp)
                .testTag("profile_screen"),
            // A tighter rhythm than the 16dp the cards use inside themselves. The
            // space between two cards is not the space between two things in a card,
            // and using one number for both made the page read as a list of equal
            // blocks rather than as groups.
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Group headers keep six full-width cards scannable: account, the daily
            // workload being learned, and the experience controls each read as one group.
            Text(
                text = "Account",
                style = MaterialTheme.typography.titleSmall,
                color = AppTheme.colors.textSecondary
            )
            // User Account Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = AppTheme.colors.card),
                border = androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colors.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(AppTheme.colors.primaryAction),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = currentUser?.displayName?.firstOrNull()?.toString()?.uppercase() ?: "U",
                            color = AppTheme.colors.onPrimaryAction,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentUser?.displayName?.takeIf { it.isNotBlank() }
                                ?: "Chinese learner",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppTheme.colors.textPrimary
                        )
                        Text(
                            // No invented fallback address. It used to be a literal
                            // "learner@hanzisrs.com" shown whenever there was no user, which
                            // is a real-looking identifier for an account that does not
                            // exist. An honest blank beats a plausible fabrication.
                            text = currentUser?.identifier?.takeIf { it.isNotBlank() }
                                ?: "Signed out",
                            fontSize = 12.sp,
                            color = AppTheme.colors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            color = AppTheme.colors.elevated,
                            shape = RoundedCornerShape(6.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colors.border)
                        ) {
                            Text(
                                text = "Local profile · this device",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                // Purple for the classification, as the HSK chip in the
                                // library wears it.
                                color = AppTheme.colors.learningFocus,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Text(
                text = "Learning",
                style = MaterialTheme.typography.titleSmall,
                color = AppTheme.colors.textSecondary,
                // A group starts here, and the space above it says so. Without it
                // a heading sits the same distance from the card above it as from
                // the card below it, and the page reads as one long list.
                modifier = Modifier.padding(top = 10.dp)
            )
            // Daily workload --------------------------------------------------------------------------------
            //
            // These two numbers decide what the app asks the learner to study each day.
            // `DashboardDao` reads them to cap the new words and reviews offered, and the
            // "caught up" judgement is made against the same pair - so they are the app's answer
            // to "what should I do today?", set by nobody.
            //
            // Both were stored, validated (0..200), migrated and consumed, and unreachable from
            // any screen. Every learner was on 10 new words a day for the life of their account,
            // which is a defensible default for an unknown learner and a wrong one for a known
            // one: someone studying for an exam in three weeks and someone dipping in for ten
            // minutes are not served by the same number.
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = AppTheme.colors.card),
                border = androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colors.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = AppTheme.colors.vocabulary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Daily Workload",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppTheme.colors.textPrimary
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "How much the app offers you each day. Reviews come first; new " +
                            "words fill whatever room is left.",
                        fontSize = 12.sp,
                        color = AppTheme.colors.textSecondary,
                        lineHeight = 17.sp
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // `null` while the preference row is still loading, which is different from
                    // "the learner set it to the default". Rendering the default in that window
                    // would show a number as though it were chosen, and a stepper there would
                    // let a tap set a value the learner never looked at.
                    val limits = viewModel.dailyLimits.collectAsStateWithLifecycle().value

                    if (limits == null) {
                        Text(
                            text = "Loading your limits…",
                            fontSize = 13.sp,
                            color = AppTheme.colors.textSecondary
                        )
                    } else {
                        DailyLimitStepper(
                            label = "New words per day",
                            supporting = "Unfamiliar characters introduced at once",
                            value = limits.newWords,
                            minValue = 0,
                            // The offered ceiling, not `MAX_DAILY_LIMIT`. A value above this
                            // can exist — the registration path accepts up to 200 — and the
                            // stepper must render it truthfully rather than showing a number the
                            // learner never chose. "Increase" simply stops being available.
                            maxValue = UserRepository.OFFERED_MAX_NEW_WORDS,
                            step = 5,
                            onValueChange = viewModel::setDailyNewWordLimit,
                            modifier = Modifier.testTag("daily_new_word_limit")
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        DailyLimitStepper(
                            label = "Reviews per day",
                            supporting = "Words already in your collection",
                            value = limits.reviews,
                            minValue = 0,
                            maxValue = UserRepository.OFFERED_MAX_REVIEWS,
                            step = 10,
                            onValueChange = viewModel::setDailyReviewLimit,
                            modifier = Modifier.testTag("daily_review_limit")
                        )

                        // Zero is a legitimate choice - it is how a learner pauses new material
                        // and keeps their retention alive - and without this the screen offers a
                        // setting whose consequence it never explains.
                        if (limits.newWords == 0) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "No new words will be introduced. Words you already " +
                                    "have still come up for review.",
                                fontSize = 11.sp,
                                // Orange for a note that asks the learner to read it:
                                // the attention hue, on the card's white.
                                color = AppTheme.colors.vocabulary
                            )
                        }
                    }
                }
            }

            // Daily Reminder Routine Notification Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = AppTheme.colors.card),
                border = androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colors.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = AppTheme.colors.primaryAction)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                        text = "Review Alert Preview",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppTheme.colors.textPrimary
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Preview the alert shown when you choose to review. Scheduled daily reminders are not configured in this local-only version.",
                        fontSize = 12.sp,
                        color = AppTheme.colors.textSecondary,
                        lineHeight = 17.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // The whole row is the switch, not just the switch.
                    //
                    // The target was already 48dp — but it sat in the right-hand ~15% of a
                    // full-width row, and a phone user aims at the words "Enable alert
                    // previews", which did nothing. `SwitchRow` puts the row on the toggle
                    // and marks it with `Role.Switch`, so it is announced as one control
                    // rather than as a label followed by an unlabelled switch.
                    SwitchRow(
                        checked = notificationPreviewsEnabled,
                        onCheckedChange = { notificationPreviewsEnabled = it },
                        label = "Enable alert previews",
                        supporting = "Android may ask for notification permission",
                        labelColor = AppTheme.colors.textPrimary,
                        supportingColor = AppTheme.colors.textSecondary,
                        modifier = Modifier.testTag("notification_previews_switch")
                    ) {
                        Switch(
                            checked = notificationPreviewsEnabled,
                            // Null: the row owns the interaction, so the switch must not
                            // also claim the tap or the state change would be handled twice.
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = AppTheme.colors.onPrimaryAction,
                                checkedTrackColor = AppTheme.colors.primaryAction,
                                uncheckedThumbColor = AppTheme.colors.textSecondary,
                                uncheckedTrackColor = AppTheme.colors.surfaceAlt
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = requestNotification,
                        colors = ButtonDefaults.buttonColors(
                            // A filled blue, like every other action button in the app.
                            // It was a grey surface carrying a black label, and the
                            // label's own colour was the only thing that made it
                            // look pressable.
                            containerColor = AppTheme.colors.primaryAction,
                            contentColor = AppTheme.colors.onPrimaryAction
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_notification_btn"),
                        enabled = notificationPreviewsEnabled
                    ) {
                        Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            // Was `"$dueCount words due"`, so a learner with exactly one word
                            // due - the most likely moment to be previewing an alert at all -
                            // read "1 words due". `NotificationHelper` fixed the identical
                            // defect in its own string; this was the third site, hand-rolled
                            // because the shared helper was private to `DashboardAggregator`.
                            text = "Preview alert ($dueCount ${plural(dueCount, "word", "words")} due)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (notificationMessage != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(notificationMessage ?: "", color = AppTheme.colors.error, fontSize = 11.sp)
                    }
                }
            }

            // Mandarin Audio & TTS Settings
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = AppTheme.colors.card),
                border = androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colors.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = AppTheme.colors.learningFocus)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Mandarin Speech Synthesis (TTS)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppTheme.colors.textPrimary)
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // The whole row is the switch. See the row above for why.
                    SwitchRow(
                        checked = isSlowTts,
                        onCheckedChange = { viewModel.toggleSlowTts() },
                        label = "Slow pronunciation",
                        supporting = if (isSlowTts) {
                            "0.65× — slower, clearer"
                        } else {
                            "0.90× — natural speed"
                        },
                        labelColor = AppTheme.colors.textPrimary,
                        supportingColor = AppTheme.colors.textSecondary,
                        modifier = Modifier.testTag("slow_tts_switch")
                    ) {
                        Switch(
                            checked = isSlowTts,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = AppTheme.colors.onPrimaryAction,
                                checkedTrackColor = AppTheme.colors.primaryAction,
                                uncheckedThumbColor = AppTheme.colors.textSecondary,
                                uncheckedTrackColor = AppTheme.colors.surfaceAlt
                            )
                        )
                    }
                }
            }

            Text(
                text = "Experience",
                style = MaterialTheme.typography.titleSmall,
                color = AppTheme.colors.textSecondary,
                modifier = Modifier.padding(top = 10.dp)
            )
            // Interface sounds. Held apart from the synthesis card above because it is a
            // different control over a different thing: that one decides how words are spoken,
            // this one decides whether the interface makes noise at all.
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = AppTheme.colors.card),
                border = androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colors.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = AppTheme.colors.success)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Sound Effects", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppTheme.colors.textPrimary)
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Short taps and chimes for taps, reveals and finished sessions. " +
                            "Synthesised for this app, always optional, and never played over " +
                            "your pronunciation audio.",
                        fontSize = 12.sp,
                        color = AppTheme.colors.textSecondary,
                        lineHeight = 17.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // The whole row is the switch, as everywhere else in this screen.
                    SwitchRow(
                        checked = soundEffectsEnabled,
                        onCheckedChange = { viewModel.setSoundEffectsEnabled(it) },
                        label = "Sound Effects",
                        supporting = if (soundEffectsEnabled) {
                            "On — taps, reveals and completions"
                        } else {
                            "Off — the interface stays quiet"
                        },
                        labelColor = AppTheme.colors.textPrimary,
                        supportingColor = AppTheme.colors.textSecondary,
                        modifier = Modifier.testTag("sound_effects_switch")
                    ) {
                        Switch(
                            checked = soundEffectsEnabled,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = AppTheme.colors.onPrimaryAction,
                                checkedTrackColor = AppTheme.colors.primaryAction,
                                uncheckedThumbColor = AppTheme.colors.textSecondary,
                                uncheckedTrackColor = AppTheme.colors.surfaceAlt
                            )
                        )
                    }
                }
            }

            // Appearance. The theme is device-global - it applies before sign-in and
            // survives an account switch - so it lives with the other experience
            // controls rather than in the account card.
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = AppTheme.colors.card),
                border = androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colors.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Contrast,
                            contentDescription = null,
                            tint = AppTheme.colors.learningFocus
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            "Appearance",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppTheme.colors.textPrimary
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Light, dark, or your phone's setting. " +
                            "Applies everywhere immediately and is remembered.",
                        fontSize = 12.sp,
                        color = AppTheme.colors.textSecondary,
                        lineHeight = 17.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    SegmentedSelector(
                        options = StorageValues.ThemeMode.entries,
                        selected = themeMode,
                        onSelect = { viewModel.setThemeMode(it) },
                        label = { mode ->
                            when (mode) {
                                StorageValues.ThemeMode.SYSTEM -> "System"
                                StorageValues.ThemeMode.LIGHT -> "Light"
                                StorageValues.ThemeMode.DARK -> "Dark"
                            }
                        },
                        modifier = Modifier.testTag("theme_mode_selector")
                    )
                }
            }

            // App updates. Manual check only: the button asks the controller,
            // which owns the in-flight guard and the 60-second cooldown. This
            // card only ever shows a version number and release notes — there
            // is deliberately no download or install affordance here.
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = AppTheme.colors.card),
                border = androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colors.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = null,
                            tint = AppTheme.colors.primaryAction
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.update_title),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppTheme.colors.textPrimary
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    val statusTextRes = when (updateCheckState.status) {
                        UpdateCheckUiState.Status.Checking -> R.string.update_checking
                        UpdateCheckUiState.Status.UpToDate -> R.string.update_up_to_date
                        UpdateCheckUiState.Status.Failed -> when (updateCheckState.failure) {
                            UpdateCheckUiState.FailureKind.Network ->
                                R.string.update_failed_network
                            UpdateCheckUiState.FailureKind.RateLimited ->
                                R.string.update_failed_rate_limited
                            UpdateCheckUiState.FailureKind.ServerError ->
                                R.string.update_failed_server
                            UpdateCheckUiState.FailureKind.InvalidRelease ->
                                R.string.update_failed_invalid_release
                            else -> R.string.update_failed_unknown
                        }
                        else -> null
                    }
                    if (statusTextRes != null ||
                        updateCheckState.status == UpdateCheckUiState.Status.UpdateAvailable) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.testTag("update_check_status")
                        ) {
                            if (updateCheckState.status == UpdateCheckUiState.Status.Checking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = if (updateCheckState.status ==
                                    UpdateCheckUiState.Status.UpdateAvailable) {
                                    stringResource(
                                        R.string.update_available_title,
                                        updateCheckState.availableVersionName.orEmpty()
                                    )
                                } else {
                                    stringResource(statusTextRes ?: R.string.update_failed_unknown)
                                },
                                fontSize = 12.sp,
                                color = AppTheme.colors.textSecondary,
                                lineHeight = 17.sp
                            )
                        }
                        if (updateCheckState.status == UpdateCheckUiState.Status.UpdateAvailable) {
                            val notes = updateCheckState.availableReleaseNotes
                            if (!notes.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = notes,
                                    fontSize = 12.sp,
                                    color = AppTheme.colors.textSecondary,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    updateCheckState.lastSuccessfulCheckMillis?.let { lastChecked ->
                        Text(
                            text = stringResource(
                                R.string.update_last_checked,
                                remember(lastChecked) {
                                    SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
                                        .format(Date(lastChecked))
                                }
                            ),
                            fontSize = 12.sp,
                            color = AppTheme.colors.textSecondary,
                            lineHeight = 17.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    val remainingCooldownSeconds = if (cooldownEndsAt == null) {
                        0L
                    } else {
                        val remainingMillis =
                            (cooldownEndsAt - cooldownNowElapsed).coerceAtLeast(0L)
                        (remainingMillis + 999L) / 1_000L
                    }
                    val isChecking =
                        updateCheckState.status == UpdateCheckUiState.Status.Checking
                    Button(
                        onClick = { viewModel.checkForUpdates() },
                        enabled = !isChecking && remainingCooldownSeconds <= 0L,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .testTag("update_check_button")
                    ) {
                        Text(
                            text = when {
                                isChecking -> stringResource(R.string.update_checking)
                                remainingCooldownSeconds > 0L -> stringResource(
                                    R.string.update_try_again,
                                    remainingCooldownSeconds
                                )
                                else -> stringResource(R.string.update_check_button)
                            }
                        )
                    }
                }
            }

            Text(
                text = "AI",
                style = MaterialTheme.typography.titleSmall,
                color = AppTheme.colors.textSecondary,
                modifier = Modifier.padding(top = 10.dp)
            )
            // AI Model Configuration
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = AppTheme.colors.card),
                border = androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colors.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = AppTheme.colors.vocabulary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("AI Content Generation Engine", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppTheme.colors.textPrimary)
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Generates editable word details when a Gemini key is configured; otherwise, the app uses its built-in starter dictionary and character fallback.",
                        fontSize = 12.sp,
                        color = AppTheme.colors.textSecondary,
                        lineHeight = 17.sp
                    )
                }
            }

            // Contact.
            //
            // Where to write to the people who made this app. The address is a real
            // thing a learner can act on - it opens their own mail app, or copies
            // for pasting somewhere else - rather than a line of text that only says
            // where to write.
            Text(
                text = "Contact",
                style = MaterialTheme.typography.titleSmall,
                color = AppTheme.colors.textSecondary,
                modifier = Modifier.padding(top = 10.dp)
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = AppTheme.colors.card),
                border = androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colors.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Email,
                            contentDescription = null,
                            tint = AppTheme.colors.primaryAction
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.contact_title),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppTheme.colors.textPrimary
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = stringResource(R.string.contact_supporting),
                        fontSize = 12.sp,
                        color = AppTheme.colors.textSecondary,
                        lineHeight = 17.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // The whole row is the email action, and the copy control is
                    // inside it rather than beside it: the two are about the same
                    // address, and a learner looking for one of them is looking at
                    // the address.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppTheme.colors.surfaceAlt)
                            .clickable(onClick = openEmailApp)
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp)
                        ) {
                            Text(
                                text = contactAddress,
                                fontSize = 14.sp,
                                color = AppTheme.colors.textPrimary
                            )
                            Text(
                                text = stringResource(R.string.contact_send_email_hint),
                                fontSize = 11.sp,
                                color = AppTheme.colors.textSecondary
                            )
                        }
                        IconButton(
                            onClick = copyEmailAddress,
                            modifier = Modifier.testTag("copy_contact_email")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = stringResource(R.string.contact_copy_email),
                                tint = AppTheme.colors.primaryAction,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Sign Out
            //
            // Confirmed, because this is the one control here that ends the session and
            // cannot be undone from the screen. A mis-tap on a phone is cheap and easy; the
            // consequence of signing out by accident is losing the current session's context
            // and having to authenticate again to get it.
            OutlinedButton(
                onClick = { confirmSignOut = true },
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AppTheme.colors.error),
                border = androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colors.error.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget)
                    .testTag("logout_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Sign out", fontWeight = FontWeight.Medium)
            }

            Spacer(modifier = Modifier.height(30.dp))
        }
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out?", color = AppTheme.colors.textPrimary, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "Your words and review history stay on this device. You will need to " +
                        "sign in again to study.",
                    color = AppTheme.colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSignOut = false
                        viewModel.logout()
                        onLogout()
                    },
                    modifier = Modifier.testTag("confirm_sign_out")
                ) {
                    Text("Sign out", color = AppTheme.colors.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) {
                    Text("Cancel", color = AppTheme.colors.primaryAction)
                }
            },
            containerColor = AppTheme.colors.card,
            shape = RoundedCornerShape(24.dp)
        )
    }
}

