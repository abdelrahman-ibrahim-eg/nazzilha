package com.junkfood.seal.ui.page.musicremoval

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MusicOff
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.junkfood.seal.MusicRemovalService
import com.junkfood.seal.R
import com.junkfood.seal.ui.component.BackButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicRemovalPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val state by MusicRemovalService.state.collectAsStateWithLifecycle()
    var pickedName by remember { mutableStateOf<String?>(null) }
    var pickedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var audioOnly by remember { mutableStateOf(false) }
    var crf by remember { mutableStateOf(28) }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                pickedUri = uri
                pickedName =
                    runCatching {
                            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                                val idx =
                                    c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                                if (c.moveToFirst() && idx >= 0) c.getString(idx) else null
                            }
                        }
                        .getOrNull() ?: "video"
            }
        }

    val running =
        state.status == MusicRemovalService.Status.DOWNLOADING_MODEL ||
            state.status == MusicRemovalService.Status.EXTRACTING ||
            state.status == MusicRemovalService.Status.SEPARATING ||
            state.status == MusicRemovalService.Status.ENCODING ||
            state.status == MusicRemovalService.Status.COMPRESSING

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.music_removal_title)) },
                navigationIcon = { BackButton { onBack() } },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier.padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card {
                Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        stringResource(R.string.music_removal_disclaimer),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            OutlinedButton(
                onClick = { picker.launch(arrayOf("video/*", "audio/*")) },
                enabled = !running,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    if (audioOnly) Icons.Outlined.AudioFile else Icons.Outlined.VideoFile,
                    null,
                )
                Text(
                    pickedName ?: stringResource(R.string.music_removal_pick_file),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !audioOnly,
                    onClick = { audioOnly = false },
                    enabled = !running,
                    label = { Text(stringResource(R.string.music_removal_output_video)) },
                )
                FilterChip(
                    selected = audioOnly,
                    onClick = { audioOnly = true },
                    enabled = !running,
                    label = { Text(stringResource(R.string.music_removal_output_audio)) },
                )
            }

            if (running) {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text =
                        when (state.status) {
                            MusicRemovalService.Status.DOWNLOADING_MODEL ->
                                stringResource(R.string.music_removal_model_download) +
                                    " (${(state.progress * 100).toInt()}%)"
                            MusicRemovalService.Status.SEPARATING ->
                                stringResource(R.string.music_removal_working) +
                                    " (${(state.progress * 100).toInt()}%)"
                            MusicRemovalService.Status.COMPRESSING ->
                                stringResource(R.string.compress_working)
                            else -> stringResource(R.string.music_removal_preparing)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(
                    onClick = { MusicRemovalService.cancel(context) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            } else {
                Button(
                    onClick = {
                        pickedUri?.let {
                            MusicRemovalService.start(
                                context,
                                it,
                                pickedName ?: "audio",
                                audioOnly,
                            )
                        }
                    },
                    enabled = pickedUri != null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.MusicOff, null)
                    Text(
                        stringResource(R.string.music_removal_start),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }

            androidx.compose.material3.HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            Text(
                stringResource(R.string.compress_section_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Card {
                Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        stringResource(R.string.compress_disclaimer),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = crf == 23,
                    onClick = { crf = 23 },
                    enabled = !running,
                    label = { Text(stringResource(R.string.compress_light)) },
                )
                FilterChip(
                    selected = crf == 28,
                    onClick = { crf = 28 },
                    enabled = !running,
                    label = { Text(stringResource(R.string.compress_balanced)) },
                )
                FilterChip(
                    selected = crf == 33,
                    onClick = { crf = 33 },
                    enabled = !running,
                    label = { Text(stringResource(R.string.compress_smallest)) },
                )
            }
            OutlinedButton(
                onClick = {
                    pickedUri?.let { MusicRemovalService.startCompress(context, it, pickedName ?: "video", crf) }
                },
                enabled = !running && pickedUri != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.compress_start))
            }

            when (state.status) {
                MusicRemovalService.Status.DONE ->
                    Text(
                        stringResource(R.string.music_removal_done) + "\n" + (state.outputPath ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                MusicRemovalService.Status.ERROR ->
                    Text(
                        stringResource(R.string.music_removal_error) + ": " + (state.error ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                MusicRemovalService.Status.CANCELLED ->
                    Text(
                        stringResource(R.string.music_removal_cancelled),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                else -> {}
            }
        }
    }
}
