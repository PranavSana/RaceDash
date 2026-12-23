package com.sana.racedash

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import com.sana.racedash.legal.LegalDocuments
import com.sana.racedash.legal.LocalRDLegal
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.selection.selectableGroup
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.*
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.components.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(viewModel: DashboardViewModel, onBack: () -> Unit, accountViewModel: com.sana.racedash.community.AccountViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val onLegal = LocalRDLegal.current
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val local by viewModel.useLocalTime.collectAsStateWithLifecycle()
    val theme by viewModel.themeMode.collectAsStateWithLifecycle()
    val updated by viewModel.lastUpdated.collectAsStateWithLifecycle()
    val prefs by viewModel.notificationPrefs.collectAsStateWithLifecycle()
    val haptics by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val notificationsAvailable by viewModel.notificationsAvailable.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "—" }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { viewModel.refreshNotificationAvailability() }
    val requestPermission = android.os.Build.VERSION.SDK_INT >= 33 &&
        !NotificationAvailability.runtimePermissionGranted(context) && !prefs.permissionRequested
    fun allowNotifications() {
        if (requestPermission) {
            scope.launch {
                viewModel.markNotificationPermissionRequested()
                permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            val intent = if (android.os.Build.VERSION.SDK_INT >= 26) {
                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:${context.packageName}"))
            }
            context.startActivity(intent)
        }
    }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Settings", onBack, onSettings = null)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            com.sana.racedash.community.CommunityAccountSection(accountViewModel)
            SectionHeader("Theme")
            RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                FlowRow(Modifier.fillMaxWidth().padding(12.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                    listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.GREY, ThemeMode.AMOLED).forEach { mode ->
                        PillButton(if (mode == ThemeMode.SYSTEM) "Match device" else mode.label, { viewModel.setThemeMode(mode) }, Modifier.weight(1f),
                            primary = theme == mode, horizontalPadding = 8.dp, selected = theme == mode)
                    }
                }
            }
            SectionHeader("Preferences")
            RDCard(Modifier.padding(horizontal = 16.dp)) {
                SettingToggle("Sessions in your local time", if (local) "On" else "Off. Showing the track’s time.", local) { viewModel.toggleLocalTime() }
                // Turning Haptics back on confirms itself; the Android touch-feedback setting still decides the result.
                SettingToggle("Haptics", "Subtle feedback on taps and switches", haptics, confirmsWhenEnabled = true) { viewModel.toggleHaptics() }
                SettingToggle("Offer to hide results on race weekends", "Keeps the app spoiler-free until you have watched. No account needed.",
                    settings?.offerSpoilerHold ?: true, last = true, onChange = viewModel::offerSpoilerHold)
            }
            SectionHeader("Notifications")
            RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (notificationsAvailable) "Reminders are on" else if (requestPermission) "Never miss lights out" else "Notifications are blocked in Android settings",
                        color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("A reminder before the sessions you choose. Android may deliver it a little late.", color = RD.secondary, fontSize = 13.sp)
                    if (!notificationsAvailable) {
                        PillButton(if (requestPermission) "Allow notifications" else "Open notification settings", { allowNotifications() }, Modifier.padding(top = 4.dp))
                    }
                }
                HorizontalDivider(color = RD.hair)
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RDLabel("Remind me before")
                    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NotificationLeadTime.entries.forEach { lead ->
                            PillButton(lead.label, { viewModel.setNotificationLeadTime(lead) },
                                Modifier.semantics { contentDescription = "${lead.label} before session"; selected = prefs.leadTime == lead },
                                primary = prefs.leadTime == lead, selected = prefs.leadTime == lead, horizontalPadding = 12.dp)
                        }
                    }
                    RDLabel("Sessions", Modifier.padding(top = 8.dp))
                }
                if (context.resources.getBoolean(R.bool.results_ready_enabled)) {
                    SettingToggle("Results ready", "A Grand Prix notification with no results or driver names.",
                        prefs.resultsReady, onChange = viewModel::setResultsReady)
                }
                SettingToggle("Grand Prix", "", prefs.notifyRace, onChange = viewModel::setNotifyRace)
                SettingToggle("Qualifying", "", prefs.notifyQualifying, onChange = viewModel::setNotifyQualifying)
                SettingToggle("Sprint", "", prefs.notifySprint, onChange = viewModel::setNotifySprint)
                SettingToggle("Sprint Qualifying", "", prefs.notifySprintQualifying, last = true, onChange = viewModel::setNotifySprintQualifying)
            }
            SectionHeader("Privacy & Legal")
            RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                LegalDocuments.documents.forEachIndexed { index, document ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button,
                        onClick = rememberHapticClick { onLegal(document.route) }).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(document.title, Modifier.weight(1f), color = RD.ink, fontSize = 14.sp)
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.padding(start = 8.dp).size(18.dp), tint = RD.secondary)
                    }
                    if (index < LegalDocuments.documents.lastIndex) HorizontalDivider(color = RD.hair)
                }
            }
            SectionHeader("About")
            RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                SettingFact("Data source", "OpenF1")
                SettingFact("Seasons covered", "1950 to today")
                SettingFact("Last synced", Freshness.minutesSince(updated)?.let { Freshness.ago(it) } ?: "Not synced")
                SettingFact("Version", version, last = true)
            }
            Caption("Unofficial app. Not associated with the Formula 1 companies.", Modifier.padding(horizontal = 16.dp, vertical = 12.dp), maxLines = 3)
        }
    }
}

@Composable private fun SettingToggle(title: String, description: String, checked: Boolean, confirmsWhenEnabled: Boolean = false, last: Boolean = false, onChange: (Boolean) -> Unit) {
    val haptics = rememberRDHaptics()
    val change: (Boolean) -> Unit = { on ->
        // One Snap per switch; the Haptics row itself may confirm ON even though it is still off at tap time.
        haptics.snap(on, ignoreAppSetting = confirmsWhenEnabled && on)
        onChange(on)
    }
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = RD.ink); if (description.isNotEmpty()) Caption(description, Modifier.padding(top = 3.dp), maxLines = 3) }
        Spacer(Modifier.width(14.dp))
        Box(Modifier.width(36.dp).height(21.dp).background(if (checked) RD.Red else RD.ink.copy(alpha = .15f), RoundedCornerShape(12.dp)).padding(3.dp)) { Box(Modifier.size(15.dp).align(if (checked) Alignment.CenterEnd else Alignment.CenterStart).background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(50))) }
    }
    if (!last) HorizontalDivider(color = RD.hair)
}
@Composable fun SettingFact(label: String, value: String, last: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) { Text(label, fontSize = 13.sp, color = RD.secondary, modifier = Modifier.weight(1f)); Text(value, fontSize = 13.sp, color = RD.ink, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End) }
    if (!last) HorizontalDivider(color = RD.hair)
}
