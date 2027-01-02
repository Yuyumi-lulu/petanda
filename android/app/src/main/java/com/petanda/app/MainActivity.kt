package com.petanda.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
import com.petanda.app.ui.theme.PetandaTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: PetandaViewModel by viewModels()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by vm.state.collectAsState()
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(state.message) {
                state.message?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    vm.clearMessage()
                }
            }

            PetandaTheme(themeMode = state.settings.theme) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                            ),
                            title = {
                                Text(
                                    "Petanda",
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                            },
                        )
                    },
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            NavigationBarItem(
                                selected = state.activeTab == 0,
                                onClick = { vm.selectTab(0) },
                                icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                                label = { Text("Schedule") },
                            )
                            NavigationBarItem(
                                selected = state.activeTab == 1,
                                onClick = { vm.selectTab(1) },
                                icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                                label = { Text("Generator") },
                            )
                            NavigationBarItem(
                                selected = state.activeTab == 2,
                                onClick = { vm.selectTab(2) },
                                icon = { Icon(Icons.Default.Palette, contentDescription = null) },
                                label = { Text("Studio") },
                            )
                            NavigationBarItem(
                                selected = state.activeTab == 3,
                                onClick = { vm.selectTab(3) },
                                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                label = { Text("Settings") },
                            )
                        }
                    },
                ) { padding ->
                    Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                        when (state.activeTab) {
                            0 -> ScheduleScreen(
                                state = state,
                                onSaveSlot = { vm.saveSlot(it) },
                                onDeleteSlot = { vm.deleteSlot(it) },
                                onOpenGeneratorTab = { vm.selectTab(1) },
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
            }
        }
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
