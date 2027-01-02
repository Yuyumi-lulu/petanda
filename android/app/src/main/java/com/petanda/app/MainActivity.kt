package com.petanda.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.petanda.app.ui.PetandaViewModel
import com.petanda.app.ui.screens.GeneratorScreen
import com.petanda.app.ui.screens.ScheduleScreen
import com.petanda.app.ui.screens.SettingsScreen
import com.petanda.app.ui.screens.StudioScreen
import com.petanda.app.ui.theme.APP_THEMES
import com.petanda.app.ui.theme.AppThemeSpec
import com.petanda.app.ui.theme.LocalAppThemeSpec
import com.petanda.app.ui.theme.PetandaTheme
import com.petanda.app.ui.theme.resolveThemeSpec
import kotlinx.coroutines.launch

private data class DockItem(val index: Int, val label: String, val icon: ImageVector)

private val DOCK_ITEMS = listOf(
    DockItem(0, "Schedule", Icons.Default.CalendarMonth),
    DockItem(1, "Generator", Icons.Default.AutoAwesome),
    DockItem(2, "Studio", Icons.Default.Palette),
    DockItem(3, "Settings", Icons.Default.Settings),
)

class MainActivity : ComponentActivity() {
    private val vm: PetandaViewModel by viewModels()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by vm.state.collectAsState()
            val snackbarHostState = remember { SnackbarHostState() }
            val systemDark = isSystemInDarkTheme()
            val activeSpec = resolveThemeSpec(state.settings.theme, systemDark)
            var showThemeSheet by remember { mutableStateOf(false) }

            LaunchedEffect(activeSpec.isDark) {
                if (activeSpec.isDark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                    )
                }
            }

            LaunchedEffect(state.message) {
                state.message?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    vm.clearMessage()
                }
            }

            PetandaTheme(themeMode = state.settings.theme) {
                val spec = LocalAppThemeSpec.current
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                            ),
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                    Text(
                                        "Petanda",
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.5).sp,
                                        color = MaterialTheme.colorScheme.onBackground,
                                    )
                                    if (spec.isOled) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        ) {
                                            Text(
                                                "OLED",
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            },
                            actions = {
                                Surface(
                                    modifier = Modifier
                                        .padding(end = 12.dp)
                                        .clip(CircleShape)
                                        .clickable { showThemeSheet = true }
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = CircleShape,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Palette,
                                            contentDescription = "Switch theme",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            spec.name.substringBefore(" "),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            },
                        )
                    },
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.padding(bottom = 84.dp),
                        )
                    },
                ) { padding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = padding.calculateTopPadding()),
                    ) {
                        Crossfade(
                            targetState = state.activeTab,
                            animationSpec = tween(220),
                            label = "tab_crossfade",
                        ) { tab ->
                            Box(modifier = Modifier.fillMaxSize()) {
                                when (tab) {
                                    0 -> ScheduleScreen(
                                        state = state,
                                        onSaveSlot = { vm.saveSlot(it) },
                                        onDeleteSlot = { vm.deleteSlot(it) },
                                        onOpenGeneratorTab = { vm.selectTab(1) },
                                        onTickRefresh = { vm.refreshNowNext() },
                                    )
                                    1 -> GeneratorScreen(state = state, vm = vm)
                                    2 -> StudioScreen(state = state, vm = vm)
                                    else -> SettingsScreen(
                                        state = state,
                                        vm = vm,
                                        onGoogleSignIn = { launchGoogleSignIn() },
                                    )
                                }
                            }
                        }

                        // Floating Pill Dock
                        FloatingDockBar(
                            activeTab = state.activeTab,
                            isOled = spec.isOled,
                            onSelect = { vm.selectTab(it) },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }

                if (showThemeSheet) {
                    QuickThemeBottomSheet(
                        selectedThemeId = state.settings.theme,
                        onSelectTheme = { id ->
                            vm.updateSettings(state.settings.copy(theme = id))
                        },
                        onDismiss = { showThemeSheet = false },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshNowNext()
    }

    private fun launchGoogleSignIn() {
        lifecycleScope.launch {
            runCatching {
                val cm = CredentialManager.create(this@MainActivity)
                val option = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(getString(R.string.default_web_client_id))
                    .build()
                val req = GetCredentialRequest.Builder()
                    .addCredentialOption(option)
                    .build()
                val resp = cm.getCredential(this@MainActivity, req)
                val cred = GoogleIdTokenCredential.createFrom(resp.credential.data)
                vm.signInWithIdToken(cred.idToken)
            }.onFailure {
                vm.reportAuthError(
                    "Google Sign-In unavailable (ensure this app's SHA-1 is added in Firebase Console): ${it.localizedMessage}"
                )
            }
        }
    }
}

@Composable
private fun FloatingDockBar(
    activeTab: Int,
    isOled: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (!isOled) Modifier.shadow(14.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black.copy(alpha = 0.25f))
                else Modifier
            )
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(28.dp)),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isOled) 0.96f else 0.95f),
        tonalElevation = if (isOled) 0.dp else 6.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DOCK_ITEMS.forEach { item ->
                val active = activeTab == item.index
                val pillBg by animateColorAsState(
                    if (active) MaterialTheme.colorScheme.primary.copy(alpha = if (isOled) 0.2f else 0.14f) else Color.Transparent,
                    animationSpec = tween(200),
                    label = "dock_bg",
                )
                val fg by animateColorAsState(
                    if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(200),
                    label = "dock_fg",
                )

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .background(pillBg)
                        .clickable { onSelect(item.index) }
                        .padding(horizontal = if (active) 14.dp else 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        item.icon,
                        contentDescription = item.label,
                        tint = fg,
                        modifier = Modifier.size(20.dp),
                    )
                    if (active) {
                        Text(
                            item.label,
                            color = fg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickThemeBottomSheet(
    selectedThemeId: String,
    onSelectTheme: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Choose App Theme", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Themes also restyle your 2×2 home-screen widget automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(APP_THEMES, key = { it.id }) { item ->
                    ThemePreviewCard(
                        spec = item,
                        selected = selectedThemeId == item.id,
                        onClick = { onSelectTheme(item.id) },
                    )
                }
            }
        }
    }
}

@Composable
fun ThemePreviewCard(
    spec: AppThemeSpec,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) spec.swatchAccent else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(18.dp),
            )
            .clickable(onClick = onClick),
        color = spec.swatchBg,
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(
            modifier = Modifier.padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(spec.swatchAccent),
                    )
                    if (spec.isOled) {
                        Surface(
                            shape = CircleShape,
                            color = spec.swatchAccent.copy(alpha = 0.2f),
                        ) {
                            Text(
                                "OLED",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = spec.swatchAccent,
                            )
                        }
                    }
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(spec.swatchAccent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = if (spec.isDark) Color.Black else Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }

            // Miniature card preview strip
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(spec.swatchCard)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    spec.name,
                    color = if (spec.isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    spec.tagline,
                    color = if (spec.isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
