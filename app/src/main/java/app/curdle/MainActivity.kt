package app.curdle

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.curdle.data.ThemeMode
import app.curdle.ui.*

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
    var tab by remember { mutableStateOf(Tab.Brews) }
    val open by vm.openRequest.collectAsState()
    LaunchedEffect(open) {
        val req = open ?: return@LaunchedEffect
        Tab.entries.firstOrNull { it.name == req.tab }?.let { tab = it }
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
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Curdle") },
                actions = { IconButton(onClick = { settings = true }) { Icon(Icons.Filled.Palette, "Appearance") } },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar {
                Tab.entries.filter { it != Tab.Debug || BuildConfig.DEBUG }.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { tab = t }, label = { Text(t.label) }, alwaysShowLabel = false,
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
        val m = Modifier.padding(pad)
        when (tab) {
            Tab.Brews -> BrewsScreen(vm, m)
            Tab.Stats -> StatsScreen(vm, m)
            Tab.Beans -> BeansScreen(vm, m)
            Tab.Gear -> GearScreen(vm, m)
            Tab.Recipes -> RecipesScreen(vm, m)
            Tab.Debug -> DebugScreen(vm, m)
        }
    }
}
