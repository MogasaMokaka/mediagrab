package com.mediagrab.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun AboutScreen(vm: MainViewModel) {
    BackHandler { vm.open(Screen.SETTINGS) }
    val links = LocalUriHandler.current
    val tag = "v${BuildConfig.VERSION_NAME}"
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "About", modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = { vm.open(Screen.SETTINGS) }) { Text("Done") }
            }
            Text("MediaGrab ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
            Text(
                "For personal use only. Respect creators and the terms of each platform. " +
                    "You are responsible for what you download."
            )
            Text(
                "MediaGrab is free software under the GNU GPL, version 3 or later, and comes with no warranty. " +
                    "The complete source code of this exact version is public."
            )
            TextButton(onClick = { links.openUri("${Updater.REPO}/tree/$tag") }) { Text("Source code of $tag") }
            TextButton(onClick = { links.openUri("${Updater.REPO}/blob/$tag/LICENSE") }) { Text("Licence (GPL-3.0)") }
            TextButton(onClick = { links.openUri("${Updater.REPO}/blob/$tag/THIRD_PARTY_NOTICES.md") }) {
                Text("Third-party licences")
            }
        }
    }
}
