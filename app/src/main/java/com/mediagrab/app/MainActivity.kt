package com.mediagrab.app

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MediaGrabTheme { App() } }
    }
}

@Composable
fun MediaGrabTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun App(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    when (state.screen) {
        Screen.MAIN -> MainScreen(state, vm)
        Screen.SETTINGS -> SettingsScreen(state, vm)
        Screen.INSTAGRAM_LOGIN -> InstagramLoginScreen(vm)
        Screen.ABOUT -> AboutScreen(vm)
    }
    state.consent?.let { GalleryDlDialog(it, vm) }
}

@Composable
fun MainScreen(state: UiState, vm: MainViewModel) {
    val context = LocalContext.current
    var showDetails by rememberSaveable { mutableStateOf(false) }

    state.playlist?.let { list ->
        AlertDialog(
            onDismissRequest = vm::dismissPlaylist,
            title = { Text("Download the whole playlist?") },
            text = { Text("\"${list.title}\" has ${list.count} videos. This can use a lot of data and storage.") },
            confirmButton = { TextButton(onClick = { vm.download("all") }) { Text("Download all ${list.count}") } },
            dismissButton = {
                Row {
                    TextButton(onClick = vm::dismissPlaylist) { Text("Cancel") }
                    TextButton(onClick = { vm.download("first") }) { Text("Only the first") }
                }
            },
        )
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "MediaGrab", modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = { vm.open(Screen.SETTINGS) }) { Text("Settings") }
            }
            Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)

            UpdateCard(state, vm)

            OutlinedTextField(
                value = state.input,
                onValueChange = vm::onInputChange,
                label = { Text("Paste a link or shared text") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 4,
                enabled = !state.busy,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)?.coerceToText(context)?.toString()
                        if (!text.isNullOrBlank()) vm.onInputChange(text)
                    },
                    enabled = !state.busy,
                ) { Text("Paste") }
                Button(onClick = { vm.download() }, enabled = !state.busy && !state.updating) { Text("Download") }
            }

            state.info?.let { info ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (info.thumbnail != null) {
                            AsyncImage(
                                model = info.thumbnail,
                                contentDescription = "Thumbnail",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 72.dp, height = 96.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                        }
                        Column {
                            Text(info.title, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall)
                            Text(
                                listOf(info.author, info.platform, Formatters.counts(info.photos, info.videos))
                                    .filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }

            if (state.stage.isNotBlank()) Text(state.stage, style = MaterialTheme.typography.bodyMedium)

            if (state.showProgress) {
                val f = state.fraction
                if (f != null) {
                    LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (state.progressText.isNotBlank()) {
                    Text(state.progressText, style = MaterialTheme.typography.bodySmall)
                }
            }

            state.error?.let {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(it, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
            state.success?.let {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Text(it, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }

            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { showDetails = !showDetails }) {
                Text(if (showDetails) "Hide details ▲" else "Details ▼")
            }
            if (showDetails) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SelectionContainer {
                        Text(
                            text = state.log.joinToString("\n").ifBlank { "No log yet." },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .padding(8.dp)
                                .heightIn(max = 400.dp)
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState()),
                        )
                    }
                }
            }
        }
    }
}

/** Nothing of gallery-dl is fetched before "Download" is tapped here. */
@Composable
fun GalleryDlDialog(reason: ConsentReason, vm: MainViewModel) {
    val links = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = { vm.answerGalleryDl(ConsentAnswer.DISMISSED) },
        title = { Text("Download gallery-dl?") },
        text = {
            Column {
                Text(
                    "Photos need gallery-dl, a separate program by Mike Fährmann. It is not part of MediaGrab. " +
                        "The app will download it from PyPI (about 1 MB) and keep it up to date.\n\n" +
                        "Its licence is GPL-2.0-only.\n\n" +
                        if (reason == ConsentReason.LINK) "If you cancel, the app still downloads videos."
                        else "If you cancel, nothing is updated now. Videos keep working."
                )
                TextButton(onClick = { links.openUri(GALLERY_DL_SOURCE) }) { Text("Source code") }
                TextButton(onClick = { links.openUri(GALLERY_DL_LICENCE) }) { Text("Licence") }
            }
        },
        confirmButton = { TextButton(onClick = { vm.answerGalleryDl(ConsentAnswer.DOWNLOAD_TAPPED) }) { Text("Download") } },
        dismissButton = { TextButton(onClick = { vm.answerGalleryDl(ConsentAnswer.CANCEL_TAPPED) }) { Text("Cancel") } },
    )
}

/** Shown on the main screen and in Settings when a new version is available. */
@Composable
fun UpdateCard(state: UiState, vm: MainViewModel) {
    val release = state.release ?: return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Version ${release.version} is available", style = MaterialTheme.typography.titleMedium)
            if (release.notes.isNotBlank()) {
                Text("What's new", style = MaterialTheme.typography.labelLarge)
                Text(release.notes, style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "The app downloads and checks the update. Android then asks you to confirm with one tap.",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = vm::installUpdate, enabled = !state.appUpdating && !state.busy) { Text("Update") }
            if (state.appUpdateText.isNotBlank()) Text(state.appUpdateText, style = MaterialTheme.typography.bodySmall)
        }
    }
}
