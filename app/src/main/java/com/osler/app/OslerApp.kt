package com.osler.app

import android.app.Application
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
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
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
    const val Quiz = "quiz"
    const val Results = "results"
    const val Calc = "calc/{id}"
    const val Import = "import"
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
        // Re-count installed packs whenever the destination changes (an import lands here too),
        // off the main thread so a large shelf never stutters the transition.
        val packCount by produceState(0, route) {
            value = withContext(Dispatchers.IO) { PackStore(context).installedPacks().size }
        }
        val quiz = remember { QuizSession() }
        val scope = rememberCoroutineScope()

        val dockInset = DockHeight + DockBottomMargin + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val ms = if (settings.reduceMotion) 140 else 240
        fun go(d: TopDest) = nav.navigate(d.route) { popUpTo(nav.graph.startDestinationId) { saveState = true }; launchSingleTop = true; restoreState = true }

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
                            onOpenPack = { folder -> nav.navigate("bank/$folder") },
                            onImport = { nav.navigate(Routes.Import) },
                            onOpenBank = { go(TopDest.QBank) },
                        )
                    }
                    composable(TopDest.QBank.route) { QBankScreen({ folder -> nav.navigate("bank/$folder") }, { nav.navigate(Routes.Import) }) }
                    composable(Routes.Bank) { entry ->
                        val folder = entry.arguments?.getString("folder").orEmpty()
                        SubjectsScreen(folder, { nav.popBackStack() }) { packFolder, subjectId, systemId ->
                            // Navigate first and load the pack off the main thread: a large pack
                            // (thousands of questions) must never block the UI.
                            val token = quiz.beginLoading(packFolder, "Questions")
                            nav.navigate(Routes.Quiz)
                            scope.launch {
                                val loaded = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val pack = PackStore(context).find(packFolder)
                                            ?: error("This pack isn't installed any more.")
                                        val repo = PackRepository(context)
                                        val subject = if (subjectId >= 0) repo.subjects(pack).firstOrNull { it.id == subjectId } else null
                                        val system = if (systemId >= 0) repo.systems(pack).firstOrNull { it.id == systemId } else null
                                        val questions = repo.questions(
                                            pack,
                                            subjectId.takeIf { it >= 0 },
                                            systemId.takeIf { it >= 0 },
                                        )
                                        (subject?.name ?: system?.name ?: pack.title) to questions
                                    }
                                }
                                loaded.onSuccess { (title, questions) -> quiz.load(token, title, questions) }
                                    .onFailure { quiz.fail(token, it.message ?: "The pack couldn't be read.") }
                            }
                        }
                    }
                    composable(TopDest.Tools.route) { ToolsScreen { nav.navigate("calc/$it") } }
                    composable(TopDest.Settings.route) { SettingsScreen(settings, { n -> vm.update { n } }, { nav.navigate(Routes.Import) }) }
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
                        ImportScreen({ nav.popBackStack() }, { nav.popBackStack(); go(TopDest.QBank) })
                    }
                }
            }
            AnimatedVisibility(top != null, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(ms)) { it } + fadeIn(tween(ms)), exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(180))) {
                OslerDock(lastTop, if (packCount > 0) mapOf(TopDest.QBank to packCount) else emptyMap(), onSelect = ::go, onQuickStart = { nav.navigate(Routes.Import) })
            }
        }
    }
}
