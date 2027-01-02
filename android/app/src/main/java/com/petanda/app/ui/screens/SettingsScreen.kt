package com.petanda.app.ui.screens

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.petanda.app.ThemePreviewCard
import com.petanda.app.data.ScheduleSlot
import com.petanda.app.data.formatGapDuration
import com.petanda.app.data.getMalaysiaNow
import com.petanda.app.data.minToTime12
import com.petanda.app.notifications.ReminderReceiver
import com.petanda.app.ui.PetandaViewModel
import com.petanda.app.ui.UiState
import com.petanda.app.ui.theme.APP_THEMES
import com.petanda.app.ui.theme.LocalAppThemeSpec
import com.petanda.app.widget.PetandaWidgetProvider

@Composable
fun SettingsScreen(
    state: UiState,
    vm: PetandaViewModel,
    onGoogleSignIn: () -> Unit,
) {
    val ctx = LocalContext.current
    val spec = LocalAppThemeSpec.current
    val appWidgetManager = remember(ctx) { AppWidgetManager.getInstance(ctx) }
    val canPinWidget = remember(appWidgetManager) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appWidgetManager.isRequestPinAppWidgetSupported
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            ReminderReceiver.postNotification(ctx, "Petanda Reminders Active", "You'll be alerted before each class.")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Personalize Petanda v1.2.0 — 10 themes, OLED modes & live 2×2 widget.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Theme Gallery (10 Themes + 3 True-Black OLED)
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Theme Gallery", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "True-black OLED modes save battery and sync automatically with your 2×2 widget.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    APP_THEMES.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            pair.forEach { themeItem ->
                                ThemePreviewCard(
                                    spec = themeItem,
                                    selected = state.settings.theme == themeItem.id,
                                    onClick = { vm.updateSettings(state.settings.copy(theme = themeItem.id)) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("Ambient Glow", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Soft luminous rings inside the live class card",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = state.settings.ambientGlow,
                            onCheckedChange = { vm.updateSettings(state.settings.copy(ambientGlow = it)) },
                        )
                    }
                }
            }
        }

        // Live 2×2 Home-Screen Widget Card + Preview
        item {
            val previewSlot = state.nowNext.current ?: state.nowNext.next ?: state.slots.firstOrNull() ?: ScheduleSlot(
                courseCode = "ISP560",
                group = "CS2594A",
                title = "Pembelajaran Mesin",
                startMin = 480,
                endMin = 600,
                venue = "Bilik BK37",
                lecturer = "Dr. Aminah Hassan",
            )
            val isLivePreview = state.nowNext.current != null
            val now = remember(state.slots) { getMalaysiaNow() }

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Widgets, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("2×2 Home-Screen Widget", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }

                    // Live Miniature 2x2 Widget Preview
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val wBg = if (spec.isOled) Color.Black else Color(spec.widgetDividerColor).copy(alpha = 0.25f)
                        val wBorder = Color(spec.widgetDividerColor)
                        val wText = Color(spec.widgetTextColor)
                        val wMuted = Color(spec.widgetMutedColor)
                        val wAccent = Color(spec.widgetAccentColor)
                        val liveGreen = if (spec.isDark) Color(0xFF22C55E) else Color(0xFF15803D)

                        Column(
                            modifier = Modifier
                                .size(176.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(if (spec.isOled) Color.Black else if (spec.id == "dark") Color(0xFF111827) else if (spec.id == "sunset") Color(0xFF21132B) else if (spec.id == "matcha") Color(0xFFF3F7EF) else if (spec.id == "kopi") Color(0xFFFBF6EF) else if (spec.id == "sakura") Color(0xFFFFF5F8) else Color.White)
                                .border(1.5.dp, wBorder, RoundedCornerShape(24.dp))
                                .padding(13.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    if (isLivePreview) "● LIVE · ${(previewSlot.endMin - now.minuteOfDay).coerceAtLeast(1)}m left"
                                    else "NEXT · ${if (state.nowNext.nextDayOffset == 0) "IN ${formatGapDuration((previewSlot.startMin - now.minuteOfDay).coerceAtLeast(0)).uppercase()}" else (state.nowNext.nextDayLabel ?: "TODAY").uppercase()}",
                                    color = if (isLivePreview) liveGreen else wAccent,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = wMuted, modifier = Modifier.size(13.dp))
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    listOfNotNull(previewSlot.courseCode.ifBlank { null }, previewSlot.group.ifBlank { null }).joinToString(" · ").ifBlank { "CLASS" },
                                    color = wAccent,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                                Text(
                                    previewSlot.title.ifBlank { previewSlot.courseCode.ifBlank { "Current Class" } },
                                    color = wText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 15.sp,
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(Icons.Default.Schedule, contentDescription = null, tint = wAccent, modifier = Modifier.size(11.dp))
                                    Text("${minToTime12(previewSlot.startMin)} – ${minToTime12(previewSlot.endMin)}", color = wText, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = wMuted, modifier = Modifier.size(11.dp))
                                    Text(previewSlot.venue.ifBlank { "Location TBA" }, color = if (previewSlot.venue.isNotBlank()) wText else wMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(Icons.Default.Person, contentDescription = null, tint = wMuted, modifier = Modifier.size(11.dp))
                                    Text(previewSlot.lecturer.ifBlank { "Lecturer TBA" }, color = if (previewSlot.lecturer.isNotBlank()) wText else wMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    Text(
                        "Automatically refreshes at every class start/end boundary and during live classes. Shows class name, time, location, and lecturer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (canPinWidget) {
                            Button(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        val provider = ComponentName(ctx, PetandaWidgetProvider::class.java)
                                        appWidgetManager.requestPinAppWidget(provider, null, null)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.AddToHomeScreen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pin 2×2 Widget", fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(
                            onClick = { vm.refreshNowNext() },
                            modifier = if (canPinWidget) Modifier else Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Refresh Now")
                        }
                    }
                }
            }
        }

        // Week Preset
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Campus Week Preset", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("mon_fri" to "Mon–Fri", "sun_thu" to "Sun–Thu", "full_week" to "Full Week").forEach { (k, lbl) ->
                            FilterChip(
                                selected = state.settings.weekPreset == k,
                                onClick = { vm.updateSettings(state.settings.copy(weekPreset = k)) },
                                label = { Text(lbl) },
                            )
                        }
                    }
                }
            }
        }

        // Connection Mode & Server Test
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Timetable Connection", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Auto mode gives you the best reliability: it automatically switches between your phone network and the Petanda server whenever one is unreachable.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("auto" to "Auto (Best)", "server" to "Server First", "device" to "On-Device").forEach { (k, lbl) ->
                            FilterChip(
                                selected = state.settings.connectionMode == k,
                                onClick = { vm.updateSettings(state.settings.copy(connectionMode = k)) },
                                label = { Text(lbl) },
                            )
                        }
                    }

                    state.serverHealth?.let { h ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (h.ok) Color(0xFF16A34A).copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    if (h.ok) Icons.Default.CloudDone else Icons.Default.CloudOff,
                                    contentDescription = null,
                                    tint = if (h.ok) Color(0xFF16A34A) else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    if (h.ok) "Connected · v${h.version} · ${h.latencyMs}ms"
                                    else "Offline · ${h.error ?: "Unreachable"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { vm.checkServerHealth(silent = false) },
                        enabled = !state.serverHealthChecking,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (state.serverHealthChecking) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Test Server Connection")
                    }
                }
            }
        }

        // Reminders
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("Class Reminders", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Notify before class starts", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = state.settings.remindersEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                                    if (!ok) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                vm.updateSettings(state.settings.copy(remindersEnabled = enabled))
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(5, 10, 15, 30).forEach { mins ->
                            FilterChip(
                                selected = state.settings.reminderLeadMinutes == mins,
                                onClick = { vm.updateSettings(state.settings.copy(reminderLeadMinutes = mins)) },
                                label = { Text("${mins}m before") },
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                ReminderReceiver.postNotification(ctx, "Test Reminder · Petanda", "Class notifications are working on this phone.")
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("Send Test Notification") }
                }
            }
        }

        // Account & Privacy
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Account & Privacy", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (state.settings.saveMatric && state.settings.savedMatricNo.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                vm.updateSettings(state.settings.copy(saveMatric = false, savedMatricNo = ""))
                            },
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("Clear Saved Matric Number") }
                    }
                    if (state.user != null) {
                        Text(
                            "Signed in as ${state.user.displayName ?: ""} (${state.user.email ?: ""}). Your schedule stays synced across reinstalls.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(
                            onClick = { vm.signOut() },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("Sign Out") }
                    } else {
                        Text(
                            "Optional: Sign in with Google to back up your schedule to your account. All core features work completely offline right out of the box.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onGoogleSignIn,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Sign in with Google", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
