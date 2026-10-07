package com.sana.racedash

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.AccentRed
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Flat, Apple-Music-style settings: red section titles, plain rows with a description, hairline between sections. */
@Composable
fun SettingsScreen(viewModel: DashboardViewModel) {
    val spoilerFree by viewModel.spoilerFreeMode.collectAsStateWithLifecycle()
    val useLocalTime by viewModel.useLocalTime.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val lastUpdated by viewModel.lastUpdated.collectAsStateWithLifecycle()
    val prefs by viewModel.notificationPrefs.collectAsStateWithLifecycle()
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.0" }

    fun reschedule(updated: NotificationPrefs) = NotificationScheduler.scheduleForCalendar(context.applicationContext, races, updated)
    val synced = remember(lastUpdated) { syncedAgo(lastUpdated) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        LargeTitle("Settings")

        SettingsGroup("Appearance") {
            SettingsRow("Theme", "Red is the fixed accent. Choose how RaceDash looks.")
            Row(Modifier.padding(horizontal = ScreenPadding).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.values().forEach { mode ->
                    PillButton(mode.label, { viewModel.setThemeMode(mode) }, primary = themeMode == mode)
                }
            }
        }
        SettingsGroup("Data") {
            SettingsRow("Last synced", synced)
            SettingsRow("Data source", "OpenF1 → Firebase Realtime Database. Historical seasons load straight from OpenF1.")
        }
        SettingsGroup("Experience") {
            SettingsSwitch("Spoiler-free mode", if (spoilerFree) "Results, names and photos are hidden" else "Standings shown normally", spoilerFree) { viewModel.toggleSpoilerFree() }
            SettingsSwitch("Session times", if (useLocalTime) "Showing your local time" else "Showing the track's local time", useLocalTime) { viewModel.toggleLocalTime() }
        }
        SettingsGroup("Notifications") {
            SettingsSwitch("Race", "1 hour before the race", prefs.notifyRace) { viewModel.setNotifyRace(it); reschedule(prefs.copy(notifyRace = it)) }
            SettingsSwitch("Qualifying", "1 hour before qualifying", prefs.notifyQualifying) { viewModel.setNotifyQualifying(it); reschedule(prefs.copy(notifyQualifying = it)) }
            SettingsSwitch("Sprint", "1 hour before the sprint", prefs.notifySprint) { viewModel.setNotifySprint(it); reschedule(prefs.copy(notifySprint = it)) }
            SettingsSwitch("Sprint qualifying", "1 hour before sprint qualifying", prefs.notifySprintQualifying) { viewModel.setNotifySprintQualifying(it); reschedule(prefs.copy(notifySprintQualifying = it)) }
        }
        SettingsGroup("About", last = true) {
            SettingsRow("Version", version)
            SettingsRow("Data", "openf1.org — free and open source")
        }
        Caption("RaceDash is an unofficial app and is not associated with the Formula 1 companies.", modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 16.dp), maxLines = 3)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingsGroup(title: String, last: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AccentRed, modifier = Modifier.padding(start = ScreenPadding, top = 24.dp, bottom = 4.dp))
        content()
        if (!last) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun SettingsRow(title: String, description: String?) {
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = ScreenPadding, vertical = 12.dp)) {
        Text(title, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
        if (description != null) Caption(description, maxLines = 3)
    }
}

@Composable
private fun SettingsSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onChange(!checked) }.padding(horizontal = ScreenPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
            Caption(description, maxLines = 3)
        }
        Spacer(Modifier.width(16.dp))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = AccentRed,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant, uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

private fun syncedAgo(lastUpdated: String): String {
    if (lastUpdated.isEmpty()) return "Never"
    return try {
        val dt = LocalDateTime.parse(lastUpdated.substringBefore("."), DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"))
            .atZone(ZoneOffset.UTC).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
        val mins = Duration.between(dt, LocalDateTime.now()).toMinutes()
        when {
            mins < 2 -> "Just now"
            mins < 60 -> "$mins minutes ago"
            mins < 1440 -> "${mins / 60}h ago"
            else -> "${mins / 1440}d ago"
        }
    } catch (_: Exception) { lastUpdated.substringBefore("T") }
}
