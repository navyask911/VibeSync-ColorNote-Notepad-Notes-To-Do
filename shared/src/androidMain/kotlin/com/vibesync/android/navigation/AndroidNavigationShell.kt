package com.vibesync.android.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vibesync.shared.ApplyVibeSyncTheme
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StickyNotePalette
import com.vibesync.shared.StringCatalog
import com.vibesync.shared.ThemeCatalog
import com.vibesync.shared.VibeTheme
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.Note
import com.vibesync.shared.data.NoteStatus
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.SqlDatabase
import com.vibesync.shared.navigation.ShellDestination
import com.vibesync.shared.navigation.ShellNavigationState
import com.vibesync.shared.navigation.ShellRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

private val navigationStateSaver = listSaver<ShellNavigationState, String>(
    save = { it.toSavedEntries() },
    restore = { ShellNavigationState.fromSavedEntries(it) }
)

/** Android app entry: opens the existing encrypted database off the main thread. */
@Composable
fun VibeSyncNavigationApp(startRoute: String? = null) {
    val appContext = LocalContext.current.applicationContext
    var selectedTheme by rememberSaveable { mutableStateOf(VibeTheme.PRIVACY_CLARITY) }
    var selectedLanguage by rememberSaveable {
        mutableStateOf(LanguageCatalog.DEFAULT_LANGUAGE_TAG)
    }

    val databaseState by produceState<LocalDatabaseState>(
        initialValue = LocalDatabaseState.Loading,
        key1 = appContext
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val database = AndroidEncryptedDatabase.open(appContext)
                OpenedLocalDatabase(
                    database = database,
                    repository = NotesRepository(database) { System.currentTimeMillis() }
                )
            }.fold(
                onSuccess = { LocalDatabaseState.Ready(it) },
                onFailure = { LocalDatabaseState.Failed }
            )
        }
    }

    DisposableEffect(databaseState) {
        val database = (databaseState as? LocalDatabaseState.Ready)?.value?.database
        onDispose { database?.close() }
    }

    VibeSyncNavigationShell(
        repository = (databaseState as? LocalDatabaseState.Ready)?.value?.repository,
        initialRoute = startRoute,
        selectedTheme = selectedTheme,
        onThemeSelected = { selectedTheme = it },
        selectedLanguage = selectedLanguage,
        onLanguageSelected = { selectedLanguage = it },
        databaseLoading = databaseState == LocalDatabaseState.Loading,
        databaseFailed = databaseState == LocalDatabaseState.Failed
    )
}

private sealed interface LocalDatabaseState {
    data object Loading : LocalDatabaseState
    data class Ready(val value: OpenedLocalDatabase) : LocalDatabaseState
    data object Failed : LocalDatabaseState
}

private data class OpenedLocalDatabase(
    val database: SqlDatabase,
    val repository: NotesRepository
)

/** Public so Android instrumentation can exercise the real shell with an isolated repository. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VibeSyncNavigationShell(
    repository: NotesRepository?,
    initialRoute: String? = null,
    selectedTheme: VibeTheme,
    onThemeSelected: (VibeTheme) -> Unit,
    selectedLanguage: String,
    onLanguageSelected: (String) -> Unit,
    databaseLoading: Boolean = false,
    databaseFailed: Boolean = false
) {
    var navigation by rememberSaveable(stateSaver = navigationStateSaver) {
        mutableStateOf(ShellNavigationState.fromDeepLink(initialRoute))
    }
    LaunchedEffect(initialRoute) {
        if (!initialRoute.isNullOrBlank()) {
            navigation = ShellNavigationState.fromDeepLink(initialRoute)
        }
    }
    BackHandler(enabled = navigation.canGoBack) {
        navigation = navigation.back()
    }

    val stateHolder = rememberSaveableStateHolder()
    val currentDestination = navigation.current.destination

    ApplyVibeSyncTheme(theme = selectedTheme) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val useNavigationRail = maxWidth >= 600.dp
                Scaffold(
                    modifier = Modifier.fillMaxSize().testTag("navigation-shell"),
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        if (!useNavigationRail) {
                            NavigationBar {
                                ShellDestination.entries.forEach { destination ->
                                    NavigationBarItem(
                                        selected = currentDestination == destination,
                                        onClick = { navigation = navigation.selectTab(destination) },
                                        modifier = Modifier.testTag("nav-tab-${destination.routeSegment}"),
                                        icon = { Text(destination.glyph) },
                                        label = {
                                            Text(
                                                StringCatalog.text(destination.titleKey, selectedLanguage),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                ) { contentPadding ->
                    Row(Modifier.fillMaxSize().padding(contentPadding)) {
                        if (useNavigationRail) {
                            NavigationRail {
                                ShellDestination.entries.forEach { destination ->
                                    NavigationRailItem(
                                        selected = currentDestination == destination,
                                        onClick = { navigation = navigation.selectTab(destination) },
                                        modifier = Modifier.testTag("nav-tab-${destination.routeSegment}"),
                                        icon = { Text(destination.glyph) },
                                        label = {
                                            Text(StringCatalog.text(destination.titleKey, selectedLanguage))
                                        },
                                        alwaysShowLabel = true
                                    )
                                }
                            }
                        }
                        Column(Modifier.fillMaxSize().weight(1f)) {
                            TopAppBar(
                                title = {
                                    Column {
                                        Text(StringCatalog.text(currentDestination.titleKey, selectedLanguage))
                                        Text(
                                            ThemeCatalog.tokensFor(selectedTheme).displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            )
                            Box(Modifier.fillMaxWidth().weight(1f)) {
                                val stateKey = navigation.current.noteId?.let { "note:$it" }
                                    ?: currentDestination.routeSegment
                                stateHolder.SaveableStateProvider(stateKey) {
                                    ShellDestinationContent(
                                        route = navigation.current,
                                        repository = repository,
                                        selectedTheme = selectedTheme,
                                        onThemeSelected = onThemeSelected,
                                        selectedLanguage = selectedLanguage,
                                        onLanguageSelected = onLanguageSelected,
                                        databaseLoading = databaseLoading,
                                        databaseFailed = databaseFailed,
                                        onOpenNote = { id -> navigation = navigation.openNote(id) },
                                        onBackFromNote = { navigation = navigation.back() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShellDestinationContent(
    route: ShellRoute,
    repository: NotesRepository?,
    selectedTheme: VibeTheme,
    onThemeSelected: (VibeTheme) -> Unit,
    selectedLanguage: String,
    onLanguageSelected: (String) -> Unit,
    databaseLoading: Boolean,
    databaseFailed: Boolean,
    onOpenNote: (String) -> Unit,
    onBackFromNote: () -> Unit
) {
    val screenModifier = Modifier.fillMaxSize().testTag(
        "shell-screen-${route.destination.routeSegment}"
    )
    if (route.noteId != null) {
        NoteEditorScreen(
            repository = repository,
            noteId = route.noteId,
            selectedLanguage = selectedLanguage,
            onBack = onBackFromNote
        )
        return
    }

    when (route.destination) {
        ShellDestination.NOTES_FEED -> NotesFeedScreen(
            modifier = screenModifier,
            repository = repository,
            databaseLoading = databaseLoading,
            databaseFailed = databaseFailed,
            selectedLanguage = selectedLanguage,
            onOpenNote = onOpenNote
        )
        ShellDestination.SETTINGS -> SettingsScreen(
            modifier = screenModifier,
            selectedTheme = selectedTheme,
            onThemeSelected = onThemeSelected,
            selectedLanguage = selectedLanguage,
            onLanguageSelected = onLanguageSelected
        )
        ShellDestination.CALENDAR,
        ShellDestination.ARCHIVE,
        ShellDestination.TRASH_BIN,
        ShellDestination.BACKUP_VAULT -> PlaceholderScreen(
            modifier = screenModifier,
            message = StringCatalog.text("navigation.placeholder", selectedLanguage)
        )
    }
}

@Composable
private fun NotesFeedScreen(
    modifier: Modifier,
    repository: NotesRepository?,
    databaseLoading: Boolean,
    databaseFailed: Boolean,
    selectedLanguage: String,
    onOpenNote: (String) -> Unit
) {
    var notes by remember(repository) { mutableStateOf(emptyList<Note>()) }
    val creationScope = rememberCoroutineScope()
    LaunchedEffect(repository) {
        repository?.observeNotes(NoteStatus.ACTIVE)
            ?.flowOn(Dispatchers.IO)
            ?.collect { notes = it }
    }

    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                enabled = repository != null,
                onClick = {
                    val target = repository ?: return@Button
                    creationScope.launch {
                        val created = withContext(Dispatchers.IO) { target.createNote(type = NoteType.TEXT) }
                        onOpenNote(created.id)
                    }
                },
                modifier = Modifier.weight(1f).testTag("create-text-note")
            ) { Text(StringCatalog.text("editor.newText", selectedLanguage)) }
            OutlinedButton(
                enabled = repository != null,
                onClick = {
                    val target = repository ?: return@OutlinedButton
                    creationScope.launch {
                        val created = withContext(Dispatchers.IO) { target.createNote(type = NoteType.CHECKLIST) }
                        onOpenNote(created.id)
                    }
                },
                modifier = Modifier.weight(1f).testTag("create-checklist-note")
            ) { Text(StringCatalog.text("editor.newChecklist", selectedLanguage)) }
        }
        when {
            databaseLoading -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(StringCatalog.text("navigation.databaseLoading", selectedLanguage))
                }
            }
            databaseFailed -> Text(
                StringCatalog.text("navigation.databaseFailure", selectedLanguage),
                modifier = Modifier.padding(24.dp),
                color = MaterialTheme.colorScheme.error
            )
            repository == null || notes.isEmpty() -> EmptyNotesContent(selectedLanguage)
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("notes-feed-list"),
                state = rememberLazyListState(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(notes, key = { it.id }) { note ->
                    NoteFeedCard(note) { onOpenNote(note.id) }
                }
            }
        }
    }
}

@Composable
private fun EmptyNotesContent(language: String) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            StringCatalog.text("navigation.emptyNotes", language),
            style = MaterialTheme.typography.bodyLarge
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StickyNotePalette.colors.forEach { token ->
                Box(Modifier.size(18.dp).background(token.background, CircleShape))
            }
        }
    }
}

@Composable
private fun NoteFeedCard(note: Note, onClick: () -> Unit) {
    val token = StickyNotePalette.colors.firstOrNull {
        it.name.equals(note.colorId, ignoreCase = true)
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = token?.background ?: MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        ListItem(
            headlineContent = {
                Text(
                    if (note.isLocked) "Locked note" else note.title.ifBlank { "Untitled note" },
                    color = token?.foreground ?: MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            supportingContent = {
                Text(
                    if (note.type.name == "CHECKLIST") "Checklist" else "Text note",
                    color = token?.foreground ?: MaterialTheme.colorScheme.onSurface
                )
            },
            trailingContent = {
                if (note.isPinned) {
                    Text("Pinned", color = token?.foreground ?: MaterialTheme.colorScheme.onSurface)
                }
            },
            colors = ListItemDefaults.colors(
                containerColor = token?.background ?: MaterialTheme.colorScheme.surface
            )
        )
    }
}

@Composable
private fun PlaceholderScreen(modifier: Modifier, message: String) {
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier,
    selectedTheme: VibeTheme,
    onThemeSelected: (VibeTheme) -> Unit,
    selectedLanguage: String,
    onLanguageSelected: (String) -> Unit
) {
    var themeMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var languageMenuExpanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(StringCatalog.text("settings.appearance", selectedLanguage), style = MaterialTheme.typography.titleMedium)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(StringCatalog.text("settings.theme", selectedLanguage))
            TextButton(onClick = { themeMenuExpanded = true }) {
                Text(ThemeCatalog.tokensFor(selectedTheme).displayName)
            }
            DropdownMenu(themeMenuExpanded, onDismissRequest = { themeMenuExpanded = false }) {
                ThemeCatalog.themes.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.displayName) },
                        onClick = {
                            onThemeSelected(option.id)
                            themeMenuExpanded = false
                        }
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(StringCatalog.text("settings.language", selectedLanguage))
            TextButton(onClick = { languageMenuExpanded = true }) {
                Text(LanguageCatalog.find(selectedLanguage).englishName)
            }
            DropdownMenu(languageMenuExpanded, onDismissRequest = { languageMenuExpanded = false }) {
                LanguageCatalog.supported.forEach { language ->
                    DropdownMenuItem(
                        text = { Text(language.englishName) },
                        onClick = {
                            onLanguageSelected(language.tag)
                            languageMenuExpanded = false
                        }
                    )
                }
            }
            Text(
                StringCatalog.text("settings.languageHelp", selectedLanguage),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}
