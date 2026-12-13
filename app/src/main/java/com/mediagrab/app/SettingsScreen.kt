package com.mediagrab.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(state: UiState, vm: MainViewModel) {
    BackHandler { vm.open(Screen.MAIN) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importCookies(uri)
    }
    val small = MaterialTheme.typography.bodySmall
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Settings", modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = { vm.open(Screen.MAIN) }) { Text("Done") }
            }

            Text("Max video quality", style = MaterialTheme.typography.titleMedium)
            MaxQuality.entries.forEach { q ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(state.maxQuality == q, role = Role.RadioButton) { vm.setMaxQuality(q) },
                ) {
                    RadioButton(
                        selected = state.maxQuality == q, onClick = null,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                    Text(q.label)
                }
            }
            Text("Photos are always saved in the largest size the site offers.", style = small)

            HorizontalDivider()
            Text("App", style = MaterialTheme.typography.titleMedium)
            Text("MediaGrab ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
            if (state.release != null) {
                UpdateCard(state, vm)
            } else {
                Button(onClick = { vm.checkForUpdate() }, enabled = !state.appUpdating) { Text("Check for updates") }
                if (state.appUpdateText.isNotBlank()) Text(state.appUpdateText, style = small)
            }
            TextButton(onClick = { vm.open(Screen.ABOUT) }) { Text("About and licences") }

            HorizontalDivider()
            Text("Download engine", style = MaterialTheme.typography.titleMedium)
            state.packages.forEach {
                Text("${it.name}  ${it.version.orEmpty()}  (${it.source})", style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                "Last checked: " + if (state.lastEngineCheck == 0L) "never"
                else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(state.lastEngineCheck)),
                style = small,
            )
            Text("Updates by itself once a day on Wi-Fi.", style = small)
            Button(onClick = vm::updateEngine, enabled = !state.busy && !state.updating) { Text("Update engine") }
            if (state.packages.any { it.name == "gallery-dl" && it.version != null }) {
                OutlinedButton(onClick = vm::removeGalleryDl, enabled = !state.busy && !state.updating) {
                    Text("Remove gallery-dl")
                }
            }
            if (state.updateText.isNotBlank()) Text(state.updateText, style = small)

            HorizontalDivider()
            Text("Instagram", style = MaterialTheme.typography.titleMedium)
            Text(
                "Most Instagram posts need a login. Your login stays on this phone and is only sent to Instagram. " +
                    "Heavy use can get an account flagged or limited, so download in moderation.",
                style = small,
            )
            Text(if (state.instagramLoggedIn) "Status: logged in" else "Status: not logged in")
            Button(onClick = { vm.open(Screen.INSTAGRAM_LOGIN) }, enabled = !state.busy) {
                Text(if (state.instagramLoggedIn) "Log in again" else "Log in to Instagram")
            }
            OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !state.busy) {
                Text("Import cookies.txt")
            }
            if (state.instagramLoggedIn) {
                TextButton(onClick = vm::logOutInstagram, enabled = !state.busy) { Text("Log out on this phone") }
            }
            if (state.instagramText.isNotBlank()) Text(state.instagramText, style = small)
        }
    }
}
