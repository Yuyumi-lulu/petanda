package com.petanda.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.petanda.app.data.*
import com.petanda.app.ui.PetandaViewModel
import com.petanda.app.ui.UiState

@Composable
fun ImportScreen(state: UiState, vm: PetandaViewModel) {
    var subtab by remember { mutableStateOf("matric") }
    var matricInput by remember { mutableStateOf(state.settings.savedMatricNo) }
    var saveMatric by remember { mutableStateOf(state.settings.saveMatric) }
    var campusCode by remember { mutableStateOf(state.settings.lastCampusCode.ifEmpty { "B" }) }
    var facultyCode by remember { mutableStateOf(state.settings.lastFacultyCode) }
    var subjectQuery by remember { mutableStateOf("") }
    var siteSlugInput by remember { mutableStateOf(state.pendingSiteSlug) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Import Timetable", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            val statusText = when (state.icressStatus) {
                "up" -> "iCRESS Online"
                "down" -> "iCRESS Offline"
                else -> "Checking…"
            }
            AssistChip(onClick = { vm.loadUitmMetadata() }, label = { Text(statusText) })
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(selected = subtab == "matric", onClick = { subtab = "matric" }, label = { Text("Matric Fetch") })
            FilterChip(selected = subtab == "icress", onClick = { subtab = "icress" }, label = { Text("iCRESS Browser") })
            FilterChip(selected = subtab == "site", onClick = { subtab = "site" }, label = { Text("Import /site/") })
        }

        if (state.busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (subtab) {
                "matric" -> {
                    item {
                        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("UiTM Student / Matric Number", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(
                                    value = matricInput,
                                    onValueChange = { matricInput = it.filter(Char::isDigit).take(16) },
                                    label = { Text("e.g. 2024123456") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Text("Save matric for 1-click re-sync", style = MaterialTheme.typography.bodySmall)
                                    Switch(checked = saveMatric, onCheckedChange = { saveMatric = it })
                                }
                                Button(
                                    onClick = { vm.fetchMatric(matricInput) },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.busy,
                                ) { Text("Fetch Timetable") }
                            }
                        }
                    }
                    if (state.pendingMatric.isNotEmpty()) {
                        item {
                            Button(
                                onClick = { vm.mergePendingMatric(saveMatric, matricInput) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Merge ${state.pendingMatric.size} Sessions into Schedule") }
                        }
                        items(state.pendingMatric) { s ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("${s.courseCode} · ${DAY_SHORT[s.day]}", fontWeight = FontWeight.Bold)
                                    Text("${minToTime12(s.startMin)} – ${minToTime12(s.endMin)}${if (s.venue.isNotEmpty()) " · ${s.venue}" else ""}", style = MaterialTheme.typography.bodySmall)
                                    if (s.title.isNotEmpty()) Text(s.title, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                "icress" -> {
                    item {
                        if (state.icressNotice != null) {
                            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.errorContainer) {
                                Text(state.icressNotice, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Campus", style = MaterialTheme.typography.labelMedium)
                                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    state.campuses.forEach { c ->
                                        FilterChip(
                                            selected = campusCode == c.code,
                                            onClick = { campusCode = c.code },
                                            label = { Text("${c.code} ${c.fullname.take(18)}") },
                                        )
                                    }
                                }
                                Text("Faculty (Selangor)", style = MaterialTheme.typography.labelMedium)
                                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(selected = facultyCode.isEmpty(), onClick = { facultyCode = "" }, label = { Text("All") })
                                    state.faculties.forEach { f ->
                                        FilterChip(
                                            selected = facultyCode == f.code,
                                            onClick = { facultyCode = f.code },
                                            label = { Text(f.code) },
                                        )
                                    }
                                }
                                Button(
                                    onClick = { vm.loadSubjects(campusCode, facultyCode) },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.busy,
                                ) { Text("Load Courses") }
                                if (state.subjects.isNotEmpty()) {
                                    OutlinedTextField(
                                        value = subjectQuery,
                                        onValueChange = { subjectQuery = it },
                                        label = { Text("Filter course code (e.g. CSC404)") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                    )
                                }
                            }
                        }
                    }
                    if (state.subjects.isNotEmpty()) {
                        val filtered = state.subjects.filter { subjectQuery.isBlank() || it.subject.contains(subjectQuery.trim(), true) }.take(40)
                        item {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                filtered.forEach { sub ->
                                    AssistChip(onClick = { vm.loadGroups(sub) }, label = { Text(sub.subject) })
                                }
                            }
                        }
                    }
                    if (state.groups.isNotEmpty()) {
                        item {
                            Text("${state.selectedSubject} — Pick a Group", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        items(state.groups) { g ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("${state.selectedSubject} · ${g.group}", fontWeight = FontWeight.Bold)
                                        Button(onClick = { vm.addIcressGroup(state.selectedSubject, g) }) { Text("Add") }
                                    }
                                    g.sessions.forEach { s ->
                                        Text("${DAY_SHORT[s.day]} ${minToTime12(s.startMin)}–${minToTime12(s.endMin)}${if (s.venue.isNotEmpty()) " · ${s.venue}" else ""}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }

                "site" -> {
                    item {
                        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Import from Classmate's Petanda Site", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(
                                    value = siteSlugInput,
                                    onValueChange = { siteSlugInput = it },
                                    label = { Text("e.g. cs240-3a or /site/cs240-3a") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                )
                                Button(
                                    onClick = { vm.previewClassmateSite(siteSlugInput) },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.busy,
                                ) { Text("Preview Site") }
                            }
                        }
                    }
                    state.pendingSiteMeta?.let { meta ->
                        item {
                            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(meta.siteTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("${state.pendingSiteSlots.size} sessions ready to import", style = MaterialTheme.typography.bodySmall)
                                    if (meta.allowImport || meta.ownerId == state.user?.uid) {
                                        Button(onClick = { vm.importPendingSite() }, modifier = Modifier.fillMaxWidth()) {
                                            Text("Import All into My Schedule")
                                        }
                                    } else {
                                        Text("The owner disabled classmate importing.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
