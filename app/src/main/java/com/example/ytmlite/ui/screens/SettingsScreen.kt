package com.example.ytmlite.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ytmlite.ui.LibraryViewModel
import com.example.ytmlite.ui.MainViewModel
import com.example.ytmlite.ui.components.SwitchRow

@Composable
internal fun SettingsScreen(vm: MainViewModel, library: LibraryViewModel) {
    val autoplay by vm.autoplay.collectAsStateWithLifecycle()
    val skipVideos by vm.skipVideos.collectAsStateWithLifecycle()
    val offlineSaved by vm.offlineSaved.collectAsStateWithLifecycle()
    val offlineStatus by vm.offlineStatus.collectAsStateWithLifecycle()

    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(library::exportLibrary) }
    val importer = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(library::importLibrary) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(24.dp))
        Text("Playback", style = MaterialTheme.typography.titleMedium)
        SwitchRow("Autoplay related songs when the queue ends", autoplay, vm::setAutoplay)
        SwitchRow("Skip music videos", skipVideos, vm::setSkipVideos)
        Text(
            "Songs added automatically are swapped for their song version, or left out.",
            style = MaterialTheme.typography.bodySmall
        )
        SwitchRow("Keep saved songs offline", offlineSaved, vm::setOfflineSaved)
        Text(
            offlineStatus.ifEmpty { "Downloads use data and storage. Turning this off deletes them." },
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(Modifier.height(24.dp))
        Text("Library", style = MaterialTheme.typography.titleMedium)
        Text(
            "Export saves your songs and playlists to a file. Import adds what is new.",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { exporter.launch("ytm-lite-library.json") }) { Text("Export") }
            OutlinedButton(onClick = {
                // Some file managers label .json files as plain text or binary
                importer.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
            }) { Text("Import") }
        }
    }
}
