package com.osler.app

import android.app.Application
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.*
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

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    fun update(f: (AppSettings) -> AppSettings) {
        val next = f(settings.value)
        viewModelScope.launch { store.update(next) }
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
    const val Settings = "settings"
    const val Progress = "progress"
    const val Search = "search"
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

        val context = LocalContext.current
        // The catalog is warmed in the background so QBank, the shelf and the reader open fast.
        LaunchedEffect(Unit) { withContext(Dispatchers.IO) { PackCatalog.prewarm(context) } }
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

        val dockInset = DockHeight + DockBottomMargin + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val ms = if (settings.reduceMotion) 140 else 240
        fun openPack(row: com.osler.app.data.CatalogRow) {
            when (row.kind) {
                PackKind.Library -> nav.navigate("library/${row.pack.folderName}")
                PackKind.Flashcards -> nav.navigate("flashcards/${row.pack.folderName}")
                else -> nav.navigate("bank/${row.pack.folderName}")
            }
        }
        fun go(d: TopDest) = nav.navigate(d.route) { popUpTo(nav.graph.startDestinationId) { saveState = true }; launchSingleTop = true; restoreState = true }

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

        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            // Dock inset is applied only while a top-level destination is showing; secondary screens get 0.
            CompositionLocalProvider(LocalDockInset provides if (top != null) dockInset else androidx.compose.ui.unit.Dp(0f)) {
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
                        )
                    }
                    composable(TopDest.Library.route) {
                        LibraryHomeScreen(
                            onOpenPack = { row -> openPack(row) },
                            onReview = { tab -> nav.navigate("review/$tab") },
                            onImport = { nav.navigate(Routes.Import) },
                        )
                    }
                    composable(TopDest.QBank.route) {
                        QBankScreen(
                            { folder -> nav.navigate("bank/$folder") },
                            onReview = { nav.navigate("review/0") },
                            compact = settings.qbankStyle == 1,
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
                                        val questions = repo.questions(
                                            pack,
                                            subjectIds.takeIf { it.isNotEmpty() },
                                            systemIds.takeIf { it.isNotEmpty() },
                                        ).shuffled().take(count)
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
                        LibraryScreen(folder, { nav.popBackStack() }) { docId -> nav.navigate("reader/$folder/$docId") }
                    }
                    composable(Routes.Reader) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        val docId = entry.arguments?.getString("docId")?.toIntOrNull() ?: 0
                        ReaderScreen(folder, docId) { nav.popBackStack() }
                    }
                    composable(Routes.Drugs) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        DrugsScreen(
                            folder = folder,
                            onBack = { nav.popBackStack() },
                            onOpenDrug = { docId -> nav.navigate("drug/$folder/$docId") },
                            onOpenArticle = { docId -> nav.navigate("reader/$folder/$docId") },
                        )
                    }
                    composable(Routes.Drug) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        val docId = entry.arguments?.getString("docId")?.toIntOrNull() ?: 0
                        DrugMonographScreen(folder, docId) { nav.popBackStack() }
                    }
                    composable(Routes.Flashcards) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        FlashcardScreen(folder) { nav.popBackStack() }
                    }
                    composable(Routes.DueFlashcards) {
                        DueFlashcardsScreen(onBack = { nav.popBackStack() }) { folder, qid ->
                            startReview(folder, listOf(qid), "Question")
                        }
                    }
                    composable(TopDest.Tools.route) { ToolsScreen { nav.navigate("calc/$it") } }
                    composable(TopDest.More.route) {
                        MoreScreen(
                            onSettings = { nav.navigate(Routes.Settings) },
                            onModules = { nav.navigate(Routes.Modules) },
                            onImport = { nav.navigate(Routes.Import) },
                            onReview = { nav.navigate("review/0") },
                            onFlashcards = { nav.navigate(Routes.DueFlashcards) },
                            onOpenVisualDx = { nav.navigate("visualdx/$it") },
                            onOpenDrugs = { nav.navigate("drugs/$it") },
                            onSearch = { nav.navigate(Routes.Search) },
                            onProgress = { nav.navigate(Routes.Progress) },
                        )
                    }
                    composable(Routes.VisualDx) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        VisualDxScreen(folder) { nav.popBackStack() }
                    }
                    composable(Routes.Review) { entry ->
                        val tab = entry.arguments?.getString("tab")?.toIntOrNull() ?: 0
                        ReviewScreen(tab, { nav.popBackStack() }, ::startReview) { folder, docId -> nav.navigate("reader/$folder/$docId") }
                    }
                    composable(Routes.Settings) {
                        SettingsScreen(
                            settings,
                            { n -> vm.update { n } },
                            { nav.navigate(Routes.Import) },
                            { nav.navigate(Routes.Modules) },
                            onBack = { nav.popBackStack() },
                        )
                    }
                    composable(Routes.Modules) { ModulesScreen { nav.popBackStack() } }
                    composable(Routes.Progress) {
                        ProgressScreen(
                            onBack = { nav.popBackStack() },
                            onOpenBank = { folder -> nav.navigate("bank/$folder") },
                        )
                    }
                    composable(Routes.Search) {
                        SearchScreen(
                            onBack = { nav.popBackStack() },
                            onOpenQuestion = { folder, id, title -> startReview(folder, listOf(id), title) },
                            onOpenArticle = { folder, id -> nav.navigate("reader/$folder/$id") },
                            onOpenDrug = { folder, id -> nav.navigate("drug/$folder/$id") },
                        )
                    }
                    composable(Routes.Quiz) {
                        QuestionScreen(quiz, { nav.popBackStack() }) {
                            nav.navigate(Routes.Results) { popUpTo(Routes.Quiz) { inclusive = true } }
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
            AnimatedVisibility(top != null, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(ms)) { it } + fadeIn(tween(ms)), exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(180))) {
                OslerDock(lastTop, onSelect = ::go)
            }
        }
    }
}
