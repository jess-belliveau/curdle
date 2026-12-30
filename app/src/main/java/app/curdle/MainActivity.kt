package app.curdle

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import app.curdle.data.ThemeMode
import app.curdle.ui.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val mode by vm.prefs.mode.collectAsState()
            val theme by vm.prefs.theme.collectAsState()
            val dark = when (mode) {
                ThemeMode.System -> androidx.compose.foundation.isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            CurdleTheme(theme, dark) { CurdleApp(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        i?.getStringExtra(app.curdle.widget.Widgets.EXTRA_TAB)?.let { tab ->
            vm.openRequest.value = AppViewModel.OpenRequest(tab, i.getStringExtra(app.curdle.widget.Widgets.EXTRA_BAG))
            return
        }
        val text = when (i?.action) {
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> i.dataString
            else -> null
        } ?: return
        vm.importRecipe(text)
    }
}

private enum class Tab(val label: String) { Brews("Brews"), Stats("Stats"), Beans("Beans"), Gear("Gear"), Recipes("Recipes"), Debug("Debug") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurdleApp(vm: AppViewModel) {
    val tabs = remember { Tab.entries.filter { it != Tab.Debug || BuildConfig.DEBUG } }
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    val tab = tabs[pager.currentPage]
    val open by vm.openRequest.collectAsState()
    LaunchedEffect(open) {
        val req = open ?: return@LaunchedEffect
        tabs.indexOfFirst { it.name == req.tab }.takeIf { it >= 0 }?.let { pager.scrollToPage(it) }
        if (req.bagId == null) vm.openRequest.value = null // a bag request is cleared by the Beans screen once it opens the bag
    }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            val r = snack.showSnackbar(m.text, actionLabel = m.undoLabel, duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) m.undo?.invoke()
        }
    }

    var settings by remember { mutableStateOf(false) }
    if (settings) SettingsDialog(vm.prefs) { settings = false }
    var syncing by remember { mutableStateOf(false) }
    if (syncing) SyncDialog(vm) { syncing = false }
    val sync by vm.sync.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                // Tap the app name for appearance settings.
                title = {
                    Text("Curdle", Modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = "Appearance") { settings = true }
                        .padding(horizontal = 6.dp, vertical = 2.dp))
                },
                actions = {
                    IconButton(onClick = { syncing = true }) {
                        if (sync is SyncState.Working) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.Sync, "Sync scale")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { scope.launch { pager.animateScrollToPage(i) } }, label = { Text(t.label) }, alwaysShowLabel = false,
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.Brews -> Icons.Filled.Scale
                                    Tab.Stats -> Icons.Filled.BarChart
                                    Tab.Beans -> Icons.Filled.Coffee
                                    Tab.Gear -> Icons.Filled.Build
                                    Tab.Recipes -> Icons.Filled.MenuBook
                                    Tab.Debug -> Icons.Filled.BugReport
                                }, null,
                            )
                        },
                    )
                }
            }
        },
    ) { pad ->
        // Swipe left/right anywhere to change tab. Brew cards keep their own swipe (favourite/archive).
        HorizontalPager(pager, Modifier.padding(pad).fillMaxSize(), key = { tabs[it].name }) { page ->
            val m = Modifier.fillMaxSize()
            when (tabs[page]) {
                Tab.Brews -> BrewsScreen(vm, m)
                Tab.Stats -> StatsScreen(vm, m)
                Tab.Beans -> BeansScreen(vm, m)
                Tab.Gear -> GearScreen(vm, m)
                Tab.Recipes -> RecipesScreen(vm, m)
                Tab.Debug -> DebugScreen(vm, m)
            }
        }
    }
}
