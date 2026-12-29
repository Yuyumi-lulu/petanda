package com.petanda.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.petanda.app.R
import com.petanda.app.data.COLOR_SWATCHES
import com.petanda.app.data.sanitizeSlug
import com.petanda.app.ui.PetandaViewModel
import com.petanda.app.ui.UiState
import com.petanda.app.ui.theme.parseHexColor

@Composable
fun WebsiteBuilderScreen(state: UiState, vm: PetandaViewModel) {
    val ctx = LocalContext.current
    val baseUrl = stringResource(R.string.petanda_web_base_url)
    val site = state.site
    val eligible = vm.getEligiblePublicSlots(site)
    val privateCount = state.slots.count { it.isPrivate }
    val customCount = state.slots.count { it.source == "custom" }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("My Timetable Website", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Build your own shareable page at /site/${site.slug.ifEmpty { "your-slug" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("Public", eligible.size.toString(), Modifier.weight(1f))
                StatTile("Hidden Private", privateCount.toString(), Modifier.weight(1f))
                StatTile("Custom", customCount.toString(), Modifier.weight(1f))
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = site.slug,
                        onValueChange = { vm.updateSiteDraft(site.copy(slug = sanitizeSlug(it))) },
                        label = { Text("URL Slug (e.g. cs240-3a)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = site.siteTitle,
                        onValueChange = { vm.updateSiteDraft(site.copy(siteTitle = it.take(80))) },
                        label = { Text("Website Title") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = site.subtitle,
                        onValueChange = { vm.updateSiteDraft(site.copy(subtitle = it.take(200))) },
                        label = { Text("Subtitle / Semester") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = site.authorLabel,
                        onValueChange = { vm.updateSiteDraft(site.copy(authorLabel = it.take(60))) },
                        label = { Text("Display Name / Author") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )

                    Text("What to Publish", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = site.publishMode == "merged",
                            onClick = { vm.updateSiteDraft(site.copy(publishMode = "merged")) },
                            label = { Text("Merged schedule") },
                        )
                        FilterChip(
                            selected = site.publishMode == "custom_only",
                            onClick = { vm.updateSiteDraft(site.copy(publishMode = "custom_only")) },
                            label = { Text("Custom only") },
                        )
                    }

                    Text("Week Layout", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("mon_fri" to "Mon–Fri", "sun_thu" to "Sun–Thu", "full_week" to "Full Week").forEach { (k, lbl) ->
                            FilterChip(
                                selected = site.weekPreset == k,
                                onClick = { vm.updateSiteDraft(site.copy(weekPreset = k)) },
                                label = { Text(lbl) },
                            )
                        }
                    }

                    Text("Accent Color", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        COLOR_SWATCHES.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColor(hex))
                                    .border(
                                        if (site.accentColor.equals(hex, true)) 2.5.dp else 0.dp,
                                        MaterialTheme.colorScheme.onSurface,
                                        CircleShape,
                                    )
                                    .clickable { vm.updateSiteDraft(site.copy(accentColor = hex)) },
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Allow classmates to import", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = site.allowImport, onCheckedChange = { vm.updateSiteDraft(site.copy(allowImport = it)) })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Make website public", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = site.isPublished, onCheckedChange = { vm.updateSiteDraft(site.copy(isPublished = it)) })
                    }

                    Button(
                        onClick = { vm.publishSite() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.busy,
                    ) { Text(if (state.user == null) "Sign in to Publish Live" else "Publish Website") }

                    if (site.slug.isNotEmpty() && state.mySites.any { it.slug == site.slug }) {
                        val url = "$baseUrl/site/${site.slug}"
                        OutlinedButton(
                            onClick = {
                                val i = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, url)
                                }
                                ctx.startActivity(Intent.createChooser(i, "Share timetable link"))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Share $url") }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Offline & Calendar Exports", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.shareStandaloneHtml() }, modifier = Modifier.weight(1f)) {
                            Text("Share HTML")
                        }
                        OutlinedButton(onClick = { vm.shareIcs() }, modifier = Modifier.weight(1f)) {
                            Text("Export .ics")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
