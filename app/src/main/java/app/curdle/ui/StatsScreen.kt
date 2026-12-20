package app.curdle.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.curdle.AppViewModel
import app.curdle.data.StatsCalc
import app.curdle.data.StatsRange
import java.time.ZoneId

@Composable
fun StatsScreen(vm: AppViewModel, modifier: Modifier) {
    val data by vm.data.collectAsStateWithLifecycle()
    var range by rememberSaveable { mutableStateOf(StatsRange.D30) }
    var sharing by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val visible = remember(data.brews) { data.brews.filterNot { it.hidden } }
    val st = remember(visible, data.bags, range) { StatsCalc.compute(visible, data.bags, range, System.currentTimeMillis(), ZoneId.systemDefault()) }
    if (sharing) ShareImageDialog("Share stats card", vm.prefs, "curdle-stats.png", render = { StatsCard.render(ctx, st, range, it) }, onDone = { sharing = false })

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatsRange.entries.forEach { r -> FilterChip(range == r, { range = r }, label = { Text(r.label) }) }
                if (visible.isNotEmpty()) AssistChip(onClick = { sharing = true }, label = { Text("Share") },
                    leadingIcon = { Icon(Icons.Filled.Share, null, Modifier.size(18.dp)) })
            }
        }
        if (visible.isEmpty()) { item { Text("No brews yet. Sync your scale or add a brew to see stats.", color = MaterialTheme.colorScheme.onSurfaceVariant) }; return@LazyColumn }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Stat("brews", st.brews.toString(), Modifier.weight(1f))
                        Stat("coffee used", if (st.coffeeG >= 1000) "${"%.2f".format(st.coffeeG / 1000)} kg" else "${st.coffeeG.toInt()} g", Modifier.weight(1f))
                        Stat("avg rating", st.avgRating?.let { "%.1f ★".format(it) } ?: "—", Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Stat("avg ratio", st.avgRatio?.let { "1:${"%.1f".format(it)}" } ?: "—", Modifier.weight(1f))
                        Stat("avg time", if (st.avgSeconds > 0) mmssSec(st.avgSeconds) else "—", Modifier.weight(1f))
                        Stat("total yield", if (st.yieldG >= 1000) "${"%.1f".format(st.yieldG / 1000)} L" else "${st.yieldG.toInt()} g", Modifier.weight(1f))
                    }
                    if (st.undated > 0) Text("${st.undated} brew${if (st.undated == 1) "" else "s"} without a date count in totals but not in the chart or streaks.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp).fillMaxWidth()) {
                    Stat("current streak", "${st.currentStreak} day${if (st.currentStreak == 1) "" else "s"}", Modifier.weight(1f))
                    Stat("longest streak", "${st.longestStreak} day${if (st.longestStreak == 1) "" else "s"}", Modifier.weight(1f))
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Brews per ${st.bucketUnit}", style = MaterialTheme.typography.titleSmall)
                    if (st.buckets.all { it.count == 0 }) Text("No dated brews in this range.", style = MaterialTheme.typography.bodySmall)
                    else {
                        BarChart(st.buckets.map { it.count })
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(st.buckets.first().label, style = MaterialTheme.typography.labelSmall)
                            Text("max ${st.buckets.maxOf { it.count }}", style = MaterialTheme.typography.labelSmall)
                            Text(st.buckets.last().label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        if (st.modes.isNotEmpty()) item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("By method", style = MaterialTheme.typography.titleSmall)
                    st.modes.forEach { m ->
                        Text("${m.mode.replaceFirstChar { it.uppercase() }} · ${m.count} brew${if (m.count == 1) "" else "s"}" +
                            (m.avgRatio?.let { " · avg 1:${"%.1f".format(it)}" } ?: "") + (if (m.avgSeconds > 0) " · avg ${mmssSec(m.avgSeconds)}" else ""))
                    }
                }
            }
        }
        if (st.bags.isNotEmpty()) {
            item { Text("Beans", style = MaterialTheme.typography.titleSmall) }
            items(st.bags, key = { "b-" + it.name }) { b ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(b.name, style = MaterialTheme.typography.titleMedium)
                        Text("${b.brews} brew${if (b.brews == 1) "" else "s"} · ${b.gramsUsed.toInt()} g used" +
                            (b.avgRating?.let { " · avg ${"%.1f".format(it)} ★" } ?: ""), style = MaterialTheme.typography.bodySmall)
                        if (b.gramsLeft > 0) Text("${b.gramsLeft} g left" + (b.daysLeft?.let { " · about $it day${if (it == 1) "" else "s"} at your last-30-day pace" } ?: ""),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
