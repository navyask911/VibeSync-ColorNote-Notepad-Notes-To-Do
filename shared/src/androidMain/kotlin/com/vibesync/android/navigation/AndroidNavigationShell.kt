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
import com.vibesync.shared.data.AndroidNotesContainer
import com.vibesync.shared.data.Note
import com.vibesync.shared.data.NoteStatus
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.SqlDatabase
import com.vibesync.shared.data.SqlValue
import com.vibesync.shared.security.AndroidVaultManager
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
fun VibeSyncNavigationApp(
    startRoute: String? = null,
    appLocked: Boolean = false,
    onAppUnlocked: () -> Unit = {}
) {
    val appContext = LocalContext.current.applicationContext
    var selectedTheme by rememberSaveable { mutableStateOf(VibeTheme.PRIVACY_CLARITY) }
    var selectedLanguage by rememberSaveable {
        mutableStateOf(LanguageCatalog.DEFAULT_LANGUAGE_TAG)
    }
    val vaultManager = remember(appContext) { AndroidVaultManager(appContext) }

    val databaseState by produceState<LocalDatabaseState>(
        initialValue = LocalDatabaseState.Loading,
        key1 = appContext
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                AndroidNotesContainer.get(appContext) {
                    AndroidWidgetRefresh.request(appContext)
                }
            }.fold(
                onSuccess = { LocalDatabaseState.Ready(it) },
                onFailure = { LocalDatabaseState.Failed }
            )
        }
    }

    LaunchedEffect(databaseState, vaultManager) {
        val ready = databaseState as? LocalDatabaseState.Ready
        if (ready != null) {
            withContext(Dispatchers.IO) {
                rescheduleAllLocalReminders(appContext)
                vaultManager.migrateLegacyLockedNotes(ready.value.database, ready.value.repository)
                vaultManager.cleanupDeletedNoteKeys(ready.value.repository)
            }
        }
    }

    VibeSyncNavigationShell(
        repository = (databaseState as? LocalDatabaseState.Ready)?.value?.repository,
        initialRoute = startRoute,
        selectedTheme = selectedTheme,
        onThemeSelected = { selectedTheme = it },
        selectedLanguage = selectedLanguage,
        onLanguageSelected = { selectedLanguage = it },
        databaseLoading = databaseState == LocalDatabaseState.Loading,
        databaseFailed = databaseState == LocalDatabaseState.Failed,
        vaultDatabase = (databaseState as? LocalDatabaseState.Ready)?.value?.database,
        vaultManager = vaultManager,
        appLocked = appLocked,
        onAppUnlocked = onAppUnlocked
    )
}

private sealed interface LocalDatabaseState {
    data object Loading : LocalDatabaseState
    data class Ready(val value: AndroidNotesContainer.Store) : LocalDatabaseState
    data object Failed : LocalDatabaseState
}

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
    databaseFailed: Boolean = false,
    vaultDatabase: SqlDatabase? = null,
    vaultManager: AndroidVaultManager? = null,
    appLocked: Boolean = false,
    onAppUnlocked: () -> Unit = {}
) {
    val context = LocalContext.current
    val activeVaultManager = vaultManager ?: remember(context) { AndroidVaultManager(context) }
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
                Box(Modifier.fillMaxSize()) {
                    if (appLocked) {
                        VaultLockScreen(
                            manager = activeVaultManager,
                            database = null,
                            onAuthenticated = onAppUnlocked,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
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
                                        vaultDatabase = vaultDatabase,
                                        vaultManager = activeVaultManager,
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
    }
}

@Composable
private fun ShellDestinationContent(
    route: ShellRoute,
    repository: NotesRepository?,
    vaultDatabase: SqlDatabase?,
    vaultManager: AndroidVaultManager,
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
        GuardedNoteEditor(
            repository = repository,
            database = vaultDatabase,
            manager = vaultManager,
            noteId = route.noteId,
            selectedLanguage = selectedLanguage,
            onBack = onBackFromNote,
            onOpenNote = onOpenNote
        )
        return
    }

    when (route.destination) {
        ShellDestination.NOTES_FEED,
        ShellDestination.ARCHIVE,
        ShellDestination.TRASH_BIN -> NotesFeedScreen(
            modifier = screenModifier,
            repository = repository,
            status = when (route.destination) {
                ShellDestination.ARCHIVE -> NoteStatus.ARCHIVED
                ShellDestination.TRASH_BIN -> NoteStatus.TRASH
                else -> NoteStatus.ACTIVE
            },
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
            onLanguageSelected = onLanguageSelected,
            vaultManager = vaultManager
        )
        ShellDestination.CALENDAR -> ReminderCalendarScreen(
            modifier = screenModifier,
            repository = repository,
            onOpenNote = onOpenNote
        )
        ShellDestination.BACKUP_VAULT -> BackupToolsScreen(
            repository = repository,
            database = vaultDatabase,
            vaultManager = vaultManager,
            modifier = screenModifier
        )
    }
}

@Composable
private fun NotesFeedScreen(
    modifier: Modifier,
    repository: NotesRepository?,
    status: NoteStatus,
    databaseLoading: Boolean,
    databaseFailed: Boolean,
    selectedLanguage: String,
    onOpenNote: (String) -> Unit
) {
    NotesFeedContent(
        modifier = modifier,
        repository = repository,
        status = status,
        databaseLoading = databaseLoading,
        databaseFailed = databaseFailed,
        selectedLanguage = selectedLanguage,
        onOpenNote = onOpenNote
    )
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
    onLanguageSelected: (String) -> Unit,
    vaultManager: AndroidVaultManager
) {
    var showBiometricSetup by remember { mutableStateOf(false) }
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
        VaultSettingsSection(vaultManager, onEnableBiometrics = { showBiometricSetup = true })
    }
    if (showBiometricSetup) {
        VaultBiometricSetupDialog(
            manager = vaultManager,
            onDismiss = { showBiometricSetup = false },
            onConfigured = { showBiometricSetup = false }
        )
    }
}


private sealed interface GuardedEditorState {
    data object Loading : GuardedEditorState
    data object Missing : GuardedEditorState
    data object Locked : GuardedEditorState
    data object Unlocked : GuardedEditorState
    data object Failed : GuardedEditorState
}

@Composable
private fun GuardedNoteEditor(
    repository: NotesRepository?,
    database: SqlDatabase?,
    manager: AndroidVaultManager,
    noteId: String,
    selectedLanguage: String,
    onBack: () -> Unit,
    onOpenNote: (String) -> Unit
) {
    // In the production shell, read only the is_locked metadata column before authentication.
    // Do not load Note.body/title/checklist content from the repository while a note is locked.
    val state by produceState<GuardedEditorState>(
        GuardedEditorState.Loading,
        repository,
        database,
        noteId
    ) {
        value = if (repository == null) {
            GuardedEditorState.Missing
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    if (database != null) {
                        val row = database.query(
                            "SELECT is_locked FROM notes WHERE id = ?",
                            listOf(SqlValue.Text(noteId))
                        ).firstOrNull()
                        when {
                            row == null -> GuardedEditorState.Missing
                            row.bool("is_locked") -> GuardedEditorState.Locked
                            else -> GuardedEditorState.Unlocked
                        }
                    } else {
                        // Compatibility for shell-only previews that don't provide the app DB handle.
                        val note = repository.getNote(noteId)
                        when {
                            note == null -> GuardedEditorState.Missing
                            note.isLocked -> GuardedEditorState.Locked
                            else -> GuardedEditorState.Unlocked
                        }
                    }
                }.getOrElse { GuardedEditorState.Failed }
            }
        }
    }
    var authenticated by remember(noteId) { mutableStateOf(false) }
    when (state) {
        GuardedEditorState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Checking note lock…")
        }
        GuardedEditorState.Missing -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(StringCatalog.text("editor.noteMissing", selectedLanguage))
        }
        GuardedEditorState.Failed -> Box(
            Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "Unable to verify the local Vault state. Note content remains hidden; close and retry.",
                color = MaterialTheme.colorScheme.error
            )
        }
        GuardedEditorState.Locked -> {
            if (!authenticated) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Locked Note • Tap to Unlock", style = MaterialTheme.typography.titleLarge)
                    Text("The note body and checklist content remain hidden until authentication succeeds.")
                }
                VaultUnlockDialog(
                    manager = manager,
                    database = database,
                    noteId = noteId,
                    onAuthenticated = { authenticated = true },
                    onDismiss = onBack
                )
            } else {
                NoteEditorScreen(
                    repository = repository,
                    noteId = noteId,
                    selectedLanguage = selectedLanguage,
                    onBack = onBack,
                    onOpenNote = onOpenNote
                )
            }
        }
        GuardedEditorState.Unlocked -> NoteEditorScreen(
            repository = repository,
            noteId = noteId,
            selectedLanguage = selectedLanguage,
            onBack = onBack,
            onOpenNote = onOpenNote
        )
    }
}
