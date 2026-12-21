package com.vibesync.android.navigation

import android.app.Activity
import android.content.ContextWrapper
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibesync.android.monetization.AndroidMonetizationRuntime
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StickyNotePalette
import com.vibesync.shared.StringCatalog
import com.vibesync.shared.ThemeCatalog
import com.vibesync.shared.VibeTheme
import com.vibesync.shared.VibeSyncTypography
import com.vibesync.shared.resolveVibeSyncAndroidFontFamily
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


/** Shared 48dp touch targets and single-line labels for Android Material controls. */
internal val VibeFilledButtonContentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
internal val VibeTextButtonContentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
internal fun Modifier.vibeButtonTarget(): Modifier = heightIn(min = 48.dp)
internal fun Modifier.vibeIconButtonTarget(): Modifier = size(48.dp)

private fun ShellDestination.androidDrawerGlyph(): String = when (this) {
    ShellDestination.NOTES_FEED -> "notes"
    ShellDestination.CALENDAR -> "calendar"
    ShellDestination.ARCHIVE -> "archive"
    ShellDestination.TRASH_BIN -> "trash"
    ShellDestination.BACKUP_VAULT -> "backup"
    ShellDestination.SETTINGS -> "settings"
    ShellDestination.ABOUT_US -> "about"
}

private fun ShellDestination.androidDrawerLabel(languageTag: String): String =
    StringCatalog.text(titleKey, languageTag)

@Composable
internal fun VibeButtonLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}

/** Locally drawn outlined icons keep the Android shell crisp without an icon-pack dependency. */
@Composable
internal fun VibeIconGlyph(glyph: String, modifier: Modifier = Modifier) {
    val ink = LocalContentColor.current
    Canvas(modifier.size(24.dp)) {
        val unit = size.minDimension / 24f
        val strokeWidth = 1.8f * unit
        val outline = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun point(x: Float, y: Float) = Offset(x * unit, y * unit)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(ink, point(x1, y1), point(x2, y2), strokeWidth, cap = StrokeCap.Round)
        }
        fun rounded(left: Float, top: Float, right: Float, bottom: Float, radius: Float = 2f) {
            drawRoundRect(
                color = ink,
                topLeft = point(left, top),
                size = androidx.compose.ui.geometry.Size((right - left) * unit, (bottom - top) * unit),
                cornerRadius = CornerRadius(radius * unit),
                style = outline
            )
        }
        fun polyline(vararg points: Pair<Float, Float>) {
            val path = Path()
            points.forEachIndexed { index, pair ->
                if (index == 0) path.moveTo(pair.first * unit, pair.second * unit)
                else path.lineTo(pair.first * unit, pair.second * unit)
            }
            drawPath(path, SolidColor(ink), style = outline)
        }
        when (glyph) {
            "notes", "▤" -> {
                rounded(4f, 3f, 20f, 21f, 3f)
                line(8f, 8f, 16f, 8f)
                line(8f, 12f, 16f, 12f)
                line(8f, 16f, 14f, 16f)
            }
            "calendar" -> {
                rounded(3f, 5f, 21f, 21f, 3f)
                line(3f, 10f, 21f, 10f)
                line(8f, 3f, 8f, 7f)
                line(16f, 3f, 16f, 7f)
                line(8f, 14f, 8.5f, 14f)
                line(12f, 14f, 12.5f, 14f)
                line(16f, 14f, 16.5f, 14f)
                line(8f, 18f, 8.5f, 18f)
                line(12f, 18f, 12.5f, 18f)
                line(16f, 18f, 16.5f, 18f)
            }
            "archive", "▣" -> {
                rounded(3f, 8f, 21f, 21f, 2f)
                rounded(3f, 4f, 21f, 9f, 2f)
                line(9f, 13f, 15f, 13f)
                line(12f, 11f, 12f, 17f)
                line(9.5f, 14.5f, 12f, 17f)
                line(14.5f, 14.5f, 12f, 17f)
            }
            "trash", "⌫" -> {
                rounded(5f, 7f, 19f, 21f, 2f)
                line(4f, 5f, 20f, 5f)
                line(9f, 3f, 15f, 3f)
                line(9f, 10f, 9f, 18f)
                line(15f, 10f, 15f, 18f)
            }
            "color", "palette" -> {
                drawCircle(ink, 8.5f * unit, point(11f, 12f), style = outline)
                drawCircle(ink, 1.15f * unit, point(8f, 8f), style = outline)
                drawCircle(ink, 1.15f * unit, point(13f, 7.5f), style = outline)
                drawCircle(ink, 1.15f * unit, point(16f, 12f), style = outline)
                line(8f, 17f, 13f, 17f)
            }
            "reminder", "bell" -> {
                val bell = Path().apply {
                    moveTo(6f * unit, 17f * unit)
                    lineTo(7.5f * unit, 15f * unit)
                    lineTo(7.5f * unit, 10f * unit)
                    cubicTo(7.5f * unit, 4f * unit, 16.5f * unit, 4f * unit, 16.5f * unit, 10f * unit)
                    lineTo(16.5f * unit, 15f * unit)
                    lineTo(18f * unit, 17f * unit)
                    close()
                }
                drawPath(bell, SolidColor(ink), style = outline)
                line(9f, 17f, 15f, 17f)
                drawCircle(ink, 1.2f * unit, point(12f, 20f), style = outline)
            }
            "pin" -> {
                rounded(7f, 3f, 17f, 13f, 2f)
                line(9f, 5f, 15f, 11f)
                line(12f, 13f, 8f, 20f)
                line(15f, 13f, 19f, 17f)
            }
            "duplicate" -> {
                rounded(7f, 6f, 19f, 21f, 2f)
                rounded(4f, 3f, 16f, 18f, 2f)
                line(8f, 8f, 12f, 8f)
                line(8f, 12f, 12f, 12f)
            }
            "send" -> {
                polyline(3f to 11f, 21f to 3f, 15f to 21f, 11f to 13f, 3f to 11f)
                line(11f, 13f, 21f, 3f)
            }
            "lock" -> {
                rounded(4f, 10f, 20f, 21f, 2f)
                val shackle = Path().apply {
                    moveTo(8f * unit, 10f * unit)
                    lineTo(8f * unit, 8f * unit)
                    cubicTo(8f * unit, 2f * unit, 16f * unit, 2f * unit, 16f * unit, 8f * unit)
                    lineTo(16f * unit, 10f * unit)
                }
                drawPath(shackle, SolidColor(ink), style = outline)
                drawCircle(ink, 1f * unit, point(12f, 15f))
                line(12f, 16f, 12f, 18f)
            }
            "unlock" -> {
                rounded(4f, 10f, 20f, 21f, 2f)
                val shackle = Path().apply {
                    moveTo(8f * unit, 10f * unit)
                    lineTo(8f * unit, 8f * unit)
                    cubicTo(8f * unit, 2f * unit, 15f * unit, 2f * unit, 17f * unit, 6f * unit)
                }
                drawPath(shackle, SolidColor(ink), style = outline)
                drawCircle(ink, 1f * unit, point(12f, 15f))
                line(12f, 16f, 12f, 18f)
            }
            "backup", "☁" -> {
                val cloud = Path().apply {
                    moveTo(5f * unit, 18f * unit)
                    cubicTo(2f * unit, 18f * unit, 2f * unit, 13f * unit, 6f * unit, 12f * unit)
                    cubicTo(6f * unit, 7f * unit, 12f * unit, 5f * unit, 15f * unit, 9f * unit)
                    cubicTo(20f * unit, 8f * unit, 22f * unit, 12f * unit, 20f * unit, 16f * unit)
                    lineTo(19f * unit, 18f * unit)
                    close()
                }
                drawPath(cloud, SolidColor(ink), style = outline)
                line(12f, 11f, 12f, 19f)
                line(9f, 16f, 12f, 19f)
                line(15f, 16f, 12f, 19f)
            }
            "language", "globe" -> {
                drawCircle(ink, 9f * unit, point(12f, 12f), style = outline)
                line(3f, 12f, 21f, 12f)
                val meridian = Path().apply {
                    moveTo(12f * unit, 3f * unit)
                    cubicTo(6f * unit, 7f * unit, 6f * unit, 17f * unit, 12f * unit, 21f * unit)
                    cubicTo(18f * unit, 17f * unit, 18f * unit, 7f * unit, 12f * unit, 3f * unit)
                }
                drawPath(meridian, SolidColor(ink), style = outline)
            }
            "settings", "⚙" -> {
                drawCircle(ink, 7.2f * unit, point(12f, 12f), style = outline)
                drawCircle(ink, 2.2f * unit, point(12f, 12f), style = outline)
                line(12f, 2f, 12f, 4f)
                line(12f, 20f, 12f, 22f)
                line(2f, 12f, 4f, 12f)
                line(20f, 12f, 22f, 12f)
                line(5f, 5f, 6.5f, 6.5f)
                line(17.5f, 17.5f, 19f, 19f)
                line(5f, 19f, 6.5f, 17.5f)
                line(17.5f, 6.5f, 19f, 5f)
            }
            "about", "ⓘ" -> {
                drawCircle(ink, 9f * unit, point(12f, 12f), style = outline)
                drawCircle(ink, 1f * unit, point(12f, 7.5f))
                line(12f, 11f, 12f, 17f)
            }
            "menu", "☰" -> {
                line(4f, 6f, 20f, 6f)
                line(4f, 12f, 20f, 12f)
                line(4f, 18f, 20f, 18f)
            }
            "search", "⌕" -> {
                drawCircle(ink, 6.4f * unit, point(10f, 10f), style = outline)
                line(14.7f, 14.7f, 20f, 20f)
            }
            "grid", "▦" -> {
                rounded(3f, 3f, 10.5f, 10.5f, 1.5f)
                rounded(13.5f, 3f, 21f, 10.5f, 1.5f)
                rounded(3f, 13.5f, 10.5f, 21f, 1.5f)
                rounded(13.5f, 13.5f, 21f, 21f, 1.5f)
            }
            "more", "⋮" -> {
                drawCircle(ink, 1.5f * unit, point(12f, 5f))
                drawCircle(ink, 1.5f * unit, point(12f, 12f))
                drawCircle(ink, 1.5f * unit, point(12f, 19f))
            }
            "close", "×" -> {
                line(5f, 5f, 19f, 19f)
                line(19f, 5f, 5f, 19f)
            }
            "back", "‹" -> polyline(15f to 4f, 7f to 12f, 15f to 20f)
            "check", "☑", "✓" -> {
                rounded(3f, 3f, 21f, 21f, 3f)
                polyline(7f to 12f, 10.5f to 15.5f, 17.5f to 8.5f)
            }
            "undo", "↶" -> {
                val arc = Path().apply {
                    moveTo(7f * unit, 8f * unit)
                    cubicTo(9f * unit, 4f * unit, 17f * unit, 5f * unit, 18f * unit, 11f * unit)
                    cubicTo(19f * unit, 17f * unit, 14f * unit, 20f * unit, 9f * unit, 18f * unit)
                }
                drawPath(arc, SolidColor(ink), style = outline)
                polyline(4f to 8f, 7f to 5f, 7f to 10f)
            }
            "redo", "↷" -> {
                val arc = Path().apply {
                    moveTo(17f * unit, 8f * unit)
                    cubicTo(15f * unit, 4f * unit, 7f * unit, 5f * unit, 6f * unit, 11f * unit)
                    cubicTo(5f * unit, 17f * unit, 10f * unit, 20f * unit, 15f * unit, 18f * unit)
                }
                drawPath(arc, SolidColor(ink), style = outline)
                polyline(20f to 8f, 17f to 5f, 17f to 10f)
            }
            "+", "plus" -> {
                line(12f, 4f, 12f, 20f)
                line(4f, 12f, 20f, 12f)
            }
            else -> drawCircle(ink, 8f * unit, point(12f, 12f), style = outline)
        }
    }
}

private fun isRightToLeftAndroidLocale(languageTag: String): Boolean =
    languageTag.substringBefore('-').lowercase() == "ar"

private fun currentAndroidApplicationLanguageTag(): String {
    val activeTag = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore(',')
        .takeIf { it.isNotBlank() } ?: LanguageCatalog.DEFAULT_ANDROID_APPLICATION_LOCALE_TAG
    return LanguageCatalog.findAndroidApplicationLocale(activeTag).tag
}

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
    val hostContext = LocalContext.current
    val activity = hostContext.findActivity()
    val appContext = hostContext.applicationContext
    val onboardingPreferences = remember(appContext) {
        appContext.getSharedPreferences("vibesync.onboarding", android.content.Context.MODE_PRIVATE)
    }
    var welcomeCompleted by rememberSaveable {
        mutableStateOf(onboardingPreferences.getBoolean("welcome_completed", false))
    }
    var welcomeImportRequested by rememberSaveable { mutableStateOf(false) }
    var welcomeImportStarted by rememberSaveable { mutableStateOf(false) }
    if (!welcomeCompleted && startRoute.isNullOrBlank() && !appLocked) {
        FirstLaunchWelcomeScreen(
            selectedLanguage = currentAndroidApplicationLanguageTag(),
            onContinue = {
                onboardingPreferences.edit().putBoolean("welcome_completed", true).apply()
                welcomeCompleted = true
            },
            onImportFromColorNote = {
                onboardingPreferences.edit().putBoolean("welcome_completed", true).apply()
                welcomeCompleted = true
                welcomeImportRequested = true
            }
        )
        return
    }
    val launchRoute = if (welcomeImportRequested) {
        ShellRoute(ShellDestination.BACKUP_VAULT).deepLink
    } else startRoute
    val monetization = remember(appContext) { AndroidMonetizationRuntime(appContext) }
    val monetizationPreferences = remember(appContext) {
        appContext.getSharedPreferences("vibesync.appearance", android.content.Context.MODE_PRIVATE)
    }
    var selectedTheme by rememberSaveable { mutableStateOf(VibeTheme.PRIVACY_CLARITY) }
    var selectedLanguage by remember { mutableStateOf(currentAndroidApplicationLanguageTag()) }
    LaunchedEffect(Unit) {
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags().isBlank()) {
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(LanguageCatalog.DEFAULT_ANDROID_APPLICATION_LOCALE_TAG)
            )
        }
    }
    var customHexColor by rememberSaveable { mutableStateOf(monetizationPreferences.getString("custom_hex_color", "") ?: "") }
    var savedCustomHexThemes by rememberSaveable { mutableStateOf(monetizationPreferences.getString("custom_hex_themes", "") ?: "") }
    var fontScale by rememberSaveable { mutableStateOf(monetizationPreferences.getFloat("font_scale", 1f)) }
    var fontFamilyChoice by rememberSaveable { mutableStateOf(monetizationPreferences.getString("font_family", "serif") ?: "serif") }
    var noteTextSizeSp by rememberSaveable { mutableStateOf(AndroidNoteTextSizePreferences.read(monetizationPreferences)) }
    var adsReady by remember { mutableStateOf(false) }
    var consentResolved by remember { mutableStateOf(false) }
    val vaultManager = remember(appContext) { AndroidVaultManager(appContext) }

    LaunchedEffect(monetization, activity) {
        adsReady = false
        consentResolved = false
        if (activity != null) {
            adsReady = monetization.prepareFreeAds(activity)
            consentResolved = true
        }
    }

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

    LaunchedEffect(databaseState) {
        val ready = databaseState as? LocalDatabaseState.Ready
        if (ready != null) withContext(Dispatchers.IO) {
            AndroidRevisionRetention.pruneAll(ready.value.database, nowMillis = System.currentTimeMillis())
            ready.value.repository.notifyExternalDatabaseMutation()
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
        initialRoute = launchRoute,
        startColorNoteImport = welcomeImportRequested && !welcomeImportStarted,
        onWelcomeImportStarted = { welcomeImportStarted = true },
        selectedTheme = selectedTheme,
        onThemeSelected = { selectedTheme = it },
        selectedLanguage = selectedLanguage,
        onLanguageSelected = { selectedLanguage = it },
        databaseLoading = databaseState == LocalDatabaseState.Loading,
        databaseFailed = databaseState == LocalDatabaseState.Failed,
        vaultDatabase = (databaseState as? LocalDatabaseState.Ready)?.value?.database,
        vaultManager = vaultManager,
        appLocked = appLocked,
        onAppUnlocked = onAppUnlocked,
        isPremium = false,
        adsReady = adsReady,
        customHexColor = customHexColor,
        onCustomHexColorChange = {
            customHexColor = it
            monetizationPreferences.edit().putString("custom_hex_color", it).apply()
        },
        savedCustomHexThemes = savedCustomHexThemes,
        onSaveCustomHexTheme = {
            val colors = savedCustomHexThemes.split("|").filter { it.matches(Regex("^#[0-9A-Fa-f]{6}$")) }
            val next = (colors + customHexColor.uppercase()).distinct().joinToString("|")
            savedCustomHexThemes = next
            monetizationPreferences.edit().putString("custom_hex_themes", next).apply()
        },
        onSelectCustomHexTheme = {
            customHexColor = it
            monetizationPreferences.edit().putString("custom_hex_color", it).apply()
        },
        fontScale = fontScale,
        onFontScaleChange = {
            fontScale = it
            monetizationPreferences.edit().putFloat("font_scale", it).apply()
        },
        fontFamilyChoice = fontFamilyChoice,
        onFontFamilyChoice = {
            fontFamilyChoice = it
            monetizationPreferences.edit().putString("font_family", it).apply()
        },
        noteTextSizeSp = noteTextSizeSp,
        onNoteTextSizeSpChange = { noteTextSizeSp = AndroidNoteTextSizePreferences.write(monetizationPreferences, it) },
        privacyOptionsRequired = consentResolved && monetization.privacyOptionsRequired(),
        onPrivacyOptions = {
            activity?.let { host -> monetization.showPrivacyOptions(host) {} }
        }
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
    onAppUnlocked: () -> Unit = {},
    isPremium: Boolean = false,
    adsReady: Boolean = false,
    feedBannerContent: @Composable () -> Unit = {
        com.vibesync.android.monetization.AdMobFeedBanner(
            modifier = Modifier.fillMaxWidth().height(50.dp)
                .testTag("feed-ad-banner")
        )
    },
    customHexColor: String = "",
    onCustomHexColorChange: (String) -> Unit = {},
    savedCustomHexThemes: String = "",
    onSaveCustomHexTheme: () -> Unit = {},
    onSelectCustomHexTheme: (String) -> Unit = {},
    fontScale: Float = 1f,
    onFontScaleChange: (Float) -> Unit = {},
    fontFamilyChoice: String = "serif",
    onFontFamilyChoice: (String) -> Unit = {},
    noteTextSizeSp: Float = AndroidNoteTextSizePreferences.DEFAULT_SP,
    onNoteTextSizeSpChange: (Float) -> Unit = {},
    privacyOptionsRequired: Boolean = false,
    onPrivacyOptions: () -> Unit = {},
    startColorNoteImport: Boolean = false,
    onWelcomeImportStarted: () -> Unit = {}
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
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    var languagePickerVisible by rememberSaveable { mutableStateOf(false) }
    val currentDestination = navigation.current.destination
    val openLanguagePicker = { languagePickerVisible = true }
    val selectApplicationLanguage: (String) -> Unit = { languageTag ->
        val selectedTag = LanguageCatalog.findAndroidApplicationLocale(languageTag).tag
        onLanguageSelected(selectedTag)
        languagePickerVisible = false
        // Keep the requested legacy picker code while using Android's canonical BCP-47 tag.
        val platformTag = if (selectedTag.equals("iw-IL", ignoreCase = true)) "he-IL" else selectedTag
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(platformTag))
    }

    val customPrimary = remember(customHexColor) {
        if (!customHexColor.matches(Regex("^#[0-9A-Fa-f]{6}$"))) null
        else runCatching {
            androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(customHexColor))
        }.getOrNull()
    }
    val themedScheme = remember(selectedTheme, customPrimary) {
        val base = ThemeCatalog.tokensFor(selectedTheme).colorScheme
        customPrimary?.let { base.copy(primary = it, secondary = it) } ?: base
    }
    val baseTypography = VibeSyncTypography
    val themedTypography = remember(fontScale, fontFamilyChoice, baseTypography) {
        val base = baseTypography
        val typographyControlsEnabled = true
        val scale = if (typographyControlsEnabled) fontScale.coerceIn(0.75f, 1.6f) else 1f
        val family = if (!typographyControlsEnabled) resolveVibeSyncAndroidFontFamily("serif")
            else resolveVibeSyncAndroidFontFamily(fontFamilyChoice)
        base.copy(
            displayLarge = base.displayLarge.copy(fontSize = base.displayLarge.fontSize * scale, fontFamily = family),
            displayMedium = base.displayMedium.copy(fontSize = base.displayMedium.fontSize * scale, fontFamily = family),
            displaySmall = base.displaySmall.copy(fontSize = base.displaySmall.fontSize * scale, fontFamily = family),
            headlineLarge = base.headlineLarge.copy(fontSize = base.headlineLarge.fontSize * scale, fontFamily = family),
            headlineMedium = base.headlineMedium.copy(fontSize = base.headlineMedium.fontSize * scale, fontFamily = family),
            headlineSmall = base.headlineSmall.copy(fontSize = base.headlineSmall.fontSize * scale, fontFamily = family),
            titleLarge = base.titleLarge.copy(fontSize = base.titleLarge.fontSize * scale, fontFamily = family, letterSpacing = (-0.2).sp),
            titleMedium = base.titleMedium.copy(fontSize = base.titleMedium.fontSize * scale, fontFamily = family, letterSpacing = (-0.1).sp),
            titleSmall = base.titleSmall.copy(fontSize = base.titleSmall.fontSize * scale, fontFamily = family, letterSpacing = (-0.1).sp),
            bodyLarge = base.bodyLarge.copy(fontSize = base.bodyLarge.fontSize * scale, fontFamily = family, letterSpacing = 0.08.sp),
            bodyMedium = base.bodyMedium.copy(fontSize = base.bodyMedium.fontSize * scale, fontFamily = family, letterSpacing = 0.08.sp),
            bodySmall = base.bodySmall.copy(fontSize = base.bodySmall.fontSize * scale, fontFamily = family, letterSpacing = 0.06.sp),
            labelLarge = base.labelLarge.copy(fontSize = base.labelLarge.fontSize * scale, fontFamily = family, letterSpacing = 0.12.sp),
            labelMedium = base.labelMedium.copy(fontSize = base.labelMedium.fontSize * scale, fontFamily = family, letterSpacing = 0.12.sp),
            labelSmall = base.labelSmall.copy(fontSize = base.labelSmall.fontSize * scale, fontFamily = family, letterSpacing = 0.1.sp)
        )
    }
    CompositionLocalProvider(
        LocalLayoutDirection provides if (isRightToLeftAndroidLocale(selectedLanguage)) {
            LayoutDirection.Rtl
        } else {
            LayoutDirection.Ltr
        }
    ) {
    MaterialTheme(colorScheme = themedScheme, typography = themedTypography) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(Modifier.fillMaxSize()) {
                if (appLocked) {
                    VaultLockScreen(
                        manager = activeVaultManager,
                        database = null,
                        onAuthenticated = onAppUnlocked,
                        selectedLanguage = currentAndroidApplicationLanguageTag(),
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        drawerContent = {
                            ModalDrawerSheet(
                                drawerContainerColor = androidx.compose.ui.graphics.Color(0xFFF9FAFC)
                            ) {
                                Column(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                "VibeSync Notes",
                                                style = MaterialTheme.typography.titleLarge.copy(
                                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                                ),
                                                color = androidx.compose.ui.graphics.Color(0xFF1E2B38),
                                                modifier = Modifier.testTag("drawer-header-title")
                                            )
                                            Text(
                                                "Notes & To-Do",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = androidx.compose.ui.graphics.Color(0xFF697887),
                                                modifier = Modifier.testTag("drawer-header-subtitle")
                                            )
                                        }
                                        IconButton(
                                            onClick = { drawerScope.launch { drawerState.close() } },
                                            modifier = Modifier.testTag("drawer-close").vibeIconButtonTarget()
                                        ) { VibeIconGlyph("close") }
                                    }
                                    ShellDestination.entries.filter { it != ShellDestination.ABOUT_US }.forEach { destination ->
                                        if (destination == ShellDestination.BACKUP_VAULT) {
                                            HorizontalDivider(
                                                color = androidx.compose.ui.graphics.Color(0xFFE3E8EE),
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("drawer-backup-divider")
                                            )
                                        }
                                        NavigationDrawerItem(
                                            label = { VibeButtonLabel(destination.androidDrawerLabel(selectedLanguage)) },
                                            selected = currentDestination == destination,
                                            icon = { VibeIconGlyph(destination.androidDrawerGlyph()) },
                                            onClick = {
                                                navigation = navigation.selectTab(destination)
                                                drawerScope.launch { drawerState.close() }
                                            },
                                            colors = androidx.compose.material3.NavigationDrawerItemDefaults.colors(
                                                selectedContainerColor = androidx.compose.ui.graphics.Color(0xFF263F5B),
                                                unselectedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                                                selectedIconColor = androidx.compose.ui.graphics.Color.White,
                                                unselectedIconColor = androidx.compose.ui.graphics.Color(0xFF465565),
                                                selectedTextColor = androidx.compose.ui.graphics.Color.White,
                                                unselectedTextColor = androidx.compose.ui.graphics.Color(0xFF26313C)
                                            ),
                                            modifier = (Modifier.padding(horizontal = 12.dp)
                                                .testTag("drawer-destination-${destination.routeSegment}")).vibeButtonTarget()
                                        )
                                    }
                                }
                            }
                        }
                    ) {
                        Scaffold(
                            modifier = Modifier.fillMaxSize().testTag("navigation-shell"),
                            containerColor = MaterialTheme.colorScheme.background
                        ) { contentPadding ->
                            Column(Modifier.fillMaxSize().padding(contentPadding)) {
                                val homeFeed = currentDestination == ShellDestination.NOTES_FEED &&
                                    navigation.current.noteId == null
                                val editorRoute = navigation.current.noteId != null
                                if (!homeFeed && !editorRoute) {
                                    TopAppBar(
                                        navigationIcon = {
                                            IconButton(onClick = {
                                                navigation = if (navigation.canGoBack) navigation.back()
                                                    else navigation.selectTab(ShellDestination.NOTES_FEED)
                                            }, modifier = (Modifier.testTag("secondary-screen-back")).vibeIconButtonTarget()) { VibeIconGlyph("‹") }
                                        },
                                        title = {
                                            Text(
                                                StringCatalog.text(currentDestination.titleKey, selectedLanguage),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        actions = {
                                            IconButton(
                                                onClick = openLanguagePicker,
                                                modifier = Modifier.testTag("open-language-picker-secondary")
                                                    .semantics { contentDescription = StringCatalog.text("settings.language", selectedLanguage) }
                                                    .vibeIconButtonTarget()
                                            ) { VibeIconGlyph("language") }
                                        }
                                    )
                                }
                                Box(Modifier.fillMaxWidth().weight(1f)) {
                                    val stateKey = navigation.current.noteId?.let { "note:" + it }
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
                                            onOpenLanguagePicker = openLanguagePicker,
                                            databaseLoading = databaseLoading,
                                            databaseFailed = databaseFailed,
                                            onOpenNote = { id -> navigation = navigation.openNote(id) },
                                            onBackFromNote = {
                                                navigation = if (navigation.canGoBack) navigation.back()
                                                    else navigation.selectTab(ShellDestination.NOTES_FEED)
                                            },
                                            onOpenAbout = { navigation = navigation.navigate(ShellRoute(ShellDestination.ABOUT_US)) },
                                            onOpenDrawer = { drawerScope.launch { drawerState.open() } },
                                            isPremium = isPremium,
                                            adsReady = adsReady,
                                            feedBannerContent = feedBannerContent,
                                            customHexColor = customHexColor,
                                            onCustomHexColorChange = onCustomHexColorChange,
                                            savedCustomHexThemes = savedCustomHexThemes,
                                            onSaveCustomHexTheme = onSaveCustomHexTheme,
                                            onSelectCustomHexTheme = onSelectCustomHexTheme,
                                            fontScale = fontScale,
                                            onFontScaleChange = onFontScaleChange,
                                            fontFamilyChoice = fontFamilyChoice,
                                            onFontFamilyChoice = onFontFamilyChoice,
                                            noteTextSizeSp = noteTextSizeSp,
                                            onNoteTextSizeSpChange = onNoteTextSizeSpChange,
                                            privacyOptionsRequired = privacyOptionsRequired,
                                            onPrivacyOptions = onPrivacyOptions,
                                            startColorNoteImport = startColorNoteImport,
                                            onWelcomeImportStarted = onWelcomeImportStarted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (languagePickerVisible) {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { languagePickerVisible = false },
                        title = { Text(StringCatalog.text("settings.language", selectedLanguage)) },
                        text = {
                            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                                items(LanguageCatalog.androidApplicationLocales, key = { it.tag }) { language ->
                                    TextButton(
                                        onClick = { selectApplicationLanguage(language.tag) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                            .testTag("language-option-" + language.tag.lowercase().replace("-", "_")),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            VibeButtonLabel(language.englishName)
                                            if (language.tag.equals(selectedLanguage, ignoreCase = true)) {
                                                Spacer(Modifier.weight(1f))
                                                Text("✓", color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = { languagePickerVisible = false },
                                modifier = Modifier.testTag("language-picker-close").vibeButtonTarget(),
                                contentPadding = VibeTextButtonContentPadding
                            ) { VibeButtonLabel(StringCatalog.text("editor.cancel", selectedLanguage)) }
                        }
                    )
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
    onOpenLanguagePicker: () -> Unit,
    databaseLoading: Boolean,
    databaseFailed: Boolean,
    onOpenNote: (String) -> Unit,
    onBackFromNote: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDrawer: () -> Unit,
    isPremium: Boolean,
    adsReady: Boolean,
    feedBannerContent: @Composable () -> Unit,
    customHexColor: String,
    onCustomHexColorChange: (String) -> Unit,
    savedCustomHexThemes: String,
    onSaveCustomHexTheme: () -> Unit,
    onSelectCustomHexTheme: (String) -> Unit,
    fontScale: Float,
    onFontScaleChange: (Float) -> Unit,
    fontFamilyChoice: String,
    onFontFamilyChoice: (String) -> Unit,
    noteTextSizeSp: Float,
    onNoteTextSizeSpChange: (Float) -> Unit,
    privacyOptionsRequired: Boolean,
    onPrivacyOptions: () -> Unit,
    startColorNoteImport: Boolean,
    onWelcomeImportStarted: () -> Unit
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
            noteTextSizeSp = noteTextSizeSp,
            onNoteTextSizeSpChange = onNoteTextSizeSpChange,
            onBack = onBackFromNote,
            onOpenNote = onOpenNote,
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
            onOpenNote = onOpenNote,
            onOpenDrawer = onOpenDrawer,
            onOpenLanguagePicker = onOpenLanguagePicker,
            isPremium = isPremium,
            adsReady = adsReady && !isPremium && route.destination == ShellDestination.NOTES_FEED,
            feedBannerContent = feedBannerContent
        )
        ShellDestination.SETTINGS -> SettingsScreen(
            modifier = screenModifier,
            selectedTheme = selectedTheme,
            onThemeSelected = onThemeSelected,
            selectedLanguage = selectedLanguage,
            onOpenLanguagePicker = onOpenLanguagePicker,
            vaultManager = vaultManager,
            customHexColor = customHexColor,
            onCustomHexColorChange = onCustomHexColorChange,
            savedCustomHexThemes = savedCustomHexThemes,
            onSaveCustomHexTheme = onSaveCustomHexTheme,
            onSelectCustomHexTheme = onSelectCustomHexTheme,
            fontScale = fontScale,
            onFontScaleChange = onFontScaleChange,
            fontFamilyChoice = fontFamilyChoice,
            onFontFamilyChoice = onFontFamilyChoice,
            noteTextSizeSp = noteTextSizeSp,
            onNoteTextSizeSpChange = onNoteTextSizeSpChange,
            privacyOptionsRequired = privacyOptionsRequired,
            onPrivacyOptions = onPrivacyOptions,
            onOpenAbout = onOpenAbout
        )
        ShellDestination.ABOUT_US -> AboutScreen(
            modifier = screenModifier,
            selectedLanguage = selectedLanguage
        )
        ShellDestination.CALENDAR -> ReminderCalendarScreen(
            modifier = screenModifier,
            repository = repository,
            selectedLanguage = selectedLanguage,
            onOpenNote = onOpenNote
        )
        ShellDestination.BACKUP_VAULT -> BackupToolsScreen(
            repository = repository,
            selectedLanguage = selectedLanguage,
            database = vaultDatabase,
            vaultManager = vaultManager,
            startColorNoteImport = startColorNoteImport,
            onWelcomeImportStarted = onWelcomeImportStarted,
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
    onOpenNote: (String) -> Unit,
    onOpenDrawer: () -> Unit = {},
    onOpenLanguagePicker: () -> Unit,
    isPremium: Boolean = false,
    adsReady: Boolean = false,
    feedBannerContent: @Composable () -> Unit
) {
    NotesFeedContent(
        modifier = modifier,
        repository = repository,
        status = status,
        databaseLoading = databaseLoading,
        databaseFailed = databaseFailed,
        selectedLanguage = selectedLanguage,
        onOpenNote = onOpenNote,
        onOpenDrawer = onOpenDrawer,
        onOpenLanguagePicker = onOpenLanguagePicker,
        isPremium = isPremium,
        adsReady = adsReady,
        feedBannerContent = feedBannerContent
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
    onOpenLanguagePicker: () -> Unit,
    vaultManager: AndroidVaultManager,
    customHexColor: String,
    onCustomHexColorChange: (String) -> Unit,
    savedCustomHexThemes: String,
    onSaveCustomHexTheme: () -> Unit,
    onSelectCustomHexTheme: (String) -> Unit,
    fontScale: Float,
    onFontScaleChange: (Float) -> Unit,
    fontFamilyChoice: String,
    onFontFamilyChoice: (String) -> Unit,
    noteTextSizeSp: Float,
    onNoteTextSizeSpChange: (Float) -> Unit,
    privacyOptionsRequired: Boolean,
    onPrivacyOptions: () -> Unit,
    onOpenAbout: () -> Unit
) {
    var showBiometricSetup by remember { mutableStateOf(false) }
    var themeMenuExpanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(StringCatalog.text("settings.appearance", selectedLanguage), style = MaterialTheme.typography.titleMedium)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(StringCatalog.text("settings.theme", selectedLanguage))
            TextButton(
            modifier = Modifier.vibeButtonTarget().testTag("settings-theme-selector"),onClick = { themeMenuExpanded = true },
            contentPadding = VibeTextButtonContentPadding,
        ) {
                VibeButtonLabel(StringCatalog.text("theme.${selectedTheme.name.lowercase()}", selectedLanguage))
            }
            DropdownMenu(themeMenuExpanded, onDismissRequest = { themeMenuExpanded = false }) {
                ThemeCatalog.themes.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(StringCatalog.text("theme.${option.id.name.lowercase()}", selectedLanguage)) },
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    LanguageCatalog.findAndroidApplicationLocale(selectedLanguage).englishName,
                    modifier = Modifier.weight(1f).testTag("settings-language-current"),
                    style = MaterialTheme.typography.bodyLarge
                )
                IconButton(
                    onClick = onOpenLanguagePicker,
                    modifier = Modifier.testTag("settings-language-selector")
                        .semantics { contentDescription = StringCatalog.text("settings.language", selectedLanguage) }
                        .vibeIconButtonTarget()
                ) { VibeIconGlyph("language") }
            }
            Text(
                StringCatalog.text("settings.languageHelp", selectedLanguage),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
        if (privacyOptionsRequired) {
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(StringCatalog.text("settings.advertisingPrivacyTitle", selectedLanguage), style = MaterialTheme.typography.titleMedium)
                    Text(StringCatalog.text("settings.advertisingPrivacyDescription", selectedLanguage))
                    TextButton(
                        modifier = Modifier.vibeButtonTarget(),
                        onClick = onPrivacyOptions,
                        contentPadding = VibeTextButtonContentPadding
                    ) { VibeButtonLabel(StringCatalog.text("settings.privacyOptions", selectedLanguage)) }
                }
            }
        }

        androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(StringCatalog.text("settings.customAppearanceTitle", selectedLanguage), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = customHexColor,
                    onValueChange = onCustomHexColorChange,
                    label = { Text(StringCatalog.text("settings.customHexColorLabel", selectedLanguage)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("settings-custom-hex")
                )
                Button(
                    enabled = customHexColor.matches(Regex("^#[0-9A-Fa-f]{6}$")),
                    onClick = onSaveCustomHexTheme,
                    modifier = (Modifier.testTag("settings-save-custom-hex-theme")).vibeButtonTarget(),
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("settings.saveCustomAccentTheme", selectedLanguage)) }
                val savedColors = remember(savedCustomHexThemes) {
                    savedCustomHexThemes.split("|").filter { it.matches(Regex("^#[0-9A-Fa-f]{6}$")) }.distinct()
                }
                var savedThemeMenuExpanded by remember { mutableStateOf(false) }
                OutlinedButton(
                    enabled = savedColors.isNotEmpty(),
                    onClick = { savedThemeMenuExpanded = true },
                    modifier = (Modifier.testTag("settings-saved-hex-themes")).vibeButtonTarget(),
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("settings.savedAccentThemes", selectedLanguage, savedColors.size)) }
                DropdownMenu(savedThemeMenuExpanded, onDismissRequest = { savedThemeMenuExpanded = false }) {
                    savedColors.forEach { color ->
                        DropdownMenuItem(
                            text = { Text(color) },
                            onClick = {
                                onSelectCustomHexTheme(color)
                                savedThemeMenuExpanded = false
                            }
                        )
                    }
                }
                Text(StringCatalog.text("settings.typographyFamily", selectedLanguage))
                var fontFamilyMenuExpanded by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(
                        onClick = { fontFamilyMenuExpanded = true },
                        modifier = (Modifier.testTag("settings-typography-family")).vibeButtonTarget(),
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel(
                        when (fontFamilyChoice) {
                            "serif" -> "Serif"
                            "mono" -> "Monospace"
                            "cursive" -> "Cursive"
                            else -> "Sans Serif"
                        }
                    ) }
                    DropdownMenu(fontFamilyMenuExpanded, onDismissRequest = { fontFamilyMenuExpanded = false }) {
                        listOf("sans" to "Sans Serif", "serif" to "Serif", "mono" to "Monospace", "cursive" to "Cursive").forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.second) },
                                onClick = {
                                    onFontFamilyChoice(option.first)
                                    fontFamilyMenuExpanded = false
                                }
                            )
                        }
                    }
                }
                Text(StringCatalog.text("settings.typographySize", selectedLanguage))
                Slider(
                    value = fontScale.coerceIn(0.75f, 1.6f),
                    onValueChange = onFontScaleChange,
                    valueRange = 0.75f..1.6f,
                    modifier = Modifier.testTag("settings-typography-scale")
                )
                Text(StringCatalog.text("settings.scalePercent", selectedLanguage, (fontScale * 100f).toInt()))
                Text(StringCatalog.text("settings.noteTextSize", selectedLanguage))
                Slider(
                    value = noteTextSizeSp.coerceIn(AndroidNoteTextSizePreferences.MIN_SP, AndroidNoteTextSizePreferences.MAX_SP),
                    onValueChange = onNoteTextSizeSpChange,
                    valueRange = AndroidNoteTextSizePreferences.MIN_SP..AndroidNoteTextSizePreferences.MAX_SP,
                    steps = 15,
                    modifier = Modifier.testTag("settings-note-text-size")
                )
                Text(StringCatalog.text("settings.noteTextSizeValue", selectedLanguage, noteTextSizeSp.toInt()), modifier = Modifier.testTag("settings-note-text-size-value"))
            }
        }

        Text(
            StringCatalog.text("settings.vaultDescription", selectedLanguage),
            style = MaterialTheme.typography.bodySmall
        )
        androidx.compose.material3.Card(Modifier.fillMaxWidth().testTag("settings-about-vibesync-notes")) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(StringCatalog.text("settings.aboutNotesTitle", selectedLanguage), style = MaterialTheme.typography.titleMedium)
                Text(StringCatalog.text("settings.aboutNotesDescription", selectedLanguage))
            }
        }
        OutlinedButton(
            onClick = onOpenAbout,
            modifier = Modifier.fillMaxWidth().vibeButtonTarget().testTag("settings-about-us"),
            contentPadding = VibeFilledButtonContentPadding
        ) {
            VibeButtonLabel(StringCatalog.text("about_us_title", selectedLanguage))
        }
        VaultSettingsSection(vaultManager, onEnableBiometrics = { showBiometricSetup = true }, selectedLanguage = selectedLanguage)
    }
    if (showBiometricSetup) {
        VaultBiometricSetupDialog(
            manager = vaultManager,
            selectedLanguage = selectedLanguage,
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
    noteTextSizeSp: Float = AndroidNoteTextSizePreferences.DEFAULT_SP,
    onNoteTextSizeSpChange: (Float) -> Unit,
    onBack: () -> Unit,
    onOpenNote: (String) -> Unit,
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
            Text(StringCatalog.text("editor.checkingNoteLock", selectedLanguage))
        }
        GuardedEditorState.Missing -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(StringCatalog.text("editor.noteMissing", selectedLanguage))
        }
        GuardedEditorState.Failed -> Box(
            Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                StringCatalog.text("editor.vaultVerificationFailed", selectedLanguage),
                color = MaterialTheme.colorScheme.error
            )
        }
        GuardedEditorState.Locked -> {
            if (!authenticated) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(StringCatalog.text("editor.lockedNoteTitle", selectedLanguage), style = MaterialTheme.typography.titleLarge)
                    Text(StringCatalog.text("editor.lockedNoteDescription", selectedLanguage))
                }
                VaultUnlockDialog(
                    manager = manager,
                    database = database,
                    noteId = noteId,
                    selectedLanguage = selectedLanguage,
                    onAuthenticated = { authenticated = true },
                    onDismiss = onBack
                )
            } else {
                NoteEditorScreen(
                    repository = repository,
                    database = database,
                    noteId = noteId,
                    selectedLanguage = selectedLanguage,
                    noteTextSizeSp = noteTextSizeSp,
                    onNoteTextSizeSpChange = onNoteTextSizeSpChange,
                    onBack = onBack,
                    onOpenNote = onOpenNote,
                )
            }
        }
        GuardedEditorState.Unlocked -> NoteEditorScreen(
            repository = repository,
            database = database,
            noteId = noteId,
            selectedLanguage = selectedLanguage,
            noteTextSizeSp = noteTextSizeSp,
            onNoteTextSizeSpChange = onNoteTextSizeSpChange,
            onBack = onBack,
            onOpenNote = onOpenNote,
        )
    }
}

private tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
