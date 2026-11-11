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
fun SettingsScreen(viewModel: DashboardViewModel, onBack: () -> Unit, onWidgets: () -> Unit = {}, accountViewModel: com.sana.racedash.community.AccountViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val onLegal = LocalRDLegal.current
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
            RDLabel("RaceDash $version", Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            RDDisplay("Settings", Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            com.sana.racedash.community.CommunityAccountSection(accountViewModel)
            FavoritesSettingsSection(viewModel)
            SectionHeader("Widgets")
            RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClickLabel = "Open home screen widgets",
                    onClick = rememberHapticClick(onClick = onWidgets)).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Home Screen Widgets", color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Caption("Browse every widget and add it to your home screen", Modifier.padding(top = 3.dp), maxLines = 2)
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.padding(start = 8.dp).size(18.dp), tint = RD.secondary)
                }
            }
            SectionHeader("Theme")
            RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(ThemeMode.LIGHT, ThemeMode.GREY, ThemeMode.AMOLED).forEach { mode ->
                            PillButton(mode.label, { viewModel.setThemeMode(mode) }, Modifier.weight(1f).widthIn(min = 96.dp), primary = theme == mode, horizontalPadding = 8.dp, selected = theme == mode)
                        }
                    }
                    PillButton("System", { viewModel.setThemeMode(ThemeMode.SYSTEM) }, Modifier.fillMaxWidth(), primary = theme == ThemeMode.SYSTEM, selected = theme == ThemeMode.SYSTEM)
                    Caption("System follows device appearance.", maxLines = 2)
                }
            }
            SectionHeader("Data")
            RDCard(Modifier.padding(horizontal = 16.dp)) {
                SettingToggle("Session times", if (local) "Showing your local time" else "Showing the track's local time", local) { viewModel.toggleLocalTime() }
            }
            SectionHeader("Feedback")
            RDCard(Modifier.padding(horizontal = 16.dp)) {
                // Turning Haptics back on confirms itself; the Android touch-feedback setting still decides the result.
                SettingToggle("Haptics", if (haptics) "Subtle feedback on taps and switches" else "Off", haptics, confirmsWhenEnabled = true) { viewModel.toggleHaptics() }
            }
            SectionHeader("Notifications")
            RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (notificationsAvailable) "Reminders available" else if (requestPermission) "Allow RaceDash notifications" else "Notifications blocked in Android settings",
                        color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("Local F1 session reminders. Android may deliver them a little late.", color = RD.secondary, fontSize = 13.sp)
                    if (!notificationsAvailable) {
                        TextButton(onClick = rememberHapticClick { allowNotifications() }) {
                            Text(if (requestPermission) "Allow notifications" else "Open notification settings")
                        }
                    }
                }
                HorizontalDivider(color = RD.hair)
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RDLabel("REMIND ME BEFORE")
                    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NotificationLeadTime.entries.forEach { lead ->
                            PillButton(lead.label, { viewModel.setNotificationLeadTime(lead) },
                                Modifier.semantics { contentDescription = "${lead.label} before session"; selected = prefs.leadTime == lead },
                                primary = prefs.leadTime == lead, selected = prefs.leadTime == lead, horizontalPadding = 12.dp)
                        }
                    }
                    RDLabel("SESSIONS", Modifier.padding(top = 8.dp))
                }
                SettingToggle("Race", "Grand Prix reminder", prefs.notifyRace, onChange = viewModel::setNotifyRace)
                SettingToggle("Qualifying", "Qualifying reminder", prefs.notifyQualifying, onChange = viewModel::setNotifyQualifying)
                SettingToggle("Sprint", "Sprint reminder", prefs.notifySprint, onChange = viewModel::setNotifySprint)
                SettingToggle("Sprint Qualifying", "Sprint grid reminder", prefs.notifySprintQualifying, onChange = viewModel::setNotifySprintQualifying)
            }
            SectionHeader("Privacy & Legal")
            RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                LegalDocuments.documents.forEachIndexed { index, document ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button,
                        onClick = rememberHapticClick { onLegal(document.route) }).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(document.title, Modifier.weight(1f), color = RD.ink, fontSize = 13.sp)
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.padding(start = 8.dp).size(18.dp), tint = RD.secondary)
                    }
                    if (index < LegalDocuments.documents.lastIndex) HorizontalDivider(color = RD.hair)
                }
            }
            SectionHeader("About")
            RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                SettingFact("Data source", "OpenF1 → Firebase")
                SettingFact("Historical seasons", "1950 onward")
                SettingFact("Last synced", Freshness.minutesSince(updated)?.let { Freshness.ago(it) } ?: "Not synced")
                SettingFact("Version", version)
            }
            DataFreshness(updated)
            Caption("Unofficial app. Not associated with the Formula 1 companies.", Modifier.padding(horizontal = 16.dp, vertical = 12.dp), maxLines = 3)
        }
    }
}

@Composable private fun SettingToggle(title: String, description: String, checked: Boolean, confirmsWhenEnabled: Boolean = false, onChange: (Boolean) -> Unit) {
    val haptics = rememberRDHaptics()
    val change: (Boolean) -> Unit = { on ->
        // One Snap per switch; the Haptics row itself may confirm ON even though it is still off at tap time.
        haptics.snap(on, ignoreAppSetting = confirmsWhenEnabled && on)
        onChange(on)
    }
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change).heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = RD.ink); Caption(description, Modifier.padding(top = 3.dp), maxLines = 3) }
        Spacer(Modifier.width(14.dp))
        Box(Modifier.width(36.dp).height(21.dp).background(if (checked) RD.Red else RD.ink.copy(alpha = .15f), RoundedCornerShape(12.dp)).padding(3.dp)) { Box(Modifier.size(15.dp).align(if (checked) Alignment.CenterEnd else Alignment.CenterStart).background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(50))) }
    }
    HorizontalDivider(color = RD.hair)
}
@Composable fun SettingFact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) { Text(label, fontSize = 13.sp, color = RD.secondary, modifier = Modifier.weight(1f)); Text(value, fontSize = 13.sp, color = RD.ink, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End) }
    HorizontalDivider(color = RD.hair)
}
