package com.petanda.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.FreeBreakfast
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.petanda.app.data.*
import com.petanda.app.ui.UiState
import com.petanda.app.ui.theme.LocalAppThemeSpec
import com.petanda.app.ui.theme.parseHexColor
import com.petanda.app.ui.theme.themeHeroBrush
import com.petanda.app.ui.theme.timeOfDayGreeting
import kotlinx.coroutines.delay

private sealed interface TimelineEntry {
    data class DayHeader(val day: Int, val count: Int, val totalMin: Int, val isToday: Boolean) : TimelineEntry
    data class ClassCard(val slot: ScheduleSlot, val isFirst: Boolean, val isLast: Boolean) : TimelineEntry
    data class FreeGap(val minutes: Int, val startMin: Int, val endMin: Int) : TimelineEntry
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    state: UiState,
    onSaveSlot: (ScheduleSlot) -> Unit,
    onDeleteSlot: (String) -> Unit,
    onOpenGeneratorTab: () -> Unit,
    onTickRefresh: () -> Unit = {},
) {
    var sourceFilter by remember { mutableStateOf("all") }
    var parityFilter by remember { mutableStateOf("all") }
    var viewMode by remember { mutableStateOf("timeline") }
    var selectedDay by remember { mutableStateOf<Int?>(null) }
    var editingSlot by remember { mutableStateOf<ScheduleSlot?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    var tickNow by remember { mutableStateOf(getMalaysiaNow()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            tickNow = getMalaysiaNow()
            onTickRefresh()
        }
    }

    val spec = LocalAppThemeSpec.current
    val now = tickNow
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

    val todaySlots = remember(filtered, now.day) {
        filtered.filter { it.day == now.day }.sortedBy { it.startMin }
    }
    val weeklyTotalMin = remember(filtered) {
        filtered.sumOf { (it.endMin - it.startMin).coerceAtLeast(0) }
    }
    val freeDaysCount = remember(days, filtered) {
        days.count { d -> filtered.none { it.day == d } }
    }

    val timelineEntries = remember(filtered, days, selectedDay, now.day) {
        val targetDays = if (selectedDay != null) listOf(selectedDay!!) else days
        buildList {
            for (d in targetDays) {
                val daySlots = filtered.filter { it.day == d }.sortedBy { it.startMin }
                if (daySlots.isEmpty() && selectedDay == null) continue
                val totalMin = daySlots.sumOf { (it.endMin - it.startMin).coerceAtLeast(0) }
                add(TimelineEntry.DayHeader(d, daySlots.size, totalMin, d == now.day))
                daySlots.forEachIndexed { idx, slot ->
                    if (idx > 0) {
                        val prevEnd = daySlots[idx - 1].endMin
                        val gap = slot.startMin - prevEnd
                        if (gap >= 20) {
                            add(TimelineEntry.FreeGap(gap, prevEnd, slot.startMin))
                        }
                    }
                    add(
                        TimelineEntry.ClassCard(
                            slot = slot,
                            isFirst = idx == 0,
                            isLast = idx == daySlots.lastIndex,
                        )
                    )
                }
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingSlot = ScheduleSlot(
                        source = "custom",
                        sourceRef = "Personal",
                        sessionType = "custom",
                        day = selectedDay ?: now.day.takeIf { it in 1..5 } ?: 1,
                        color = COLOR_SWATCHES.first(),
                    )
                    showEditor = true
                },
                modifier = Modifier.navigationBarsPadding().padding(bottom = 76.dp),
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Add", fontWeight = FontWeight.SemiBold) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 160.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.showingSamples) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                "Sample preview active — fetch yours or generate a clash-free week.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = onOpenGeneratorTab,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text("Build", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Editorial Time-of-Day / OLED Live Hero Card
            item {
                EditorialHeroCard(
                    nowNext = state.nowNext,
                    now = now,
                    todayCount = todaySlots.size,
                    todayMinutes = todaySlots.sumOf { (it.endMin - it.startMin).coerceAtLeast(0) },
                    ambientGlow = state.settings.ambientGlow || spec.isOled,
                    onCardClick = { target ->
                        if (target != null) {
                            editingSlot = target
                            showEditor = true
                        }
                    },
                )
            }

            // Weekly Insights Bento Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InsightBentoTile(
                        icon = Icons.Default.Today,
                        value = "${todaySlots.size}",
                        label = "Today",
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    InsightBentoTile(
                        icon = Icons.Default.Schedule,
                        value = formatGapDuration(weeklyTotalMin),
                        label = "Per Week",
                        accent = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f),
                    )
                    InsightBentoTile(
                        icon = Icons.Default.EventAvailable,
                        value = "$freeDaysCount day${if (freeDaysCount == 1) "" else "s"}",
                        label = "Free",
                        accent = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Conflict Banner
            if (state.conflictReport.pairCount > 0) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${state.conflictReport.pairCount} schedule clash${if (state.conflictReport.pairCount == 1) "" else "es"} detected",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (state.conflictReport.summary.isNotBlank()) {
                                    Text(
                                        state.conflictReport.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // View Toggle + Compact Filters
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Row(modifier = Modifier.padding(3.dp)) {
                            ModeTogglePill(
                                active = viewMode == "timeline",
                                icon = Icons.Default.ViewAgenda,
                                label = "Timeline",
                                onClick = { viewMode = "timeline" },
                            )
                            ModeTogglePill(
                                active = viewMode == "grid",
                                icon = Icons.Default.GridView,
                                label = "Grid",
                                onClick = { viewMode = "grid" },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("all" to "All", "uitm" to "UiTM", "custom" to "Personal").forEach { (k, lbl) ->
                            FilterChip(
                                selected = sourceFilter == k,
                                onClick = { sourceFilter = k },
                                label = { Text(lbl, fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                            )
                        }
                        FilterChip(
                            selected = parityFilter == "odd",
                            onClick = { parityFilter = if (parityFilter == "odd") "all" else "odd" },
                            label = { Text("Odd Wk", fontSize = 12.sp) },
                            shape = RoundedCornerShape(10.dp),
                        )
                        FilterChip(
                            selected = parityFilter == "even",
                            onClick = { parityFilter = if (parityFilter == "even") "all" else "even" },
                            label = { Text("Even Wk", fontSize = 12.sp) },
                            shape = RoundedCornerShape(10.dp),
                        )
                    }
                }
            }

            if (viewMode == "timeline") {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DayStripPill(
                            label = "All",
                            countText = "${filtered.size}",
                            dotColors = emptyList(),
                            selected = selectedDay == null,
                            isToday = false,
                            onClick = { selectedDay = null },
                        )
                        days.forEach { d ->
                            val dSlots = filtered.filter { it.day == d }
                            DayStripPill(
                                label = DAY_SHORT[d],
                                countText = if (dSlots.isEmpty()) "–" else "${dSlots.size}",
                                dotColors = dSlots.take(4).map { parseHexColor(it.color) },
                                selected = selectedDay == d,
                                isToday = d == now.day,
                                onClick = { selectedDay = if (selectedDay == d) null else d },
                            )
                        }
                    }
                }

                if (timelineEntries.isEmpty() || (selectedDay != null && timelineEntries.size == 1 && timelineEntries[0] is TimelineEntry.DayHeader)) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp)),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Default.FreeBreakfast,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(34.dp),
                                )
                                Text(
                                    if (selectedDay != null) "Free day on ${DAY_NAMES[selectedDay!!]}" else "No classes match this filter",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    "Tap Add to drop in a study block, or build your semester in Generator.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    items(timelineEntries) { entry ->
                        when (entry) {
                            is TimelineEntry.DayHeader -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            DAY_NAMES[entry.day],
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        if (entry.isToday) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            ) {
                                                Text(
                                                    "TODAY",
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
                                    if (entry.count > 0) {
                                        Text(
                                            "${entry.count} class${if (entry.count == 1) "" else "es"} · ${formatGapDuration(entry.totalMin)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            is TimelineEntry.FreeGap -> {
                                FreeGapCard(entry)
                            }
                            is TimelineEntry.ClassCard -> {
                                val isClash = entry.slot.id in state.conflictReport.conflictIds
                                TimelineClassCard(
                                    slot = entry.slot,
                                    isClash = isClash,
                                    isLive = state.nowNext.current?.id == entry.slot.id,
                                    onClick = {
                                        editingSlot = entry.slot
                                        showEditor = true
                                    },
                                )
                            }
                        }
                    }
                }
            } else {
                item {
                    WeeklyGridView(
                        days = days,
                        slots = filtered,
                        conflictIds = state.conflictReport.conflictIds,
                        todayDay = now.day,
                        onSlotClick = { slot ->
                            editingSlot = slot
                            showEditor = true
                        },
                    )
                }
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
private fun InsightBentoTile(
    icon: ImageVector,
    value: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
            }
            Text(
                value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EditorialHeroCard(
    nowNext: NowNextResult,
    now: MalaysiaNow,
    todayCount: Int,
    todayMinutes: Int,
    ambientGlow: Boolean,
    onCardClick: (ScheduleSlot?) -> Unit,
) {
    val spec = LocalAppThemeSpec.current
    val brush = themeHeroBrush(spec, now.minuteOfDay)
    val greeting = timeOfDayGreeting(now.minuteOfDay)
    val activeSlot = nowNext.current
    val nextSlot = nowNext.next
    val clickableTarget = activeSlot ?: nextSlot

    val infiniteTransition = rememberInfiniteTransition(label = "live_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_scale",
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.7f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_alpha",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(brush)
            .border(1.dp, spec.heroBorder, RoundedCornerShape(26.dp))
            .clickable(enabled = clickableTarget != null) { onCardClick(clickableTarget) },
    ) {
        if (ambientGlow) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val glowColor = if (spec.isOled) spec.swatchAccent else Color.White
                drawCircle(
                    color = glowColor.copy(alpha = if (spec.isOled) 0.14f else 0.08f),
                    radius = size.height * 0.85f,
                    center = Offset(size.width * 0.90f, size.height * 0.12f),
                )
                drawCircle(
                    color = glowColor.copy(alpha = if (spec.isOled) 0.08f else 0.05f),
                    radius = size.height * 0.55f,
                    center = Offset(size.width * 0.16f, size.height * 0.95f),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "$greeting · ${DAY_SHORT[now.day]} ${now.timeLabel}",
                    color = Color.White.copy(alpha = 0.84f),
                    style = MaterialTheme.typography.labelMedium,
                )
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.16f),
                ) {
                    Text(
                        "${now.parity.uppercase()} WK",
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (activeSlot != null) {
                val total = (activeSlot.endMin - activeSlot.startMin).coerceAtLeast(1)
                val elapsed = (now.minuteOfDay - activeSlot.startMin).coerceIn(0, total)
                val left = (activeSlot.endMin - now.minuteOfDay).coerceAtLeast(0)
                val progress = elapsed.toFloat() / total.toFloat()

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(shape = CircleShape, color = Color(0xFF22C55E).copy(alpha = 0.22f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(modifier = Modifier.size(10.dp), contentAlignment = Alignment.Center) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .scale(pulseScale)
                                        .clip(CircleShape)
                                        .background(Color(0xFF4ADE80).copy(alpha = pulseAlpha)),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF4ADE80)),
                                )
                            }
                            Text(
                                "LIVE NOW",
                                color = Color(0xFFDCFCE7),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Text(
                        "${left}m left",
                        color = Color.White.copy(alpha = 0.92f),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        activeSlot.courseCode.ifBlank { activeSlot.title.ifBlank { "Class" } },
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    if (activeSlot.title.isNotBlank() && activeSlot.courseCode.isNotBlank()) {
                        Text(
                            activeSlot.title,
                            color = Color.White.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                    color = if (spec.isOled) spec.swatchAccent else Color.White,
                    trackColor = Color.White.copy(alpha = 0.22f),
                )

                Text(
                    listOfNotNull(
                        "${minToTime12(activeSlot.startMin)} – ${minToTime12(activeSlot.endMin)}",
                        activeSlot.venue.ifBlank { null },
                        activeSlot.lecturer.ifBlank { null },
                    ).joinToString(" · "),
                    color = Color.White.copy(alpha = 0.88f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (nextSlot != null) {
                val countdownText = if (nowNext.nextDayOffset == 0) {
                    val mins = (nextSlot.startMin - now.minuteOfDay).coerceAtLeast(0)
                    "Starts in ${formatGapDuration(mins)}"
                } else {
                    "${nowNext.nextDayLabel ?: "Upcoming"} · ${minToTime12(nextSlot.startMin)}"
                }
                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.16f)) {
                    Text(
                        "UP NEXT · $countdownText",
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        nextSlot.courseCode.ifBlank { nextSlot.title.ifBlank { "Next Class" } },
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    if (nextSlot.title.isNotBlank() && nextSlot.courseCode.isNotBlank()) {
                        Text(
                            nextSlot.title,
                            color = Color.White.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        listOfNotNull(
                            "${minToTime12(nextSlot.startMin)} – ${minToTime12(nextSlot.endMin)}",
                            nextSlot.venue.ifBlank { null },
                            nextSlot.lecturer.ifBlank { null },
                        ).joinToString(" · "),
                        color = Color.White.copy(alpha = 0.88f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (todayCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Today ${formatGapDuration(todayMinutes)}",
                            color = Color.White.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            } else {
                Text(
                    "All clear today",
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    "No upcoming classes on your schedule yet. Add one or import from UiTM.",
                    color = Color.White.copy(alpha = 0.86f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ModeTogglePill(
    active: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.clip(RoundedCornerShape(11.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(11.dp),
        color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
        tonalElevation = if (active) 2.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                icon,
                contentDescription = label,
                modifier = Modifier.size(16.dp),
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DayStripPill(
    label: String,
    countText: String,
    dotColors: List<Color>,
    selected: Boolean,
    isToday: Boolean,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        when {
            selected -> MaterialTheme.colorScheme.primary
            isToday -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(180),
        label = "day_bg",
    )
    val fg by animateColorAsState(
        when {
            selected -> MaterialTheme.colorScheme.onPrimary
            isToday -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(180),
        label = "day_fg",
    )
    val borderColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        animationSpec = tween(180),
        label = "day_border",
    )

    Column(
        modifier = Modifier
            .widthIn(min = 58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg)
        Text(
            countText,
            fontSize = 11.sp,
            color = fg.copy(alpha = 0.8f),
            fontWeight = FontWeight.Medium,
        )
        if (dotColors.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                dotColors.forEach { c ->
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f) else c),
                    )
                }
            }
        } else {
            Spacer(Modifier.height(5.dp))
        }
    }
}

@Composable
private fun FreeGapCard(gap: TimelineEntry.FreeGap) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .width(12.dp)
                .height(26.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outline),
            )
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Default.FreeBreakfast,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${formatGapDuration(gap.minutes)} free gap",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${minToTime12(gap.startMin)} – ${minToTime12(gap.endMin)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TimelineClassCard(
    slot: ScheduleSlot,
    isClash: Boolean,
    isLive: Boolean,
    onClick: () -> Unit,
) {
    val ctx = LocalContext.current
    val accent = parseHexColor(slot.color)

    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier.width(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (isLive) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF22C55E).copy(alpha = 0.28f)),
                )
            }
            Box(
                modifier = Modifier
                    .size(if (isLive) 8.dp else 9.dp)
                    .clip(CircleShape)
                    .background(if (isClash) MaterialTheme.colorScheme.error else if (isLive) Color(0xFF22C55E) else accent),
            )
        }

        val borderColor = if (isClash) MaterialTheme.colorScheme.error else if (isLive) Color(0xFF22C55E).copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .border(if (isClash || isLive) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(18.dp))
                .clickable(onClick = onClick),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
        ) {
            Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                Box(
                    modifier = Modifier
                        .width(5.dp)
                        .fillMaxHeight()
                        .background(if (isClash) MaterialTheme.colorScheme.error else accent),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (slot.courseCode.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = accent.copy(alpha = 0.16f),
                                ) {
                                    Text(
                                        slot.courseCode,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        color = accent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Text(
                                    slot.sessionType.replaceFirstChar { it.uppercase() },
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            if (slot.weekParity != "all") {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        slot.weekParity.uppercase(),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            if (slot.userLocked) {
                                Icon(
                                    Icons.Default.Lock,
                                    contentDescription = "Locked",
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "${minToTime12(slot.startMin)} – ${minToTime12(slot.endMin)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Text(
                        slot.title.ifBlank { slot.courseCode.ifBlank { "Untitled Class" } },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            val metaVenue = listOfNotNull(
                                slot.venue.ifBlank { null },
                                slot.group.ifBlank { null },
                            ).joinToString(" · ")
                            if (metaVenue.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Place,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        metaVenue,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (slot.lecturer.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        slot.lecturer,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        if (slot.meetingUrl.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    runCatching {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(slot.meetingUrl)))
                                    }
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Open class link",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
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
    conflictIds: Set<String>,
    todayDay: Int,
    onSlotClick: (ScheduleSlot) -> Unit,
) {
    val startHour = remember(slots) { (slots.minOfOrNull { it.startMin / 60 } ?: 8).coerceAtMost(8) }
    val endHour = remember(slots) { (slots.maxOfOrNull { (it.endMin + 59) / 60 } ?: 18).coerceAtLeast(18).coerceAtMost(23) }
    val hourHeight = 58.dp
    val dayColWidth = 84.dp
    val axisWidth = 46.dp
    val totalHeight = hourHeight * (endHour - startHour)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(vertical = 10.dp)) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Column(modifier = Modifier.width(axisWidth).padding(top = 32.dp)) {
                    for (h in startHour until endHour) {
                        Box(
                            modifier = Modifier.height(hourHeight).fillMaxWidth().padding(end = 6.dp),
                            contentAlignment = Alignment.TopEnd,
                        ) {
                            Text(
                                String.format("%02d:00", h),
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                days.forEach { d ->
                    val dSlots = slots.filter { it.day == d && it.startMin < it.endMin }
                    Column(modifier = Modifier.width(dayColWidth)) {
                        Box(
                            modifier = Modifier.height(32.dp).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (d == todayDay) MaterialTheme.colorScheme.primary else Color.Transparent,
                            ) {
                                Text(
                                    DAY_SHORT[d].uppercase(),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (d == todayDay) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .height(totalHeight)
                                .fillMaxWidth()
                                .border(0.5.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            for (h in 1 until (endHour - startHour)) {
                                Box(
                                    modifier = Modifier
                                        .offset(y = hourHeight * h)
                                        .fillMaxWidth()
                                        .height(0.5.dp)
                                        .background(MaterialTheme.colorScheme.outline),
                                )
                            }

                            dSlots.forEach { s ->
                                val topDp = hourHeight * ((s.startMin - startHour * 60) / 60f)
                                val hDp = (hourHeight * ((s.endMin - s.startMin) / 60f)).coerceAtLeast(28.dp)
                                val color = parseHexColor(s.color)
                                val clash = s.id in conflictIds
                                Surface(
                                    modifier = Modifier
                                        .offset(y = topDp)
                                        .padding(horizontal = 2.dp, vertical = 1.dp)
                                        .fillMaxWidth()
                                        .height(hDp - 2.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onSlotClick(s) },
                                    color = color.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(
                                        if (clash) 1.5.dp else 1.dp,
                                        if (clash) MaterialTheme.colorScheme.error else color.copy(alpha = 0.55f),
                                    ),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(1.dp),
                                    ) {
                                        Text(
                                            s.courseCode.ifBlank { s.title },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = color,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (s.venue.isNotBlank() && hDp >= 44.dp) {
                                            Text(
                                                s.venue,
                                                fontSize = 9.sp,
                                                color = MaterialTheme.colorScheme.onSurface,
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
    val isNew = initial.id.isBlank() || initial.id.startsWith("sample-")
    var courseCode by remember { mutableStateOf(initial.courseCode) }
    var title by remember { mutableStateOf(initial.title) }
    var group by remember { mutableStateOf(initial.group) }
    var venue by remember { mutableStateOf(initial.venue) }
    var lecturer by remember { mutableStateOf(initial.lecturer) }
    var day by remember { mutableIntStateOf(initial.day) }
    var startMin by remember { mutableIntStateOf(initial.startMin) }
    var endMin by remember { mutableIntStateOf(initial.endMin) }
    var sessionType by remember { mutableStateOf(initial.sessionType) }
    var parity by remember { mutableStateOf(initial.weekParity) }
    var color by remember { mutableStateOf(initial.color) }
    var notes by remember { mutableStateOf(initial.notes) }
    var meetingUrl by remember { mutableStateOf(initial.meetingUrl) }
    var locked by remember { mutableStateOf(initial.userLocked) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (isNew) "Add Class / Event" else "Edit Class",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = courseCode,
                    onValueChange = { courseCode = it },
                    label = { Text("Code") },
                    placeholder = { Text("CSC404") },
                    singleLine = true,
                    modifier = Modifier.weight(0.42f),
                )
                OutlinedTextField(
                    value = group,
                    onValueChange = { group = it },
                    label = { Text("Group") },
                    placeholder = { Text("CS2403A") },
                    singleLine = true,
                    modifier = Modifier.weight(0.58f),
                )
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title / Subject Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Day", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(1, 2, 3, 4, 5, 6, 0).forEach { d ->
                    FilterChip(
                        selected = day == d,
                        onClick = { day = d },
                        label = { Text(DAY_SHORT[d]) },
                    )
                }
            }

            Text("Quick Time Slots", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    Triple("08:00–10:00", 480, 600),
                    Triple("10:00–12:00", 600, 720),
                    Triple("14:00–16:00", 840, 960),
                    Triple("16:00–18:00", 960, 1080),
                    Triple("20:00–22:00", 1200, 1320),
                ).forEach { (lbl, s, e) ->
                    FilterChip(
                        selected = startMin == s && endMin == e,
                        onClick = {
                            startMin = s
                            endMin = e
                        },
                        label = { Text(lbl, fontSize = 12.sp) },
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Start: ${minToTime12(startMin)}", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = startMin.toFloat(),
                        onValueChange = {
                            val stepped = (it.toInt() / 15) * 15
                            startMin = stepped.coerceIn(360, 1350)
                            if (endMin <= startMin) endMin = (startMin + 60).coerceAtMost(1440)
                        },
                        valueRange = 360f..1350f,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("End: ${minToTime12(endMin)}", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = endMin.toFloat(),
                        onValueChange = {
                            val stepped = (it.toInt() / 15) * 15
                            endMin = stepped.coerceIn((startMin + 15).coerceAtMost(1440), 1440)
                        },
                        valueRange = 390f..1440f,
                    )
                }
            }

            Text("Session Type", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("lecture", "tutorial", "lab", "exam", "custom").forEach { t ->
                    FilterChip(
                        selected = sessionType == t,
                        onClick = { sessionType = t },
                        label = { Text(t.replaceFirstChar { it.uppercase() }) },
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = venue,
                    onValueChange = { venue = it },
                    label = { Text("Venue / Room") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = lecturer,
                    onValueChange = { lecturer = it },
                    label = { Text("Lecturer") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }

            Text("Week Parity", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "Every Week", "odd" to "Odd", "even" to "Even").forEach { (k, lbl) ->
                    FilterChip(selected = parity == k, onClick = { parity = k }, label = { Text(lbl) })
                }
            }

            Text("Color", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                COLOR_SWATCHES.forEach { hex ->
                    val c = parseHexColor(hex)
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(
                                width = if (color.equals(hex, true)) 3.dp else 0.dp,
                                color = if (color.equals(hex, true)) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                shape = CircleShape,
                            )
                            .clickable { color = hex },
                    )
                }
            }

            OutlinedTextField(
                value = meetingUrl,
                onValueChange = { meetingUrl = it },
                label = { Text("Online Class Link (optional)") },
                placeholder = { Text("https://meet.google.com/...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (optional)") },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Lock class", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Keep this class intact during auto-sync or generation",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = locked, onCheckedChange = { locked = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!isNew) {
                    OutlinedButton(
                        onClick = { onDelete(initial.id) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text("Delete")
                    }
                }
                Button(
                    onClick = {
                        onSave(
                            initial.copy(
                                courseCode = courseCode,
                                title = title,
                                group = group,
                                venue = venue,
                                lecturer = lecturer,
                                day = day,
                                startMin = startMin,
                                endMin = endMin,
                                sessionType = sessionType,
                                weekParity = parity,
                                color = color,
                                notes = notes,
                                meetingUrl = meetingUrl,
                                userLocked = locked,
                            )
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (isNew) "Add Class" else "Save Changes", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
