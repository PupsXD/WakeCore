package com.wakecore.app.ui.sounds

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.data.sound.*
import com.wakecore.app.domain.model.SoundItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SoundLibraryScreen(modifier: Modifier = Modifier) {
    Library(modifier.fillMaxSize())
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun LibraryPreview() {
    com.wakecore.app.ui.theme.WakeCoreTheme {
        Surface { SoundLibraryScreen(Modifier.safeDrawingPadding()) }
    }
}

@Composable
fun SoundPlaylistPickerDialog(
    selectedSounds: List<SoundItem>,
    onConfirm: (List<SoundItem>) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxWidth().fillMaxHeight(.94f).padding(horizontal = 8.dp),
            shape = RoundedCornerShape(20.dp)) {
            Library(Modifier.fillMaxSize(), selectedSounds, onConfirm, onDismiss)
        }
    }
}

@Composable
private fun Library(
    modifier: Modifier,
    initial: List<SoundItem> = emptyList(),
    onConfirm: ((List<SoundItem>) -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val store = remember(context) { WakeCoreStore.getInstance(context) }
    val saved by store.savedSounds.collectAsStateWithLifecycle()
    val settings by store.settings.collectAsStateWithLifecycle()
    val cache = remember(context) { SoundCacheManager(context) }
    val player = remember { SoundPreviewPlayer() }
    val preview by player.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(player) { onStopOrDispose { player.release() } }
    val scope = rememberCoroutineScope()
    val picker = onConfirm != null
    var selectedIds by rememberSaveable { mutableStateOf(ArrayList(initial.map { it.id }.distinct())) }
    fun select(sound: SoundItem) {
        selectedIds = ArrayList(if (sound.id in selectedIds) selectedIds - sound.id else selectedIds + sound.id)
    }

    var tab by rememberSaveable { mutableIntStateOf(if (picker) 1 else 0) }
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(MemeCategory.TRENDING) }
    var retry by remember { mutableIntStateOf(0) }
    val region = settings.defaultRegion
    val pending = remember { mutableStateListOf<String>() }
    val snackbar = remember { SnackbarHostState() }
    fun notify(message: String) { scope.launch { snackbar.showSnackbar(message) } }
    LaunchedEffect(preview) { (preview as? PreviewState.Error)?.let { snackbar.showSnackbar(it.message) } }
    var importing by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch {
            importing = true
            try {
                for (uri in uris) {
                    withContext(Dispatchers.IO) { cache.importLocalAudio(context, uri) }
                        .onFailure { notify("Не удалось импортировать аудио: " + it.localizedMessage.orEmpty()) }
                }
            } finally { importing = false }
        }
    }
    fun download(sound: OnlineMemeSound) {
        if (sound.id in pending) return
        pending.add(sound.id)
        scope.launch {
            try {
                MyInstantsRepository.downloadAndCache(context, sound)
                    .onSuccess { if (picker && it.id !in selectedIds) select(it) }
                    .onFailure { notify("Не удалось скачать звук. Попробуйте ещё раз.") }
            } finally { pending.remove(sound.id) }
        }
    }

    Column(modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (picker) "Звуки будильника" else "Библиотека звуков", style = MaterialTheme.typography.headlineSmall)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Онлайн-мемы", "Оффлайн-пак", "Мои звуки").forEachIndexed { index, label ->
                SegmentedButton(selected = tab == index, onClick = { player.stop(); tab = index },
                    shape = SegmentedButtonDefaults.itemShape(index, 3), icon = {},
                    contentPadding = PaddingValues(horizontal = 2.dp)) {
                    Text(label, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        key(tab) {
            when (tab) {
                0 -> OnlineList(Modifier.weight(1f), region, category, query, search, retry,
                    onQuery = { query = it; if (it.isEmpty()) search = "" },
                    onSearch = { search = query.trim(); retry++ },
                    onRegion = { value -> scope.launch {
                        withContext(Dispatchers.IO) { runCatching { store.updateSettings { it.copy(defaultRegion = value) } } }
                            .onFailure { notify("Не удалось сохранить регион") }
                    } },
                    onCategory = { category = it; query = ""; search = "" }, onRetry = { retry++ }) { sound ->
                    val local = saved.find { it.id == sound.id }
                    SoundRow(sound.title, sound.id, preview, {
                        if (local != null) player.togglePreview(context, local) else player.toggleOnlinePreview(sound)
                    }) {
                        when {
                            sound.id in pending -> Spinner()
                            picker -> Checkbox(sound.id in selectedIds, onCheckedChange = {
                                if (local != null) select(local) else download(sound)
                            })
                            else -> IconButton(onClick = { download(sound) }, enabled = local == null) {
                                Icon(if (local == null) Icons.Default.Download else Icons.Default.Check,
                                    if (local == null) "Скачать" else "Сохранено")
                            }
                        }
                    }
                }
                else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (tab == 2) {
                        item {
                            OutlinedButton(onClick = { importer.launch(arrayOf("audio/*")) },
                                enabled = !importing, modifier = Modifier.fillMaxWidth()) {
                                Text(if (importing) "Импортируем…" else "Импортировать аудио с телефона")
                            }
                        }
                        if (saved.isEmpty()) item { Text("Пока нет сохранённых звуков") }
                    }
                    items(if (tab == 1) BuiltInSounds.all() else saved, key = { it.id }) { sound ->
                        SoundRow(sound.title, sound.id, preview, { player.togglePreview(context, sound) },
                            badge = if (tab == 1) (if (sound.isMeme) "Мем" else "Классика") else null) {
                            if (picker) Checkbox(sound.id in selectedIds, onCheckedChange = { select(sound) })
                            else if (tab == 2) IconButton(onClick = {
                                if (preview == PreviewState.Playing(sound.id) || preview == PreviewState.Loading(sound.id)) player.stop()
                                scope.launch {
                                    withContext(Dispatchers.IO) { runCatching { cache.deleteSavedSound(context, sound) } }
                                        .onFailure { notify("Не удалось удалить файл") }
                                }
                            }) { Icon(Icons.Default.DeleteOutline, "Удалить") }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar)
        if (onConfirm != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onDismiss?.invoke() }) { Text("Отмена") }
                Button(onClick = {
                    val available = (initial + BuiltInSounds.all() + store.savedSounds.value).associateBy { it.id }
                    onConfirm(selectedIds.mapNotNull(available::get))
                }, enabled = pending.isEmpty()) { Text("Готово (" + selectedIds.size + ")") }
            }
        }
    }
}

@Composable
private fun OnlineList(
    modifier: Modifier, region: String, category: MemeCategory, query: String, search: String, retry: Int,
    onQuery: (String) -> Unit, onSearch: () -> Unit, onRegion: (String) -> Unit,
    onCategory: (MemeCategory) -> Unit, onRetry: () -> Unit, row: @Composable (OnlineMemeSound) -> Unit,
) {
    var result by remember(region, category, search, retry) { mutableStateOf<Result<List<OnlineMemeSound>>?>(null) }
    LaunchedEffect(region, category, search, retry) {
        result = if (search.isEmpty()) MyInstantsRepository.fetchFeed(region, category)
            else MyInstantsRepository.search(search, region)
    }
    val response = result
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            OutlinedTextField(query, onQuery, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Поиск мемных звуков: vine boom, fart, bruh...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                trailingIcon = {
                    Row {
                        if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Close, "Очистить") }
                        IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "Искать") }
                    }
                })
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(region.equals("ru", true), { onRegion("ru") }, { Text("RU") })
                FilterChip(!region.equals("ru", true), { onRegion("global") }, { Text("Global") })
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MemeCategory.entries.forEach {
                    FilterChip(category == it && search.isEmpty(), { onCategory(it) }, { Text(it.labelRu) })
                }
            }
        }
        when {
            response == null -> item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { Spinner() } }
            response.isFailure || response.getOrNull().isNullOrEmpty() -> item {
                Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (response.isFailure) "MyInstants недоступен. Проверьте соединение." else "Звуки не найдены")
                    TextButton(onClick = onRetry) { Text("Повторить") }
                }
            }
            else -> items(response.getOrThrow(), key = { it.id }) { row(it) }
        }
    }
}

@Composable
private fun SoundRow(title: String, id: String, preview: PreviewState, play: () -> Unit,
    badge: String? = null, action: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = play) {
                when (preview) {
                    PreviewState.Loading(id) -> Spinner()
                    PreviewState.Playing(id) -> Icon(Icons.Default.Stop, "Остановить " + title)
                    else -> Icon(Icons.Default.PlayArrow, "Слушать " + title)
                }
            }
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (badge != null) Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(badge, Modifier.padding(horizontal = 5.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
            action()
        }
    }
}

@Composable
private fun Spinner() {
    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
}
