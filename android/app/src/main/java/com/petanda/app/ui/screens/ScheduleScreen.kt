package com.petanda.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Warning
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
import com.petanda.app.data.*
import com.petanda.app.ui.UiState
import com.petanda.app.ui.theme.parseHexColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    state: UiState,
    onSaveSlot: (ScheduleSlot) -> Unit,
    onDeleteSlot: (String) -> Unit,
    onOpenImportTab: () -> Unit,
) {
    var sourceFilter by remember { mutableStateOf("all") }
    var parityFilter by remember { mutableStateOf("all") }
    var viewMode by remember { mutableStateOf("agenda") } // agenda | grid
    var selectedDay by remember { mutableStateOf("all") }
    var editingSlot by remember { mutableStateOf<ScheduleSlot?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    val now = remember(state.slots) { getMalaysiaNow() }
    val filtered = remember(state.slots, sourceFilter, parityFilter) {
        state.slots.filter { s ->
            val srcOk = sourceFilter == "all" || sourceCategory(s.source) == sourceFilter
            val parOk = parityFilter == "all" || s.weekParity == "all" || s.weekParity == parityFilter
            srcOk && parOk
        }
    }
    val days = remember(state.settings.weekPreset, filtered) {
        getActiveDays(state.settings.weekPreset, filtered)
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingSlot = ScheduleSlot(source = "custom", sourceRef = "My Site", sessionType = "custom")
                    showEditor = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add class")
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            if (state.showingSamples) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Previewing sample UiTM classes",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onOpenImportTab) { Text("Import UiTM") }
                    }
                }
            }

            // Now / Next Hero Banner
            NowNextCard(state.nowNext, now)

            if (state.conflictReport.pairCount > 0) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            "${state.conflictReport.pairCount} time clash(es): ${state.conflictReport.summary}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Filters row
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("all" to "All", "uitm" to "UiTM", "custom" to "Custom", "imported" to "Imported").forEach { (k, label) ->
                    FilterChip(
                        selected = sourceFilter == k,
                        onClick = { sourceFilter = k },
                        label = { Text(label) },
                    )
                }
                Spacer(Modifier.width(4.dp))
                FilterChip(
                    selected = viewMode == "agenda",
                    onClick = { viewMode = "agenda" },
                    label = { Text("Day") },
                )
                FilterChip(
                    selected = viewMode == "grid",
                    onClick = { viewMode = "grid" },
                    label = { Text("Week") },
                )
            }

            if (viewMode == "agenda") {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = selectedDay == "all",
                        onClick = { selectedDay = "all" },
                        label = { Text("All Days") },
                    )
                    days.forEach { d ->
                        FilterChip(
                            selected = selectedDay == d.toString(),
                            onClick = { selectedDay = d.toString() },
                            label = { Text(DAY_SHORT[d]) },
                        )
                    }
                    FilterChip(
                        selected = parityFilter != "all",
                        onClick = {
                            parityFilter = when (parityFilter) {
                                "all" -> "odd"
                                "odd" -> "even"
                                else -> "all"
                            }
                        },
                        label = { Text(if (parityFilter == "all") "All wks" else "${parityFilter.replaceFirstChar { it.uppercase() }} wks") },
                    )
                }

                Spacer(Modifier.height(6.dp))
                val showDays = if (selectedDay == "all") days else days.filter { it.toString() == selectedDay }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    showDays.forEach { d ->
                        val daySlots = filtered.filter { it.day == d }.sortedBy { it.startMin }
                        item(key = "hdr-$d") {
                            Row(
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    DAY_NAMES[d].uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (d == now.day) {
                                    AssistChip(onClick = {}, label = { Text("Today", fontSize = 11.sp) })
                                }
                            }
                        }
                        if (daySlots.isEmpty()) {
                            item(key = "empty-$d") {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                ) {
                                    Text(
                                        "No classes on ${DAY_NAMES[d]}",
                                        modifier = Modifier.padding(14.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            items(daySlots, key = { it.id }) { slot ->
                                SlotAgendaCard(
                                    slot = slot,
                                    isConflict = slot.id in state.conflictReport.conflictIds,
                                    onClick = {
                                        editingSlot = slot
                                        showEditor = true
                                    },
                                )
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(6.dp))
                WeeklyGridView(
                    days = days,
                    slots = filtered,
                    today = now.day,
                    conflictIds = state.conflictReport.conflictIds,
                    onSlotClick = {
                        editingSlot = it
                        showEditor = true
                    },
                )
            }
        }
    }

    if (showEditor && editingSlot != null) {
        SlotEditorSheet(
            initial = editingSlot!!,
            onDismiss = { showEditor = false },
            onSave = {
                onSaveSlot(it)
                showEditor = false
            },
            onDelete = { id ->
                onDeleteSlot(id)
                showEditor = false
            },
        )
    }
}

@Composable
private fun NowNextCard(nowNext: NowNextResult, now: MalaysiaNow) {
    val active = nowNext.current ?: nowNext.next
    val eyebrow = when {
        nowNext.current != null -> "● HAPPENING NOW"
        nowNext.next != null -> "NEXT · ${(nowNext.nextDayLabel ?: "Upcoming").uppercase()}"
        else -> "PETANDA"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    eyebrow,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(2.dp))
                if (active != null) {
                    Text(
                        "${active.courseCode.ifEmpty { "EVENT" }}${if (active.title.isNotEmpty()) " — ${active.title}" else ""}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${minToTime12(active.startMin)} – ${minToTime12(active.endMin)}${if (active.venue.isNotEmpty()) " · ${active.venue}" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text("No upcoming classes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Add classes or import from UiTM", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text("${DAY_SHORT[now.day]} · ${now.timeLabel}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                Text("MYT · ${now.parity} wk", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SlotAgendaCard(slot: ScheduleSlot, isConflict: Boolean, onClick: () -> Unit) {
    val accent = parseHexColor(slot.color)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .border(
                width = if (isConflict) 1.5.dp else 1.dp,
                color = if (isConflict) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(14.dp),
            ),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            Box(modifier = Modifier.width(5.dp).fillMaxHeight().background(accent))
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.width(72.dp)) {
                    Text(minToTime12(slot.startMin), style = MaterialTheme.typography.labelMedium, color = accent, fontWeight = FontWeight.Bold)
                    Text(formatDuration(slot.startMin, slot.endMin), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(slot.courseCode.ifEmpty { "EVENT" }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        if (slot.group.isNotEmpty()) {
                            Text(slot.group, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (slot.isPrivate) {
                            Icon(Icons.Default.Lock, contentDescription = "Private", modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (slot.title.isNotEmpty()) {
                        Text(slot.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val meta = buildList {
                        if (slot.venue.isNotEmpty()) add(slot.venue)
                        if (slot.lecturer.isNotEmpty()) add(slot.lecturer)
                        if (slot.weekParity != "all") add("${slot.weekParity} wk")
                        if (isConflict) add("CLASH")
                    }.joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isConflict) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeeklyGridView(
    days: List<Int>,
    slots: List<ScheduleSlot>,
    today: Int,
    conflictIds: Set<String>,
    onSlotClick: (ScheduleSlot) -> Unit,
) {
    val minH = (slots.minOfOrNull { it.startMin / 60 } ?: 8).coerceAtMost(8)
    val maxH = (slots.maxOfOrNull { (it.endMin + 59) / 60 } ?: 18).coerceAtLeast(minH + 8).coerceAtMost(24)
    val hourDp = 56.dp
    val colWidth = 108.dp
    val totalHeight = hourDp * (maxH - minH)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 96.dp),
    ) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            // Time axis
            Column(modifier = Modifier.width(48.dp)) {
                Spacer(Modifier.height(34.dp))
                for (h in minH until maxH) {
                    Box(modifier = Modifier.height(hourDp).fillMaxWidth()) {
                        Text(
                            String.format("%02d:00", h),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp,
                        )
                    }
                }
            }
            days.forEach { d ->
                Column(modifier = Modifier.width(colWidth)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .background(if (d == today) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            DAY_SHORT[d],
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (d == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(totalHeight)
                            .border(0.5.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        for (h in minH until maxH) {
                            HorizontalDivider(
                                modifier = Modifier.offset(y = hourDp * (h - minH)),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                            )
                        }
                        slots.filter { it.day == d && it.startMin < it.endMin }.forEach { s ->
                            val topOffset = hourDp * ((s.startMin - minH * 60) / 60f)
                            val blockH = (hourDp * ((s.endMin - s.startMin) / 60f)).coerceAtLeast(32.dp)
                            val c = parseHexColor(s.color)
                            val clash = s.id in conflictIds
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp)
                                    .offset(y = topOffset)
                                    .height(blockH)
                                    .clickable { onSlotClick(s) }
                                    .border(
                                        if (clash) 1.5.dp else 1.dp,
                                        if (clash) MaterialTheme.colorScheme.error else c.copy(alpha = 0.45f),
                                        RoundedCornerShape(8.dp),
                                    ),
                                shape = RoundedCornerShape(8.dp),
                                color = c.copy(alpha = 0.16f),
                            ) {
                                Column(modifier = Modifier.padding(4.dp)) {
                                    Text(
                                        s.courseCode.ifEmpty { "EVENT" },
                                        color = c,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (s.venue.isNotEmpty()) {
                                        Text(s.venue, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlotEditorSheet(
    initial: ScheduleSlot,
    onDismiss: () -> Unit,
    onSave: (ScheduleSlot) -> Unit,
    onDelete: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val isExisting = initial.id.isNotBlank() && !initial.id.startsWith("sample-")
    var courseCode by remember { mutableStateOf(initial.courseCode) }
    var title by remember { mutableStateOf(initial.title) }
    var group by remember { mutableStateOf(initial.group) }
    var sessionType by remember { mutableStateOf(initial.sessionType) }
    var day by remember { mutableStateOf(initial.day) }
    var startHour by remember { mutableStateOf((initial.startMin / 60).toString().padStart(2, '0')) }
    var startMinute by remember { mutableStateOf((initial.startMin % 60).toString().padStart(2, '0')) }
    var endHour by remember { mutableStateOf((initial.endMin / 60).toString().padStart(2, '0')) }
    var endMinute by remember { mutableStateOf((initial.endMin % 60).toString().padStart(2, '0')) }
    var venue by remember { mutableStateOf(initial.venue) }
    var lecturer by remember { mutableStateOf(initial.lecturer) }
    var weekParity by remember { mutableStateOf(initial.weekParity) }
    var startDate by remember { mutableStateOf(initial.startDate) }
    var endDate by remember { mutableStateOf(initial.endDate) }
    var meetingUrl by remember { mutableStateOf(initial.meetingUrl) }
    var notes by remember { mutableStateOf(initial.notes) }
    var color by remember { mutableStateOf(initial.color) }
    var isPrivate by remember { mutableStateOf(initial.isPrivate) }
    var userLocked by remember { mutableStateOf(initial.userLocked) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                if (isExisting) "Edit Class / Event" else "Add Class / Event",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text("Source: ${sourceLabel(initial.source)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = courseCode, onValueChange = { courseCode = it }, label = { Text("Course Code") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = group, onValueChange = { group = it }, label = { Text("Group") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth(), singleLine = true)

            Text("Day", style = MaterialTheme.typography.labelMedium)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1, 2, 3, 4, 5, 6, 0).forEach { d ->
                    FilterChip(selected = day == d, onClick = { day = d }, label = { Text(DAY_SHORT[d]) })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = startHour, onValueChange = { startHour = it.filter(Char::isDigit).take(2) }, label = { Text("Start H") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = startMinute, onValueChange = { startMinute = it.filter(Char::isDigit).take(2) }, label = { Text("Start M") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = endHour, onValueChange = { endHour = it.filter(Char::isDigit).take(2) }, label = { Text("End H") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = endMinute, onValueChange = { endMinute = it.filter(Char::isDigit).take(2) }, label = { Text("End M") }, modifier = Modifier.weight(1f), singleLine = true)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = venue, onValueChange = { venue = it }, label = { Text("Venue") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = lecturer, onValueChange = { lecturer = it }, label = { Text("Lecturer") }, modifier = Modifier.weight(1f), singleLine = true)
            }

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("lecture", "tutorial", "lab", "exam", "custom").forEach { t ->
                    FilterChip(selected = sessionType == t, onClick = { sessionType = t }, label = { Text(t.replaceFirstChar { it.uppercase() }) })
                }
            }

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "Every week", "odd" to "Odd wks", "even" to "Even wks").forEach { (k, lbl) ->
                    FilterChip(selected = weekParity == k, onClick = { weekParity = k }, label = { Text(lbl) })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = startDate, onValueChange = { startDate = it.take(10) }, label = { Text("Start YYYY-MM-DD") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = endDate, onValueChange = { endDate = it.take(10) }, label = { Text("End YYYY-MM-DD") }, modifier = Modifier.weight(1f), singleLine = true)
            }

            OutlinedTextField(
                value = meetingUrl,
                onValueChange = { meetingUrl = it },
                label = { Text("Class / Meeting Link (https://...)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                trailingIcon = {
                    val safe = sanitizeHttpUrl(meetingUrl)
                    if (safe.isNotEmpty()) {
                        IconButton(onClick = {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safe)))
                        }) {
                            Icon(Icons.Default.OpenInNew, contentDescription = "Open link")
                        }
                    }
                },
            )

            Text("Color", style = MaterialTheme.typography.labelMedium)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                COLOR_SWATCHES.forEach { hex ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(parseHexColor(hex))
                            .border(if (color.equals(hex, true)) 2.5.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .clickable { color = hex },
                    )
                }
            }

            OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("Private (hide from public /site/ page)", style = MaterialTheme.typography.bodySmall)
                Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("Lock against UiTM re-sync", style = MaterialTheme.typography.bodySmall)
                Switch(checked = userLocked, onCheckedChange = { userLocked = it })
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isExisting) {
                    OutlinedButton(
                        onClick = { onDelete(initial.id) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Delete") }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(onClick = {
                    val sMin = ((startHour.toIntOrNull() ?: 8) * 60 + (startMinute.toIntOrNull() ?: 0)).coerceIn(0, 1439)
                    val eMin = ((endHour.toIntOrNull() ?: 10) * 60 + (endMinute.toIntOrNull() ?: 0)).coerceIn(1, 1440)
                    onSave(
                        initial.copy(
                            courseCode = courseCode,
                            title = title,
                            group = group,
                            sessionType = sessionType,
                            day = day,
                            startMin = sMin,
                            endMin = eMin,
                            venue = venue,
                            lecturer = lecturer,
                            weekParity = weekParity,
                            startDate = startDate.trim(),
                            endDate = endDate.trim(),
                            meetingUrl = meetingUrl.trim(),
                            notes = notes,
                            color = color,
                            isPrivate = isPrivate,
                            userLocked = userLocked,
                        )
                    )
                }) { Text("Save") }
            }
        }
    }
}
