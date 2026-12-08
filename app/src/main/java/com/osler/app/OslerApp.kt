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
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import com.osler.app.data.SettingsStore
import com.osler.app.ui.components.*
import com.osler.app.ui.screens.*
import com.osler.app.ui.theme.*
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    fun update(f: (AppSettings) -> AppSettings) {
        val next = f(settings.value)
        viewModelScope.launch { store.update(next) }
    }
}

private object R { const val Question = "question"; const val Results = "results"; const val Calc = "calc/{id}"; const val Subjects = "subjects/{id}"; const val Import = "import" }

@Composable
fun OslerApp(vm: AppViewModel = viewModel()) {
    val settings by vm.settings.collectAsState()
    OslerTheme(settings) {
        val nav = rememberNavController()
        val route = nav.currentBackStackEntryAsState().value?.destination?.route
        val top = TopDest.entries.firstOrNull { it.route == route }
        var lastTop by remember { mutableStateOf(TopDest.Shelf) }
        if (top != null) lastTop = top

        val dockInset = DockHeight + DockBottomMargin + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val ms = if (settings.reduceMotion) 140 else 240
        fun go(d: TopDest) = nav.navigate(d.route) { popUpTo(nav.graph.startDestinationId) { saveState = true }; launchSingleTop = true; restoreState = true }

        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            // Dock inset is applied only while a top-level destination is showing; secondary screens get 0.
            CompositionLocalProvider(LocalDockInset provides if (top != null) dockInset else androidx.compose.ui.unit.Dp.Zero) {
                NavHost(nav, TopDest.Shelf.route, Modifier.fillMaxSize(),
                    enterTransition = { fadeIn(tween(ms)) + if (settings.reduceMotion) EnterTransition.None else slideInHorizontally(tween(ms)) { it / 12 } },
                    exitTransition = { fadeOut(tween(180)) },
                    popEnterTransition = { fadeIn(tween(ms)) },
                    popExitTransition = { fadeOut(tween(180)) + if (settings.reduceMotion) ExitTransition.None else slideOutHorizontally(tween(180)) { it / 12 } }) {
                    composable(TopDest.Shelf.route) { ShelfScreen({ nav.navigate(R.Question) }, { nav.navigate(R.Import) }, { go(TopDest.QBank) }) }
                    composable(TopDest.QBank.route) { QBankScreen({ nav.navigate("subjects/$it") }, { nav.navigate(R.Question) }) }
                    composable(R.Subjects) { SubjectsScreen(it.arguments?.getString("id").orEmpty(), { nav.popBackStack() }) { nav.navigate(R.Question) } }
                    composable(TopDest.Tools.route) { ToolsScreen { nav.navigate("calc/$it") } }
                    composable(TopDest.Settings.route) { SettingsScreen(settings, { n -> vm.update { n } }, { nav.navigate(R.Import) }) }
                    composable(R.Question) { QuestionScreen({ nav.popBackStack() }, { nav.navigate(R.Results) { popUpTo(R.Question) { inclusive = true } } }) }
                    composable(R.Results) { ResultsScreen({ nav.popBackStack(TopDest.QBank.route, false) }, { nav.popBackStack() }) }
                    composable(R.Calc) { CalculatorScreen(it.arguments?.getString("id").orEmpty()) { nav.popBackStack() } }
                    composable(R.Import) { ImportScreen({ nav.popBackStack() }, { nav.popBackStack(); go(TopDest.QBank) }) }
                }
            }
            AnimatedVisibility(top != null, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(ms)) { it } + fadeIn(tween(ms)), exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(180))) {
                OslerDock(lastTop, mapOf(TopDest.QBank to 12), ::go)
            }
        }
    }
}
