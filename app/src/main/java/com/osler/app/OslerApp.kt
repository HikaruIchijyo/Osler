package com.osler.app

import android.app.Application
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.ProgressStore
import com.osler.app.data.SettingsStore
import com.osler.app.ui.components.*
import com.osler.app.ui.screens.*
import com.osler.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** State of the About card's release check. */
data class UpdateUiState(val available: com.osler.app.data.UpdateInfo? = null, val checking: Boolean = false, val checked: Boolean = false)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _update = kotlinx.coroutines.flow.MutableStateFlow(UpdateUiState())
    val update: kotlinx.coroutines.flow.StateFlow<UpdateUiState> = _update

    fun update(f: (AppSettings) -> AppSettings) {
        viewModelScope.launch { store.update { f(it) } }
    }

    /**
     * Asks GitHub for the latest release tag. Automatic checks stay silent (offline, rate limit or
     * a dismissed card all look the same); a manual check reports "up to date" in the About card.
     */
    fun checkForUpdates(manual: Boolean = false) {
        if (_update.value.checking) return
        if (!manual && settings.value.updateSnoozeUntil > System.currentTimeMillis()) return
        _update.value = _update.value.copy(checking = true)
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                com.osler.app.data.UpdateChecker.latest(BuildConfig.VERSION_NAME)
            }
            _update.value = UpdateUiState(available = info, checking = false, checked = manual || info != null)
            // A manual check clears an earlier "Later", so the finding is not hidden straight away.
            if (manual) store.update { it.copy(updateSnoozeUntil = 0L) }
        }
    }

    /** "Later" on the About card: hide this version for 8 hours. */
    fun snoozeUpdate() {
        _update.value = _update.value.copy(available = null)
        viewModelScope.launch {
            store.update { it.copy(updateSnoozeUntil = System.currentTimeMillis() + 8 * 60 * 60 * 1000L) }
        }
    }
}

private object Routes {
    const val Bank = "bank/{folder}"
    const val Library = "library/{folder}"
    const val Drugs = "drugs/{folder}"
    const val Drug = "drug/{folder}/{docId}"
    const val Reader = "reader/{folder}/{docId}"
    const val Flashcards = "flashcards/{folder}"
    const val DueFlashcards = "flashcards-review"
    const val VisualDx = "visualdx/{folder}"
    const val Quiz = "quiz"
    const val Results = "results"
    const val Calc = "calc/{id}"
    const val Import = "import"
    const val Modules = "modules"
    const val Review = "review/{tab}"
    const val Notebook = "notebook"
    const val Bookmarks = "bookmarks"
    const val Settings = "settings?tab={tab}"
    const val Progress = "progress"
    const val Search = "search"
    const val ExamPlan = "examplan"
    const val Logs = "logs"
    const val Qotd = "qotd?auto={auto}"
    const val QotdReport = "qotd-report"
    const val AiHome = "aichat-home"
    const val AiChat = "aichat/{folder}?qid={qid}&docId={docId}&chatId={chatId}&prefill={prefill}&ref={ref}"
    const val SettingsAi = "settings?tab={tab}"
    const val Doctordle = "doctordle"
    const val DoctordleReport = "doctordle-report"
    const val Achievements = "achievements"
}

/** Placeholder shown when the AI routes are opened while the AI assistant is off. */
@Composable
private fun AiOffPlaceholder(title: String) {
    TopLevelScreen(title, subtitle = "AI is off") {
        item {
            Text("AI is off", style = MaterialTheme.typography.titleMedium)
            Text(
                "Turn it on in Settings › AI.",
                Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun OslerApp(vm: AppViewModel = viewModel()) {
    val settings by vm.settings.collectAsState()
    OslerTheme(settings) {
        val nav = rememberNavController()
        val route = nav.currentBackStackEntryAsState().value?.destination?.route
        val top = TopDest.entries.firstOrNull { it.route == route }
        var lastTop by remember { mutableStateOf(TopDest.Shelf) }
        if (top != null) lastTop = top
        // Bar contents and edge come from Settings › Navigation; unknown saved routes are dropped.
        val dockItems = settings.dockDests()
        val dockAtTop = settings.dockPosition == 1
        val dockHidden = settings.dockPosition == 2

        val context = LocalContext.current
        // One polite release check at launch: GitHub only, silent when offline or snoozed.
        LaunchedEffect(Unit) { vm.checkForUpdates() }
        // The catalog is warmed in the background so QBank, the shelf and the reader open fast.
        LaunchedEffect(Unit) { withContext(Dispatchers.IO) { PackCatalog.prewarm(context) } }
        LaunchedEffect(settings.debugLogging) { com.osler.app.data.AppLog.setDebugEnabled(settings.debugLogging) }
        val quiz = remember { QuizSession() }
        val scope = rememberCoroutineScope()
        var importUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

        // A file shared from Telegram (or any app) lands in PendingImport; open Import with it.
        val pending = PendingImport.uris
        LaunchedEffect(pending) {
            if (pending.isNotEmpty()) {
                importUris = pending
                PendingImport.take()
                nav.navigate(Routes.Import) { launchSingleTop = true }
            }
        }

        // The bar's inset depends on which edge it sits: status bar height at the top, gesture inset
        // at the bottom. Hidden bar -> callers see 0 and pad the system bars themselves.
        val barSystemInset = if (settings.dockPosition == 1)
            WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val dockInset = DockHeight + DockBottomMargin + barSystemInset
        val ms = if (settings.reduceMotion) 140 else 240
        fun openPack(row: com.osler.app.data.CatalogRow) {
            when (row.kind) {
                PackKind.Library -> nav.navigate("library/${row.pack.folderName}")
                PackKind.Flashcards -> nav.navigate("flashcards/${row.pack.folderName}")
                else -> nav.navigate("bank/${row.pack.folderName}")
            }
        }
        // Dock taps keep the tab you came from underneath (or rewind to it when it is already in the
        // history), so back from More → Clinical lands on More instead of jumping to Home.
        fun go(d: TopDest) {
            val current = nav.currentBackStackEntry?.destination?.route
            if (current == d.route) {
                com.osler.app.data.AppLog.d("Nav", "Already on top destination", d.route)
                return
            }
            com.osler.app.data.AppLog.d("Nav", "Navigate top destination", "from=${current ?: "?"} to=${d.route}")
            if (nav.popBackStack(d.route, inclusive = false, saveState = true)) {
                com.osler.app.data.AppLog.d("Nav", "Restored top destination", d.route)
                return
            }
            nav.navigate(d.route) {
                launchSingleTop = true
                restoreState = true
            }
        }

        // Starts a session from an explicit list of question ids (reattempt incorrect, saved, noted).
        fun startReview(folder: String, ids: List<Int>, title: String) {
            val token = quiz.beginLoading(folder, title)
            nav.navigate(Routes.Quiz)
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    runCatching {
                        val pack = PackStore(context).find(folder) ?: error("This pack isn't installed any more.")
                        PackRepository(context).questions(pack, questionIds = ids)
                    }
                }
                loaded.onSuccess { quiz.load(token, title, it) }
                    .onFailure { quiz.fail(token, it.message ?: "The pack couldn't be read.") }
            }
        }

        // QOTD carries its own identity from the card, so later setting changes can't misattribute an answer.
        fun startQotd(launch: QotdLaunch) {
            startReview(launch.folder, listOf(launch.questionId), "Question of the day")
            quiz.qotd = true
            quiz.qotdDay = launch.epochDay
            quiz.qotdQuestionId = launch.questionId
            quiz.qotdPack = launch.folder
        }

        val toast = remember { ToastHostState() }
        Box(Modifier.fillMaxSize().oslerGround()) {
            // Dock inset is applied only while a top-level destination is showing; secondary screens get 0.
            CompositionLocalProvider(
                LocalDockInset provides if (top != null && !dockHidden) dockInset else androidx.compose.ui.unit.Dp(0f),
                LocalDockTop provides (dockAtTop && !dockHidden),
                LocalToast provides toast,
                LocalSearchOpener provides { q ->
                    com.osler.app.data.SearchSeed.query = q
                    nav.navigate(Routes.Search)
                },
            ) {
                NavHost(nav, TopDest.Shelf.route, Modifier.fillMaxSize(),
                    enterTransition = { fadeIn(tween(ms)) + if (settings.reduceMotion) EnterTransition.None else slideInHorizontally(tween(ms)) { it / 12 } },
                    exitTransition = { fadeOut(tween(180)) },
                    popEnterTransition = { fadeIn(tween(ms)) },
                    popExitTransition = { fadeOut(tween(180)) + if (settings.reduceMotion) ExitTransition.None else slideOutHorizontally(tween(180)) { it / 12 } }) {
                    composable(TopDest.Shelf.route) {
                        ShelfScreen(
                            onOpenPack = { row -> openPack(row) },
                            onImport = { nav.navigate(Routes.Import) },
                            onResume = { folder -> nav.navigate("bank/$folder") },
                            onReview = { nav.navigate("review/0") },
                            onFlashcards = { nav.navigate(Routes.DueFlashcards) },
                            onQBank = { go(TopDest.QBank) },
                            onQotd = { launch -> startQotd(launch) },
                            onQotdReport = { nav.navigate(Routes.QotdReport) { launchSingleTop = true } },
                            onOpenQotd = { nav.navigate("qotd?auto=true") { launchSingleTop = true } },
                            onDoctordle = { nav.navigate(Routes.Doctordle) },
                            onAi = { nav.navigate(Routes.AiHome) },
                        )
                    }
                    composable(TopDest.Library.route) {
                        LibraryHomeScreen(
                            onOpenPack = { row -> openPack(row) },
                            onReview = { tab -> nav.navigate("review/$tab") },
                            onNotebook = { nav.navigate(Routes.Notebook) },
                            onImport = { nav.navigate(Routes.Import) },
                        )
                    }
                    composable(TopDest.QBank.route) {
                        QBankScreen(
                            { folder -> nav.navigate("bank/$folder") },
                            onReview = { nav.navigate("review/0") },
                            compact = settings.qbankStyle == 1,
                            onProgress = { nav.navigate(Routes.Progress) },
                        )
                    }
                    composable(Routes.Bank) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        LaunchedEffect(folder) { withContext(Dispatchers.IO) { ProgressStore(context).setLast(folder) } }
                        SubjectsScreen(
                            folder, { nav.popBackStack() },
                            onReattempt = { f, ids, title -> startReview(f, ids, title) },
                        ) { packFolder, subjectIds, systemIds, timed, count ->
                            // Navigate first and load the pack off the main thread: a large pack
                            // (thousands of questions) must never block the UI.
                            val token = quiz.beginLoading(packFolder, "Questions", timed)
                            nav.navigate(Routes.Quiz)
                            scope.launch {
                                val loaded = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val pack = PackStore(context).find(packFolder)
                                            ?: error("This pack isn't installed any more.")
                                        val repo = PackRepository(context)
                                        val subjects = repo.subjects(pack).filter { it.id in subjectIds }
                                        val systems = repo.systems(pack).filter { it.id in systemIds }
                                        val pickedIds = repo.pickQuestionIds(
                                            pack,
                                            subjectIds.takeIf { it.isNotEmpty() },
                                            systemIds.takeIf { it.isNotEmpty() },
                                            count = count,
                                        )
                                        val questions = if (pickedIds.isEmpty()) emptyList() else repo.questions(pack, questionIds = pickedIds)
                                            .sortedBy { pickedIds.indexOf(it.id) }
                                        val title = when {
                                            subjects.size == 1 && systems.isEmpty() -> subjects.first().name
                                            systems.size == 1 && subjects.isEmpty() -> systems.first().name
                                            subjects.isEmpty() && systems.isEmpty() -> pack.title
                                            else -> buildString {
                                                if (subjects.isNotEmpty()) append("${subjects.size} subject${if (subjects.size == 1) "" else "s"}")
                                                if (subjects.isNotEmpty() && systems.isNotEmpty()) append(" · ")
                                                if (systems.isNotEmpty()) append("${systems.size} system${if (systems.size == 1) "" else "s"}")
                                            }
                                        }
                                        title to questions
                                    }
                                }
                                loaded.onSuccess { (title, questions) -> quiz.load(token, title, questions) }
                                    .onFailure { quiz.fail(token, it.message ?: "The pack couldn't be read.") }
                            }
                        }
                    }
                    composable(Routes.Library) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        LibraryScreen(
                            folder = folder,
                            onBack = { nav.popBackStack() },
                            onOpenDoc = { docId -> nav.navigate("reader/$folder/$docId") },
                            onOpenAiChat = { chatId -> nav.navigate("aichat/_?chatId=$chatId") { launchSingleTop = true } },
                            onOpenAiSettings = { nav.navigate("settings?tab=ai") { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.Reader) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        val docId = entry.arguments?.getString("docId")?.toIntOrNull() ?: 0
                        ReaderScreen(
                            folder = folder,
                            docId = docId,
                            onBack = { nav.popBackStack() },
                            onOpenAiChat = { chatId -> nav.navigate("aichat/_?chatId=$chatId") { launchSingleTop = true } },
                            onOpenAiSettings = { nav.navigate("settings?tab=ai") { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.Drugs) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        DrugsScreen(
                            folder = folder,
                            onBack = { nav.popBackStack() },
                            onOpenDoc = { docId -> nav.navigate("drug/$folder/$docId") },
                            onOpenAiChat = { chatId -> nav.navigate("aichat/_?chatId=$chatId") { launchSingleTop = true } },
                            onOpenAiSettings = { nav.navigate("settings?tab=ai") { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.Drug) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        val docId = entry.arguments?.getString("docId")?.toIntOrNull() ?: 0
                        DrugMonographScreen(
                            folder = folder,
                            docId = docId,
                            onBack = { nav.popBackStack() },
                            onOpenAiChat = { chatId -> nav.navigate("aichat/_?chatId=$chatId") { launchSingleTop = true } },
                            onOpenAiSettings = { nav.navigate("settings?tab=ai") { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.Flashcards) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        FlashcardScreen(
                            folder = folder,
                            onBack = { nav.popBackStack() },
                            onOpenAiChat = { chatId -> nav.navigate("aichat/_?chatId=$chatId") { launchSingleTop = true } },
                            onOpenAiSettings = { nav.navigate("settings?tab=ai") { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.DueFlashcards) {
                        DueFlashcardsScreen(onBack = { nav.popBackStack() }) { folder, qid ->
                            startReview(folder, listOf(qid), "Question")
                        }
                    }
                    composable(TopDest.Tools.route) { ToolsScreen { nav.navigate("calc/$it") } }
                    composable(Routes.Doctordle) {
                        if (settings.doctordleEnabled) {
                            DoctordleScreen(
                                onBack = { nav.popBackStack() },
                                onReport = { nav.navigate(Routes.DoctordleReport) { launchSingleTop = true } },
                                onOpenAiSettings = { nav.navigate("settings?tab=ai") },
                                onOpenAiChat = { chatId, _ ->
                                    nav.navigate("aichat/_?chatId=$chatId") { launchSingleTop = true }
                                },
                            )
                        } else {
                            com.osler.app.ui.screens.BackBar("Doctordle", { nav.popBackStack() })
                            Text(
                                "Doctordle is turned off. Enable it in Settings › Study.",
                                Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    composable(Routes.DoctordleReport) { DoctordleReportScreen { nav.popBackStack() } }
                    composable(Routes.Achievements) { com.osler.app.ui.screens.AchievementsScreen { nav.popBackStack() } }
                    composable(TopDest.More.route) {
                        MoreScreen(
                            onClinical = { go(TopDest.Clinical) },
                            onStudy = { go(TopDest.Study) },
                            onSettings = { nav.navigate("settings") },
                            onModules = { nav.navigate(Routes.Modules) },
                            onImport = { nav.navigate(Routes.Import) },
                            onLogs = { nav.navigate(Routes.Logs) },
                            onAi = { nav.navigate(Routes.AiHome) },
                            onDoctordle = { nav.navigate(Routes.Doctordle) },
                            onAchievements = { nav.navigate(Routes.Achievements) },
                        )
                    }
                    composable(TopDest.Clinical.route) {
                        ClinicalScreen(
                            onOpenVisualDx = { nav.navigate("visualdx/$it") },
                            onOpenDrugs = { nav.navigate("drugs/$it") },
                            onOpenLibrary = { nav.navigate("library/$it") },
                        )
                    }
                    composable(TopDest.Study.route) {
                        StudyScreen(
                            onSearch = { go(TopDest.Search) },
                            onProgress = { nav.navigate(Routes.Progress) },
                            onReview = { nav.navigate("review/0") },
                            onFlashcards = { nav.navigate(Routes.DueFlashcards) },
                            onNotebook = { nav.navigate(Routes.Notebook) },
                            onBookmarks = { nav.navigate(Routes.Bookmarks) },
                            onExamPlan = { nav.navigate(Routes.ExamPlan) },
                            onQotd = { nav.navigate(Routes.Qotd) },
                            showSearch = TopDest.Search !in dockItems,
                        )
                    }
                    composable(Routes.VisualDx) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        VisualDxScreen(
                            folder = folder,
                            onBack = { nav.popBackStack() },
                            onOpenAiChat = { chatId -> nav.navigate("aichat/_?chatId=$chatId") { launchSingleTop = true } },
                            onOpenAiSettings = { nav.navigate("settings?tab=ai") { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.Review) { entry ->
                        val tab = entry.arguments?.getString("tab")?.toIntOrNull() ?: 0
                        ReviewScreen(
                            tab,
                            { nav.popBackStack() },
                            ::startReview,
                            { folder, docId -> nav.navigate("reader/$folder/$docId") },
                            { nav.navigate(Routes.Notebook) },
                        )
                    }
                    composable(Routes.Notebook) {
                        NotebookScreen(
                            onBack = { nav.popBackStack() },
                            onOpenQuestion = { folder, id, title -> startReview(folder, listOf(id), title) },
                            onOpenDoc = { folder, docId -> nav.navigate("reader/$folder/$docId") },
                        )
                    }
                    composable(Routes.Bookmarks) {
                        BookmarksScreen(
                            onBack = { nav.popBackStack() },
                            onOpenQuestion = { folder, id, title -> startReview(folder, listOf(id), title) },
                            onOpenDoc = { folder, docId -> nav.navigate("reader/$folder/$docId") },
                            onOpenDrug = { folder, drugId -> nav.navigate("drug/$folder/$drugId") },
                        )
                    }
                    composable(
                        route = Routes.Settings,
                        arguments = listOf(navArgument("tab") { type = NavType.StringType; nullable = true; defaultValue = null }),
                    ) { entry ->
                        val update by vm.update.collectAsState()
                        val tab = entry.arguments?.getString("tab")
                        SettingsScreen(
                            settings,
                            { n -> vm.update { n } },
                            { nav.navigate(Routes.Import) },
                            { nav.navigate(Routes.Modules) },
                            update = update,
                            onCheckUpdate = { vm.checkForUpdates(manual = true) },
                            onSnoozeUpdate = { vm.snoozeUpdate() },
                            onLogs = { nav.navigate(Routes.Logs) },
                            onBack = { nav.popBackStack() },
                            initialCategory = when (tab) { "ai" -> "AI" else -> null },
                        )
                    }
                    composable(Routes.Modules) {
                        ModulesScreen(
                            onBack = { nav.popBackStack() },
                            onImport = { nav.navigate(Routes.Import) { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.Progress) {
                        ProgressScreen(
                            onBack = { nav.popBackStack() },
                            onOpenBank = { folder -> nav.navigate("bank/$folder") },
                            onOpenQuestion = { folder, id, title -> startReview(folder, listOf(id), title) },
                        )
                    }
                    composable(Routes.ExamPlan) {
                        ExamPlanScreen { nav.popBackStack() }
                    }
                    composable(Routes.Logs) {
                        LogsScreen { nav.popBackStack() }
                    }
                    composable(
                        route = Routes.Qotd,
                        arguments = listOf(navArgument("auto") { type = NavType.BoolType; defaultValue = false }),
                    ) { backStackEntry ->
                        val auto = backStackEntry.arguments?.getBoolean("auto") == true
                        QotdScreen(
                            onBack = { nav.popBackStack() },
                            onStart = { launch ->
                                // Remove intermediate QOTD card screen so back stack stays clean.
                                nav.popBackStack(Routes.Qotd, inclusive = true, saveState = false)
                                startQotd(launch)
                            },
                            onReport = { nav.navigate(Routes.QotdReport) { launchSingleTop = true } },
                            autoStart = auto,
                        )
                    }
                    composable(Routes.QotdReport) {
                        QotdReportScreen(onBack = { nav.popBackStack() })
                    }
                    composable(Routes.Search) {
                        // Pinned in the bar, Search is a root destination (no back bar, dock stays);
                        // opened from a hub tile while unpinned it keeps its back bar.
                        com.osler.app.data.AppLog.i("Nav", "Open search", "pinned=${TopDest.Search in dockItems}")
                        val initialQuery = remember { com.osler.app.data.SearchSeed.query.also { com.osler.app.data.SearchSeed.query = null } ?: "" }
                        SearchScreen(
                            onBack = { nav.popBackStack() },
                            onOpenQuestion = { folder, id, title -> startReview(folder, listOf(id), title) },
                            onOpenArticle = { folder, id -> nav.navigate("reader/$folder/$id") },
                            onOpenDrug = { folder, id -> nav.navigate("drug/$folder/$id") },
                            root = TopDest.Search in dockItems,
                            initialQuery = initialQuery,
                        )
                    }
                    composable(Routes.Quiz) {
                        QuestionScreen(
                            quiz,
                            onBack = { nav.popBackStack() },
                            onFinish = {
                                when {
                                    quiz.qotd -> nav.navigate(Routes.QotdReport) {
                                        popUpTo(Routes.Quiz) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                    quiz.questions.size <= 1 ->
                                        nav.popBackStack(Routes.Quiz, inclusive = true)
                                    else ->
                                        nav.navigate(Routes.Results) { popUpTo(Routes.Quiz) { inclusive = true } }
                                }
                            },
                            onOpenQuestion = { folder, id, title -> startReview(folder, listOf(id), title) },
                            onAskAi = { id -> if (settings.aiConsent) nav.navigate("aichat/${quiz.folder}?qid=$id&prefill=${android.net.Uri.encode("Explain this question and why the correct answer is right.")}") },
                            onOpenAiChat = { chatId -> nav.navigate("aichat/_?chatId=$chatId") { launchSingleTop = true } },
                            onOpenAiSettings = { nav.navigate("settings?tab=ai") { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.AiHome) {
                        if (settings.aiConsent) {
                            AiHomeScreen(
                                onBack = { nav.popBackStack() },
                                onOpenChat = { chatId -> nav.navigate("aichat/_?chatId=$chatId") },
                                onNewChat = { nav.navigate("aichat/_") },
                                onOpenSettings = { nav.navigate("settings?tab=ai") },
                            )
                        } else {
                            AiOffPlaceholder("AI chats")
                        }
                    }
                    composable(Routes.AiChat) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty().let { if (it == "_") "" else it }
                        val qid = entry.arguments?.getString("qid")?.toIntOrNull()?.takeIf { it > 0 }
                        val docId = entry.arguments?.getString("docId")?.toIntOrNull()?.takeIf { it > 0 }
                        val chatIdArg = entry.arguments?.getString("chatId")?.takeIf { !it.isNullOrBlank() }
                        val activeChatId = entry.savedStateHandle.get<String>("activeChatId")
                        val chatId = chatIdArg ?: activeChatId
                        val prefill = entry.arguments?.getString("prefill")?.takeIf { !it.isNullOrBlank() }
                        val initialRef = entry.arguments?.getString("ref")?.takeIf { !it.isNullOrBlank() }.orEmpty()
                        if (settings.aiConsent) {
                            AiChatScreen(
                                folder = folder,
                                qid = qid,
                                docId = docId,
                                chatId = chatId,
                                prefill = prefill,
                                initialReference = initialRef,
                                onThreadCreated = { id -> entry.savedStateHandle["activeChatId"] = id },
                                onBack = { nav.popBackStack() },
                                onOpenSettings = { nav.navigate("settings?tab=ai") { launchSingleTop = true } },
                                onOpenSource = { f, kind, itemId ->
                                    when (kind) {
                                        "drug" -> nav.navigate("drug/$f/$itemId")
                                        "library" -> nav.navigate("reader/$f/$itemId")
                                        "question", "flashcard" -> nav.navigate("bank/$f?qid=$itemId")
                                        else -> nav.navigate("library/$f")
                                    }
                                },
                            )
                        } else {
                            AiOffPlaceholder("Ask AI")
                        }
                    }
                    composable(Routes.Results) {
                        ResultsScreen(quiz, { nav.popBackStack() }, { go(TopDest.QBank) })
                    }
                    composable(Routes.Calc) { CalculatorScreen(it.arguments?.getString("id").orEmpty()) { nav.popBackStack() } }
                    composable(Routes.Import) {
                        ImportScreen(
                            initialUris = importUris,
                            onBack = { nav.popBackStack(); importUris = emptyList() },
                            onOpenQBank = { nav.popBackStack(); importUris = emptyList(); go(TopDest.QBank) },
                            onOpenLibrary = { nav.popBackStack(); importUris = emptyList(); go(TopDest.Library) },
                            onOpenShelf = { nav.popBackStack(); importUris = emptyList(); go(TopDest.Shelf) },
                            onOpenMore = { nav.popBackStack(); importUris = emptyList(); go(TopDest.More) },
                            onOpenPack = { folder -> nav.popBackStack(); importUris = emptyList(); nav.navigate("library/$folder") },
                            onOpenVisualDx = { folder -> nav.popBackStack(); importUris = emptyList(); nav.navigate("visualdx/$folder") },
                            onOpenDrugs = { folder -> nav.popBackStack(); importUris = emptyList(); nav.navigate("drugs/$folder") },
                        )
                    }
                }
            }
            AnimatedVisibility(
                top != null && !dockHidden,
                Modifier.align(if (dockAtTop) Alignment.TopCenter else Alignment.BottomCenter),
                enter = (if (dockAtTop) slideInVertically(tween(ms)) { -it } else slideInVertically(tween(ms)) { it }) + fadeIn(tween(ms)),
                exit = (if (dockAtTop) slideOutVertically(tween(180)) { -it } else slideOutVertically(tween(180)) { it }) + fadeOut(tween(180)),
            ) {
                OslerDock(dockItems, lastTop, onSelect = ::go, atTop = dockAtTop)
            }
            ToastOverlay(
                toast,
                Modifier.align(Alignment.BottomCenter).padding(bottom = if (top != null && !dockHidden && !dockAtTop) dockInset else 0.dp),
            )
        }
    }
}
