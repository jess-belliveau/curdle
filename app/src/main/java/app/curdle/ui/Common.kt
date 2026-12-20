package app.curdle.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

fun fmtG(g: Float) = "%.1f".format(g)
fun mmssSec(s: Int) = "%d:%02d".format(s / 60, s % 60)
fun dateStr(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

@Composable
fun Stars(rating: Int, onChange: ((Int) -> Unit)? = null) {
    Row {
        for (i in 1..5) {
            val icon = if (i <= rating) Icons.Filled.Star else Icons.Filled.StarBorder
            if (onChange != null) IconButton(onClick = { onChange(if (rating == i) 0 else i) }) { Icon(icon, "$i stars") }
            else Icon(icon, null, Modifier.size(16.dp))
        }
    }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Empty(text: String) = Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
