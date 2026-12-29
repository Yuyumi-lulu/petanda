package com.petanda.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.petanda.app.R
import com.petanda.app.notifications.ReminderReceiver
import com.petanda.app.ui.PetandaViewModel
import com.petanda.app.ui.UiState

@Composable
fun SettingsScreen(
    state: UiState,
    vm: PetandaViewModel,
    onGoogleSignIn: () -> Unit,
) {
    val ctx = LocalContext.current
    val webUrl = stringResource(R.string.petanda_web_base_url)

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            ReminderReceiver.postNotification(ctx, "Petanda Reminders Active", "You'll be alerted before each class.")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        item {
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Preferences", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Campus Week Preset", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("mon_fri" to "Mon–Fri", "sun_thu" to "Sun–Thu", "full_week" to "Full Week").forEach { (k, lbl) ->
                            FilterChip(
                                selected = state.settings.weekPreset == k,
                                onClick = { vm.updateSettings(state.settings.copy(weekPreset = k)) },
                                label = { Text(lbl) },
                            )
                        }
                    }
                    Text("Appearance", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (k, lbl) ->
                            FilterChip(
                                selected = state.settings.theme == k,
                                onClick = { vm.updateSettings(state.settings.copy(theme = k)) },
                                label = { Text(lbl) },
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Class Reminders", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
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
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(5, 10, 15, 30).forEach { mins ->
                            FilterChip(
                                selected = state.settings.reminderLeadMinutes == mins,
                                onClick = { vm.updateSettings(state.settings.copy(reminderLeadMinutes = mins)) },
                                label = { Text("${mins}m before") },
                            )
                        }
                    }
                    OutlinedButton(onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            ReminderReceiver.postNotification(ctx, "Test Reminder · Petanda", "Class notifications are working on this phone.")
                        }
                    }) { Text("Send Test Notification") }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Home-Screen Widget", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Long-press your home screen → Widgets → Petanda to pin your live Now / Next class card.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = { vm.refreshNowNext() }) { Text("Refresh Widget Now") }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Account & Sync", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (state.user != null) {
                        Text(
                            "Signed in as ${state.user.displayName ?: ""} (${state.user.email ?: ""}).",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (state.settings.saveMatric && state.settings.savedMatricNo.isNotEmpty()) {
                            OutlinedButton(onClick = {
                                vm.updateSettings(state.settings.copy(saveMatric = false, savedMatricNo = ""))
                            }) { Text("Clear Saved Matric") }
                        }
                        OutlinedButton(
                            onClick = { vm.signOut() },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Text("Sign Out") }
                    } else {
                        Text(
                            "Optional: Sign in with Google to sync with Petanda Web and publish /site/{slug} live. All offline timetable features, UiTM import, widget, reminders, and exports work immediately.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = onGoogleSignIn, modifier = Modifier.fillMaxWidth()) {
                            Text("Sign in with Google")
                        }
                    }
                    OutlinedButton(
                        onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open Petanda Web") }
                }
            }
        }
    }
}
