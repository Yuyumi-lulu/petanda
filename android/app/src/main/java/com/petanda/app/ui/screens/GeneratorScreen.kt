package com.petanda.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.petanda.app.data.*
import com.petanda.app.ui.PetandaViewModel
import com.petanda.app.ui.UiState
import com.petanda.app.ui.theme.parseHexColor

@Composable
fun GeneratorScreen(
    state: UiState,
    vm: PetandaViewModel,
) {
    var mode by remember { mutableStateOf("matric") } // matric | generator

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Live Connectivity Status Strip
        item {
            ConnectivityStrip(
                state = state,
                onRefresh = {
                    vm.checkServerHealth(silent = false)
                    vm.loadUitmMetadata()
                },
            )
        }

        // Sub-Mode Switcher
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    GeneratorTabButton(
                        active = mode == "matric",
                        label = "Matric Auto-Fetch",
                        icon = Icons.Default.School,
                        modifier = Modifier.weight(1f),
                        onClick = { mode = "matric" },
                    )
                    GeneratorTabButton(
                        active = mode == "generator",
                        label = "Clash-Free Builder",
                        icon = Icons.Default.AutoAwesome,
                        modifier = Modifier.weight(1f),
                        onClick = { mode = "generator" },
                    )
                }
            }
        }

        if (mode == "matric") {
            item {
                MatricFetchSection(state = state, vm = vm)
            }
        } else {
            item {
                CoursePoolCard(state = state, vm = vm)
            }
            item {
                SolverControlsCard(state = state, vm = vm)
            }
            if (state.generatedOptions.isNotEmpty()) {
                item {
                    GeneratedOptionPreviewCard(state = state, vm = vm)
                }
            }
            item {
                AddFromIcressCard(state = state, vm = vm)
            }
            item {
                AddCustomPoolOptionCard(vm = vm)
            }
        }
    }
}

@Composable
private fun ConnectivityStrip(
    state: UiState,
    onRefresh: () -> Unit,
) {
    val serverOk = state.serverHealth?.ok == true
    val serverLabel = when {
        state.serverHealthChecking -> "Checking…"
        state.serverHealth == null -> "Server"
        serverOk -> "Server v${state.serverHealth.version}"
        else -> "Server offline"
    }
    val icressLabel = when (state.icressStatus) {
        "up" -> "iCRESS ready"
        "down" -> "iCRESS slow"
        else -> "iCRESS…"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusDotPill(
                label = serverLabel,
                dotColor = when {
                    state.serverHealthChecking -> Color(0xFFD97706)
                    serverOk -> Color(0xFF16A34A)
                    else -> Color(0xFF94A3B8)
                },
            )
            StatusDotPill(
                label = icressLabel,
                dotColor = when (state.icressStatus) {
                    "up" -> Color(0xFF16A34A)
                    "down" -> Color(0xFFD97706)
                    else -> Color(0xFF94A3B8)
                },
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh status", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun StatusDotPill(label: String, dotColor: Color) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun GeneratorTabButton(
    active: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
        tonalElevation = if (active) 2.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MatricFetchSection(state: UiState, vm: PetandaViewModel) {
    var matric by remember(state.settings.savedMatricNo) { mutableStateOf(state.settings.savedMatricNo) }
    var saveMatric by remember(state.settings.saveMatric) { mutableStateOf(state.settings.saveMatric) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Fetch from UiTM MyStudent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Enter your student matric number to pull your registered classes, rooms, and times directly into your schedule.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = matric,
                    onValueChange = { matric = it.filter { ch -> ch.isDigit() }.take(16) },
                    label = { Text("Matric Number") },
                    placeholder = { Text("e.g. 2024123456") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "Remember matric on this device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Switch(checked = saveMatric, onCheckedChange = { saveMatric = it })
                }
                Button(
                    onClick = { vm.fetchMatric(matric) },
                    enabled = !state.busy && matric.length >= 6,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (state.busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Fetching…")
                    } else {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Fetch My Timetable", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (state.pendingMatric.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF16A34A),
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                "${state.pendingMatric.size} sessions ready",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        if (state.lastFetchChannel != null) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                                Text(
                                    if (state.lastFetchChannel == "server") "via Server" else "Direct",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    state.pendingMatric.sortedWith(compareBy({ it.day }, { it.startMin })).forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${item.courseCode} · ${item.group}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        item.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (item.venue.isNotBlank()) {
                                        Text(
                                            item.venue,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        DAY_SHORT.getOrElse(item.day) { "" },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        "${minToTime12(item.startMin)}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { vm.mergePendingMatric(saveMatric, matric) },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Import to My Schedule", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CoursePoolCard(state: UiState, vm: PetandaViewModel) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Course Pool (${state.poolCourses.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (state.poolCourses.isEmpty()) {
                        TextButton(onClick = { vm.loadSampleGeneratorPool() }) { Text("Try Sample") }
                    } else {
                        TextButton(onClick = { vm.clearGeneratorPool() }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear")
                        }
                    }
                }
            }

            if (state.poolCourses.isEmpty()) {
                Text(
                    "Add courses below from UiTM iCRESS or enter custom time options — then generate ranked clash-free combinations.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.poolCourses.forEach { c ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Column {
                                    Text(
                                        c.courseCode,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        "${c.groups.size} option${if (c.groups.size == 1) "" else "s"}",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                IconButton(
                                    onClick = { vm.removeCourseFromPool(c.courseCode) },
                                    modifier = Modifier.size(22.dp),
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SolverControlsCard(state: UiState, vm: PetandaViewModel) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Optimization Strategy", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    "balanced" to "Balanced",
                    "compact" to "Compact Days",
                    "no_early" to "No Early (<9 AM)",
                    "minimal_gaps" to "Min Gaps",
                ).forEach { (key, lbl) ->
                    FilterChip(
                        selected = state.generatorStrategy == key,
                        onClick = { vm.setGeneratorStrategy(key) },
                        label = { Text(lbl, fontSize = 12.sp) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Keep existing & locked classes clash-free",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = state.includeExistingInSolver,
                    onCheckedChange = { vm.setIncludeExistingInSolver(it) },
                )
            }
            Button(
                onClick = { vm.generateTimetables() },
                enabled = !state.busy && state.poolCourses.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Generate Clash-Free Timetables", fontWeight = FontWeight.Bold)
            }
            if (state.generatorNotice != null) {
                Text(
                    state.generatorNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun GeneratedOptionPreviewCard(state: UiState, vm: PetandaViewModel) {
    val idx = state.selectedOptionIndex.coerceIn(0, state.generatedOptions.lastIndex)
    val opt = state.generatedOptions[idx]
    val freeLabel = if (opt.freeDays.isEmpty()) "No free weekday" else "Free: ${opt.freeDays.joinToString(", ") { DAY_SHORT.getOrElse(it) { "" } }}"

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = { vm.selectGeneratedOption(idx - 1) },
                    enabled = idx > 0,
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous option")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Option ${idx + 1} of ${state.generatedOptions.size}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Score ${opt.score}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                IconButton(
                    onClick = { vm.selectGeneratedOption(idx + 1) },
                    enabled = idx < state.generatedOptions.lastIndex,
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next option")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MiniStatPill("${opt.campusDays} campus day${if (opt.campusDays == 1) "" else "s"}")
                MiniStatPill(freeLabel)
                MiniStatPill("Earliest ${minToTime12(opt.earliestStartMin)}")
                MiniStatPill("Gap ${formatGapDuration(opt.totalGapMin)}")
            }

            // Compact course->group selections
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                opt.selections.forEach { (code, grp) ->
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            "$code → $grp",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // Mini weekly visual preview
            val previewDays = getActiveDays(state.settings.weekPreset, opt.slots)
            val minH = (opt.slots.minOfOrNull { it.startMin / 60 } ?: 8).coerceAtMost(8)
            val maxH = (opt.slots.maxOfOrNull { (it.endMin + 59) / 60 } ?: 18).coerceAtLeast(minH + 6)
            val totalMins = ((maxH - minH) * 60f).coerceAtLeast(60f)
            val gridH = 148.dp

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    previewDays.forEach { d ->
                        val ds = opt.slots.filter { it.day == d }
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(DAY_SHORT[d], fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(gridH)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surface),
                            ) {
                                ds.forEach { s ->
                                    val topFrac = ((s.startMin - minH * 60) / totalMins).coerceIn(0f, 1f)
                                    val hFrac = ((s.endMin - s.startMin) / totalMins).coerceIn(0.08f, 1f)
                                    val c = parseHexColor(s.color)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 2.dp)
                                            .offset(y = gridH * topFrac)
                                            .height((gridH * hFrac).coerceAtLeast(18.dp))
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(c.copy(alpha = 0.22f))
                                            .border(1.dp, c, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 3.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            s.courseCode,
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = c,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = { vm.applyGeneratedOption(opt) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Apply Option ${idx + 1} to Schedule", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MiniStatPill(text: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(text, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddFromIcressCard(state: UiState, vm: PetandaViewModel) {
    var campusExpanded by remember { mutableStateOf(false) }
    var facultyExpanded by remember { mutableStateOf(false) }
    var selectedCampus by remember(state.settings.lastCampusCode) { mutableStateOf(state.settings.lastCampusCode) }
    var selectedFaculty by remember(state.settings.lastFacultyCode) { mutableStateOf(state.settings.lastFacultyCode) }
    var courseFilter by remember { mutableStateOf("") }

    val activeCampus = state.campuses.find { it.code == selectedCampus }
    val activeFaculty = state.faculties.find { it.code == selectedFaculty }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Add from UiTM iCRESS", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (state.icressNotice != null) {
                Text(state.icressNotice, style = MaterialTheme.typography.bodySmall, color = Color(0xFFD97706))
            }

            ExposedDropdownMenuBox(expanded = campusExpanded, onExpandedChange = { campusExpanded = it }) {
                OutlinedTextField(
                    value = activeCampus?.fullname ?: selectedCampus.ifBlank { "Select Campus" },
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Campus") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = campusExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                )
                ExposedDropdownMenu(expanded = campusExpanded, onDismissRequest = { campusExpanded = false }) {
                    state.campuses.forEach { c ->
                        DropdownMenuItem(
                            text = { Text(c.fullname) },
                            onClick = {
                                selectedCampus = c.code
                                campusExpanded = false
                            },
                        )
                    }
                }
            }

            if (activeCampus?.needsFaculty == true) {
                ExposedDropdownMenuBox(expanded = facultyExpanded, onExpandedChange = { facultyExpanded = it }) {
                    OutlinedTextField(
                        value = activeFaculty?.fullname ?: selectedFaculty.ifBlank { "Select Faculty" },
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Faculty") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = facultyExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    ExposedDropdownMenu(expanded = facultyExpanded, onDismissRequest = { facultyExpanded = false }) {
                        state.faculties.forEach { f ->
                            DropdownMenuItem(
                                text = { Text("${f.code} — ${f.fullname}") },
                                onClick = {
                                    selectedFaculty = f.code
                                    facultyExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = courseFilter,
                onValueChange = { courseFilter = it.uppercase() },
                label = { Text("Course Code (optional)") },
                placeholder = { Text("e.g. CSC404") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            )

            OutlinedButton(
                onClick = { vm.loadSubjects(selectedCampus, selectedFaculty, courseFilter) },
                enabled = !state.busy && selectedCampus.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Search Subjects")
            }

            if (state.subjects.isNotEmpty()) {
                Text("Subjects (${state.subjects.size}) — tap to view groups:", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.subjects.take(40).forEach { s ->
                        FilterChip(
                            selected = state.selectedSubject == s.subject,
                            onClick = { vm.loadGroups(s) },
                            label = { Text(s.subject) },
                        )
                    }
                }
            }

            if (state.groups.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "${state.selectedSubject} (${state.groups.size} groups)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Button(
                        onClick = { vm.addLoadedSubjectToPool() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add All to Pool", fontSize = 12.sp)
                    }
                }
                state.groups.forEach { g ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(g.group, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                                g.sessions.forEach { ses ->
                                    Text(
                                        "${DAY_SHORT.getOrElse(ses.day) { "" }} ${minToTime12(ses.startMin)}–${minToTime12(ses.endMin)} ${ses.venue}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            TextButton(onClick = { vm.addIcressGroupDirectly(state.selectedSubject, g) }) {
                                Text("Add Direct")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddCustomPoolOptionCard(vm: PetandaViewModel) {
    var code by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("") }
    var venue by remember { mutableStateOf("") }
    var day by remember { mutableIntStateOf(1) }
    var startMin by remember { mutableIntStateOf(480) }
    var endMin by remember { mutableIntStateOf(600) }
    var expanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Add Custom Course Option", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Build combos manually even when iCRESS is offline",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    if (expanded) "Hide" else "Open",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (expanded) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.uppercase() },
                        label = { Text("Code") },
                        placeholder = { Text("CSC404") },
                        singleLine = true,
                        modifier = Modifier.weight(0.45f),
                    )
                    OutlinedTextField(
                        value = group,
                        onValueChange = { group = it },
                        label = { Text("Group") },
                        placeholder = { Text("Group A") },
                        singleLine = true,
                        modifier = Modifier.weight(0.55f),
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 4, 5, 6, 0).forEach { d ->
                        FilterChip(selected = day == d, onClick = { day = d }, label = { Text(DAY_SHORT[d]) })
                    }
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        Triple("08:00–10:00", 480, 600),
                        Triple("10:00–12:00", 600, 720),
                        Triple("14:00–16:00", 840, 960),
                        Triple("16:00–18:00", 960, 1080),
                    ).forEach { (lbl, s, e) ->
                        FilterChip(
                            selected = startMin == s && endMin == e,
                            onClick = { startMin = s; endMin = e },
                            label = { Text(lbl, fontSize = 11.sp) },
                        )
                    }
                }
                OutlinedTextField(
                    value = venue,
                    onValueChange = { venue = it },
                    label = { Text("Venue (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        vm.addCustomCourseToPool(code, title, group, day, startMin, endMin, venue, "", "lecture")
                        group = ""
                    },
                    enabled = code.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Option to Pool")
                }
            }
        }
    }
}
