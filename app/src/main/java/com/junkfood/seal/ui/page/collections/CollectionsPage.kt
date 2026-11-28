package com.junkfood.seal.ui.page.collections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.database.objects.DownloadedVideoInfo
import com.junkfood.seal.database.objects.CollectionItem
import com.junkfood.seal.database.objects.VideoCollection
import com.junkfood.seal.ui.component.BackButton
import com.junkfood.seal.util.DatabaseUtil
import com.junkfood.seal.util.FileUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Dialog to add a downloaded video to a list (or create a new one). */
@Composable
fun AddToCollectionDialog(videoInfo: DownloadedVideoInfo, onDismissRequest: () -> Unit) {
    val scope = rememberCoroutineScope()
    val dao = remember { DatabaseUtil.getCollectionDao() }
    val collections by dao.getCollections().collectAsState(initial = emptyList())
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(R.string.add_to_collection)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyColumn {
                    items(collections) { collection ->
                        ListItem(
                            headlineContent = { Text(collection.name) },
                            leadingContent = { Icon(Icons.Outlined.PlaylistPlay, null) },
                            modifier =
                                Modifier.clickable {
                                    scope.launch(Dispatchers.IO) {
                                        dao.addItem(
                                            CollectionItem(
                                                collectionId = collection.id,
                                                videoId = videoInfo.id,
                                            )
                                        )
                                    }
                                    onDismissRequest()
                                },
                        )
                    }
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.new_collection_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = newName.isNotBlank(),
                onClick = {
                    val name = newName.trim()
                    scope.launch(Dispatchers.IO) {
                        val id = dao.insertCollection(VideoCollection(name = name)).toInt()
                        dao.addItem(CollectionItem(collectionId = id, videoId = videoInfo.id))
                    }
                    onDismissRequest()
                },
            ) {
                Text(stringResource(R.string.create_and_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Page listing all collections. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionsPage(onBack: () -> Unit, onOpenCollection: (Int) -> Unit) {
    val dao = remember { DatabaseUtil.getCollectionDao() }
    val collections by dao.getCollections().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var showNewDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.collections_title)) },
                navigationIcon = { BackButton { onBack() } },
                actions = {
                    IconButton(onClick = { showNewDialog = true }) {
                        Icon(Icons.Outlined.Add, stringResource(R.string.new_collection))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding).fillMaxSize()) {
            items(collections, key = { it.id }) { collection ->
                ListItem(
                    headlineContent = { Text(collection.name) },
                    leadingContent = { Icon(Icons.Outlined.PlaylistPlay, null) },
                    trailingContent = {
                        IconButton(
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    dao.deleteItemsOfCollection(collection.id)
                                    dao.deleteCollection(collection.id)
                                }
                            }
                        ) {
                            Icon(
                                Icons.Outlined.Delete,
                                stringResource(R.string.remove),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    },
                    modifier = Modifier.clickable { onOpenCollection(collection.id) },
                )
            }
        }
    }

    if (showNewDialog) {
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text(stringResource(R.string.new_collection)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.new_collection_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val name = newName.trim()
                        scope.launch(Dispatchers.IO) {
                            dao.insertCollection(VideoCollection(name = name))
                        }
                        newName = ""
                        showNewDialog = false
                    },
                ) {
                    Text(stringResource(R.string.create))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

/** Page with the videos inside one collection. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionDetailPage(collectionId: Int, onBack: () -> Unit) {
    val dao = remember { DatabaseUtil.getCollectionDao() }
    val videos by dao.getVideosOfCollection(collectionId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.collections_title)) },
                navigationIcon = { BackButton { onBack() } },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding).fillMaxSize()) {
            items(videos, key = { it.id }) { video ->
                ListItem(
                    headlineContent = { Text(video.videoTitle) },
                    supportingContent = { Text(video.videoAuthor) },
                    trailingContent = {
                        IconButton(
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    dao.removeItem(collectionId, video.id)
                                }
                            }
                        ) {
                            Icon(
                                Icons.Outlined.Delete,
                                stringResource(R.string.remove),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    },
                    modifier = Modifier.clickable { FileUtil.openFile(path = video.videoPath) {} },
                )
            }
        }
    }
}
