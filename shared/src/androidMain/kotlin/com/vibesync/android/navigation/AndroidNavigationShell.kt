package com.vibesync.android.navigation

import android.app.Activity
import android.content.ContextWrapper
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibesync.android.monetization.AndroidMonetizationRuntime
import com.vibesync.android.monetization.PremiumFeatureAccess
import com.vibesync.android.monetization.SubscriptionRepository
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StickyNotePalette
import com.vibesync.shared.StringCatalog
import com.vibesync.shared.ThemeCatalog
import com.vibesync.shared.VibeTheme
import com.vibesync.shared.VibeSyncTypography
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
    ShellDestination.NOTES_FEED -> "▤"
    ShellDestination.CALENDAR -> "▦"
    ShellDestination.ARCHIVE -> "▣"
    ShellDestination.TRASH_BIN -> "⌫"
    ShellDestination.BACKUP_VAULT -> "☁"
    ShellDestination.SETTINGS -> "⚙"
    ShellDestination.ABOUT_US -> "ⓘ"
}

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

@Composable
internal fun VibeIconGlyph(glyph: String) {
    Text(
        text = glyph,
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, lineHeight = 24.sp),
        maxLines = 1,
        softWrap = false
    )
}

private fun isRightToLeftAndroidLocale(languageTag: String): Boolean =
    languageTag.substringBefore('-').lowercase() in setOf("ar", "fa", "he", "ur")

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
    val subscriptionRepository = monetization.subscriptionRepository
    val entitlement by subscriptionRepository.status.collectAsState()
    val monetizationPreferences = remember(appContext) {
        appContext.getSharedPreferences("vibesync.premium.appearance", android.content.Context.MODE_PRIVATE)
    }
    var selectedTheme by rememberSaveable { mutableStateOf(VibeTheme.PRIVACY_CLARITY) }
    var selectedLanguage by rememberSaveable {
        mutableStateOf(LanguageCatalog.DEFAULT_LANGUAGE_TAG)
    }
    var customHexColor by rememberSaveable {
        mutableStateOf(monetizationPreferences.getString("custom_hex_color", "") ?: "")
    }
    var savedCustomHexThemes by rememberSaveable {
        mutableStateOf(monetizationPreferences.getString("custom_hex_themes", "") ?: "")
    }
    var fontScale by rememberSaveable {
        mutableStateOf(monetizationPreferences.getFloat("font_scale", 1f))
    }
    var fontFamilyChoice by rememberSaveable {
        mutableStateOf(monetizationPreferences.getString("font_family", "sans") ?: "sans")
    }
    var adsReady by remember { mutableStateOf(false) }
    var consentResolved by remember { mutableStateOf(false) }
    var entitlementResolved by remember { mutableStateOf(false) }
    var showPremiumUpgrade by rememberSaveable { mutableStateOf(false) }
    val monetizationScope = rememberCoroutineScope()
    val vaultManager = remember(appContext) { AndroidVaultManager(appContext) }

    LaunchedEffect(monetization) {
        // A valid cached Premium entitlement takes effect before any Play network call.
        val cached = subscriptionRepository.restoreCachedEntitlement()
        if (cached.isPremium) entitlementResolved = true
        monetization.start()
        entitlementResolved = true
    }
    LaunchedEffect(entitlementResolved, entitlement.tier) {
        if (entitlementResolved && entitlement.tier == com.vibesync.android.monetization.EntitlementTier.FREE) {
            withContext(Dispatchers.IO) {
                com.vibesync.shared.backup.ScheduledLocalBackup.cancel(appContext)
            }
        }
    }
    LaunchedEffect(entitlement.tier, activity, entitlementResolved) {
        adsReady = false
        consentResolved = false
        if (entitlementResolved && entitlement.canShowFreeAds && activity != null) {
            adsReady = monetization.prepareFreeAds(activity) {
                subscriptionRepository.status.value.isPremium
            }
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

    LaunchedEffect(databaseState, entitlementResolved, entitlement.tier) {
        val ready = databaseState as? LocalDatabaseState.Ready
        if (ready != null && entitlementResolved && entitlement.isResolved) {
            withContext(Dispatchers.IO) {
                AndroidRevisionRetention.pruneAll(
                    ready.value.database,
                    isPremium = entitlement.isPremium,
                    nowMillis = System.currentTimeMillis()
                )
                ready.value.repository.notifyExternalDatabaseMutation()
            }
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
        isPremium = entitlement.isPremium,
        entitlementResolved = entitlementResolved && entitlement.isResolved,
        adsReady = adsReady && !entitlement.isPremium,
        subscriptionRepository = subscriptionRepository,
        onPremiumUpgrade = { showPremiumUpgrade = true },
        onRestorePurchases = { monetizationScope.launch { subscriptionRepository.restorePurchases() } },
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
        privacyOptionsRequired = entitlementResolved && consentResolved &&
            entitlement.canShowFreeAds && monetization.privacyOptionsRequired(isPremium = false),
        onPrivacyOptions = {
            activity?.let { host -> monetization.showPrivacyOptions(host) {} }
        }
    )
    if (showPremiumUpgrade) {
        PremiumUpgradeDialog(subscriptionRepository) { showPremiumUpgrade = false }
    }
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
    entitlementResolved: Boolean = false,
    adsReady: Boolean = false,
    feedBannerContent: @Composable () -> Unit = {
        com.vibesync.android.monetization.AdMobFeedBanner(
            modifier = Modifier.fillMaxWidth().height(50.dp)
                .testTag("feed-ad-banner")
        )
    },
    subscriptionRepository: SubscriptionRepository? = null,
    onPremiumUpgrade: () -> Unit = {},
    onRestorePurchases: () -> Unit = {},
    customHexColor: String = "",
    onCustomHexColorChange: (String) -> Unit = {},
    savedCustomHexThemes: String = "",
    onSaveCustomHexTheme: () -> Unit = {},
    onSelectCustomHexTheme: (String) -> Unit = {},
    fontScale: Float = 1f,
    onFontScaleChange: (Float) -> Unit = {},
    fontFamilyChoice: String = "sans",
    onFontFamilyChoice: (String) -> Unit = {},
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
    val currentDestination = navigation.current.destination

    val customPrimary = remember(customHexColor, isPremium) {
        if (!PremiumFeatureAccess.canUseCustomHexThemes(isPremium) ||
            !customHexColor.matches(Regex("^#[0-9A-Fa-f]{6}$"))) null
        else runCatching {
            androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(customHexColor))
        }.getOrNull()
    }
    val themedScheme = remember(selectedTheme, customPrimary) {
        val base = ThemeCatalog.tokensFor(selectedTheme).colorScheme
        customPrimary?.let { base.copy(primary = it, secondary = it) } ?: base
    }
    val baseTypography = VibeSyncTypography
    val themedTypography = remember(fontScale, fontFamilyChoice, isPremium, baseTypography) {
        val base = baseTypography
        val premiumTypography = PremiumFeatureAccess.canUseTypographyControls(isPremium)
        val scale = if (premiumTypography) fontScale.coerceIn(0.75f, 1.6f) else 1f
        val family: FontFamily = if (!premiumTypography) FontFamily.SansSerif else when (fontFamilyChoice) {
            "serif" -> FontFamily.Serif
            "mono" -> FontFamily.Monospace
            "cursive" -> FontFamily.Cursive
            else -> FontFamily.SansSerif
        }
        base.copy(
            displayLarge = base.displayLarge.copy(fontSize = base.displayLarge.fontSize * scale, fontFamily = family),
            displayMedium = base.displayMedium.copy(fontSize = base.displayMedium.fontSize * scale, fontFamily = family),
            displaySmall = base.displaySmall.copy(fontSize = base.displaySmall.fontSize * scale, fontFamily = family),
            headlineLarge = base.headlineLarge.copy(fontSize = base.headlineLarge.fontSize * scale, fontFamily = family),
            headlineMedium = base.headlineMedium.copy(fontSize = base.headlineMedium.fontSize * scale, fontFamily = family),
            headlineSmall = base.headlineSmall.copy(fontSize = base.headlineSmall.fontSize * scale, fontFamily = family),
            titleLarge = base.titleLarge.copy(fontSize = base.titleLarge.fontSize * scale, fontFamily = family),
            titleMedium = base.titleMedium.copy(fontSize = base.titleMedium.fontSize * scale, fontFamily = family),
            titleSmall = base.titleSmall.copy(fontSize = base.titleSmall.fontSize * scale, fontFamily = family),
            bodyLarge = base.bodyLarge.copy(fontSize = base.bodyLarge.fontSize * scale, fontFamily = family),
            bodyMedium = base.bodyMedium.copy(fontSize = base.bodyMedium.fontSize * scale, fontFamily = family),
            bodySmall = base.bodySmall.copy(fontSize = base.bodySmall.fontSize * scale, fontFamily = family),
            labelLarge = base.labelLarge.copy(fontSize = base.labelLarge.fontSize * scale, fontFamily = family),
            labelMedium = base.labelMedium.copy(fontSize = base.labelMedium.fontSize * scale, fontFamily = family),
            labelSmall = base.labelSmall.copy(fontSize = base.labelSmall.fontSize * scale, fontFamily = family)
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
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        drawerContent = {
                            ModalDrawerSheet {
                                Column(Modifier.fillMaxWidth().padding(vertical = 20.dp)) {
                                    Text(
                                        "VibeSync Notes",
                                        style = MaterialTheme.typography.titleLarge,
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp).testTag("drawer-header-title")
                                    )
                                    Text(
                                        "Notes & To-Do",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp).testTag("drawer-header-subtitle")
                                    )
                                    ShellDestination.entries.filter { it != ShellDestination.ABOUT_US }.forEach { destination ->
                                        if (destination == ShellDestination.BACKUP_VAULT) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("drawer-backup-divider")
                                            )
                                        }
                                        NavigationDrawerItem(
                                            label = { VibeButtonLabel(StringCatalog.text(destination.titleKey, selectedLanguage)) },
                                            selected = currentDestination == destination,
                                            icon = { VibeIconGlyph(destination.androidDrawerGlyph()) },
                                            onClick = {
                                                navigation = navigation.selectTab(destination)
                                                drawerScope.launch { drawerState.close() }
                                            },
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
                                                if (currentDestination == ShellDestination.ARCHIVE) "Archive"
                                                else if (currentDestination == ShellDestination.TRASH_BIN) "Trash Bin"
                                                else StringCatalog.text(currentDestination.titleKey, selectedLanguage),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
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
                                            onLanguageSelected = onLanguageSelected,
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
                                            entitlementResolved = entitlementResolved,
                                            adsReady = adsReady,
                                            feedBannerContent = feedBannerContent,
                                            subscriptionRepository = subscriptionRepository,
                                            onPremiumUpgrade = onPremiumUpgrade,
                                            onRestorePurchases = onRestorePurchases,
                                            customHexColor = customHexColor,
                                            onCustomHexColorChange = onCustomHexColorChange,
                                            savedCustomHexThemes = savedCustomHexThemes,
                                            onSaveCustomHexTheme = onSaveCustomHexTheme,
                                            onSelectCustomHexTheme = onSelectCustomHexTheme,
                                            fontScale = fontScale,
                                            onFontScaleChange = onFontScaleChange,
                                            fontFamilyChoice = fontFamilyChoice,
                                            onFontFamilyChoice = onFontFamilyChoice,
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
    onBackFromNote: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDrawer: () -> Unit,
    isPremium: Boolean,
    entitlementResolved: Boolean,
    adsReady: Boolean,
    feedBannerContent: @Composable () -> Unit,
    subscriptionRepository: SubscriptionRepository?,
    onPremiumUpgrade: () -> Unit,
    onRestorePurchases: () -> Unit,
    customHexColor: String,
    onCustomHexColorChange: (String) -> Unit,
    savedCustomHexThemes: String,
    onSaveCustomHexTheme: () -> Unit,
    onSelectCustomHexTheme: (String) -> Unit,
    fontScale: Float,
    onFontScaleChange: (Float) -> Unit,
    fontFamilyChoice: String,
    onFontFamilyChoice: (String) -> Unit,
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
            onBack = onBackFromNote,
            onOpenNote = onOpenNote,
            isPremium = isPremium,
            entitlementResolved = entitlementResolved,
            onPremiumUpgrade = onPremiumUpgrade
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
            isPremium = isPremium,
            adsReady = adsReady && !isPremium && route.destination == ShellDestination.NOTES_FEED,
            feedBannerContent = feedBannerContent
        )
        ShellDestination.SETTINGS -> SettingsScreen(
            modifier = screenModifier,
            selectedTheme = selectedTheme,
            onThemeSelected = onThemeSelected,
            selectedLanguage = selectedLanguage,
            onLanguageSelected = onLanguageSelected,
            vaultManager = vaultManager,
            isPremium = isPremium,
            onPremiumUpgrade = onPremiumUpgrade,
            onRestorePurchases = onRestorePurchases,
            customHexColor = customHexColor,
            onCustomHexColorChange = onCustomHexColorChange,
            savedCustomHexThemes = savedCustomHexThemes,
            onSaveCustomHexTheme = onSaveCustomHexTheme,
            onSelectCustomHexTheme = onSelectCustomHexTheme,
            fontScale = fontScale,
            onFontScaleChange = onFontScaleChange,
            fontFamilyChoice = fontFamilyChoice,
            onFontFamilyChoice = onFontFamilyChoice,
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
            onOpenNote = onOpenNote
        )
        ShellDestination.BACKUP_VAULT -> BackupToolsScreen(
            repository = repository,
            database = vaultDatabase,
            vaultManager = vaultManager,
            isPremium = isPremium,
            entitlementResolved = entitlementResolved,
            onPremiumUpgrade = onPremiumUpgrade,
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
    onLanguageSelected: (String) -> Unit,
    vaultManager: AndroidVaultManager,
    isPremium: Boolean,
    onPremiumUpgrade: () -> Unit,
    onRestorePurchases: () -> Unit,
    customHexColor: String,
    onCustomHexColorChange: (String) -> Unit,
    savedCustomHexThemes: String,
    onSaveCustomHexTheme: () -> Unit,
    onSelectCustomHexTheme: (String) -> Unit,
    fontScale: Float,
    onFontScaleChange: (Float) -> Unit,
    fontFamilyChoice: String,
    onFontFamilyChoice: (String) -> Unit,
    privacyOptionsRequired: Boolean,
    onPrivacyOptions: () -> Unit,
    onOpenAbout: () -> Unit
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
            TextButton(
            modifier = Modifier.vibeButtonTarget().testTag("settings-theme-selector"),onClick = { themeMenuExpanded = true },
            contentPadding = VibeTextButtonContentPadding,
        ) {
                VibeButtonLabel(ThemeCatalog.tokensFor(selectedTheme).displayName)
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
            TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { languageMenuExpanded = true },
            contentPadding = VibeTextButtonContentPadding,
        ) {
                VibeButtonLabel(LanguageCatalog.find(selectedLanguage).englishName)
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
        androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("VibeSync Notes Premium", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (isPremium) "Premium is active — this device is ad-free."
                    else "₹299/year in India. Google Play displays the localized price for your region."
                )
                if (!isPremium) {
                    Button(onClick = onPremiumUpgrade, modifier = (Modifier.testTag("settings-upgrade-premium")).vibeButtonTarget(),
            contentPadding = VibeFilledButtonContentPadding,
        ) {
                        VibeButtonLabel("Explore Premium")
                    }
                }
                OutlinedButton(onClick = onRestorePurchases, modifier = (Modifier.testTag("settings-restore-purchases")).vibeButtonTarget(),
            contentPadding = VibeFilledButtonContentPadding,
        ) {
                    VibeButtonLabel("Restore purchases")
                }
                if (privacyOptionsRequired && !isPremium) {
                    TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = onPrivacyOptions,
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Privacy options") }
                }
            }
        }

        androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Custom appearance · Premium", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = customHexColor,
                    onValueChange = onCustomHexColorChange,
                    enabled = PremiumFeatureAccess.canUseCustomHexThemes(isPremium),
                    label = { Text("Custom hex color (#RRGGBB)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("premium-custom-hex")
                )
                Button(
                    enabled = PremiumFeatureAccess.canUseCustomHexThemes(isPremium) &&
                        customHexColor.matches(Regex("^#[0-9A-Fa-f]{6}$")),
                    onClick = onSaveCustomHexTheme,
                    modifier = (Modifier.testTag("premium-save-custom-hex-theme")).vibeButtonTarget(),
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel("Save custom accent theme") }
                val savedColors = remember(savedCustomHexThemes) {
                    savedCustomHexThemes.split("|").filter { it.matches(Regex("^#[0-9A-Fa-f]{6}$")) }.distinct()
                }
                var savedThemeMenuExpanded by remember { mutableStateOf(false) }
                OutlinedButton(
                    enabled = PremiumFeatureAccess.canUseCustomHexThemes(isPremium) && savedColors.isNotEmpty(),
                    onClick = { savedThemeMenuExpanded = true },
                    modifier = (Modifier.testTag("premium-saved-hex-themes")).vibeButtonTarget(),
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel("Saved accent themes (" + savedColors.size + ")") }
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
                Text("Typography family · Premium")
                var fontFamilyMenuExpanded by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(
                        enabled = PremiumFeatureAccess.canUseTypographyControls(isPremium),
                        onClick = { fontFamilyMenuExpanded = true },
                        modifier = (Modifier.testTag("premium-typography-family")).vibeButtonTarget(),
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
                Text("Typography size · Premium")
                Slider(
                    value = fontScale.coerceIn(0.75f, 1.6f),
                    onValueChange = onFontScaleChange,
                    valueRange = 0.75f..1.6f,
                    enabled = PremiumFeatureAccess.canUseTypographyControls(isPremium),
                    modifier = Modifier.testTag("premium-typography-scale")
                )
                Text("Scale: " + (fontScale * 100f).toInt() + "%")
                if (!isPremium) {
                    Text("Unlock custom hex themes and adjustable typography with Premium.")
                    TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = onPremiumUpgrade,
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Upgrade to Premium") }
                }
            }
        }

        Text(
            "Individual note AES Vault lock is a Premium creation feature. Existing locked notes can still be unlocked on Free.",
            style = MaterialTheme.typography.bodySmall
        )
        androidx.compose.material3.Card(Modifier.fillMaxWidth().testTag("settings-about-vibesync-notes")) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("About VibeSync Notes", style = MaterialTheme.typography.titleMedium)
                Text("A simple notepad and checklist app. Notes are stored locally on this device.")
            }
        }
        OutlinedButton(
            onClick = onOpenAbout,
            modifier = Modifier.fillMaxWidth().vibeButtonTarget().testTag("settings-about-us"),
            contentPadding = VibeFilledButtonContentPadding
        ) {
            VibeButtonLabel(StringCatalog.text("about_us_title", selectedLanguage))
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
    onOpenNote: (String) -> Unit,
    isPremium: Boolean,
    entitlementResolved: Boolean,
    onPremiumUpgrade: () -> Unit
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
                    database = database,
                    noteId = noteId,
                    selectedLanguage = selectedLanguage,
                    onBack = onBack,
                    onOpenNote = onOpenNote,
                    isPremium = isPremium,
                    entitlementResolved = entitlementResolved,
                    onPremiumUpgrade = onPremiumUpgrade
                )
            }
        }
        GuardedEditorState.Unlocked -> NoteEditorScreen(
            repository = repository,
            database = database,
            noteId = noteId,
            selectedLanguage = selectedLanguage,
            onBack = onBack,
            onOpenNote = onOpenNote,
            isPremium = isPremium,
            entitlementResolved = entitlementResolved,
            onPremiumUpgrade = onPremiumUpgrade
        )
    }
}

private tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
