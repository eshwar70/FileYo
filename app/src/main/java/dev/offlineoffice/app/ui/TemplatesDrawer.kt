// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import dev.offlineoffice.app.doc.NewFile
import kotlinx.coroutines.launch

@Composable
internal fun TemplatesButton(open: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    IconButton(onClick = open, modifier = Modifier.semantics { contentDescription = "Templates" }) {
        Canvas(Modifier.size(24.dp)) {
            for (i in 1..3) {
                val y = size.height * i / 4
                drawLine(ink, Offset(3.dp.toPx(), y), Offset(size.width - 3.dp.toPx(), y),
                    strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
internal fun TemplatesDrawer(
    drawer: DrawerState, onCreate: (NewFile) -> Unit, onBlank: () -> Unit, content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    fun close() { scope.launch { drawer.close() } }
    // File swipes and editor gestures must keep the entire screen while the drawer is closed.
    ModalNavigationDrawer(drawerState = drawer, gesturesEnabled = drawer.isOpen, content = content, drawerContent = {
        ModalDrawerSheet(drawerState = drawer, drawerContainerColor = colors.surface,
            modifier = Modifier.width((androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * .86f).dp.coerceAtMost(360.dp))
                .then(if (drawer.isClosed) Modifier.clearAndSetSemantics {} else Modifier)) {
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, top = 12.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Templates", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = ::close) { Icon(Icons.Outlined.Close, "Close templates") }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Start a new file from a template.", Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                for (format in formats) {
                    Surface(onClick = { close(); onCreate(format.starter()) },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(19.dp),
                        color = if (LocalAmoled.current) androidx.compose.ui.graphics.Color(0xFF0A0E13) else colors.surfaceContainerLowest, border = BorderStroke(1.dp,colors.outlineVariant)) {
                        Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.width(89.dp).height(92.dp)) { TemplateArt(format) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(format.title, style = MaterialTheme.typography.titleMedium)
                                Text(format.type.extension.uppercase(), color = if(LocalDarkTheme.current) format.tint else format.ink,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            Canvas(Modifier.size(14.dp)) {
                                val ink = colors.onSurfaceVariant
                                val dx = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) -2.dp.toPx() else 2.dp.toPx()
                                for (i in listOf(-1, 1)) drawLine(ink, center - Offset(dx, 0f), center + Offset(dx, i * 5.dp.toPx()), 1.8.dp.toPx(), StrokeCap.Round)
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                FilledTonalButton(onClick = { close(); onBlank() },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 22.dp).heightIn(min = 56.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
                    shape = RoundedCornerShape(18.dp)) { Text("+", Modifier.clearAndSetSemantics { }); Spacer(Modifier.width(12.dp)); Text("Blank document") }
            }
        }
    })
}
