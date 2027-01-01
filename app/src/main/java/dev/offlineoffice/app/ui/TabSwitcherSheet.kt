// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.offlineoffice.app.data.TabEntity

/** Phone-sized document switcher: every open tab with type, unsaved marker and close. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabSwitcherSheet(
    tabs: List<TabEntity>,
    activeId: String?,
    onSelect: (String) -> Unit,
    onClose: (TabEntity) -> Unit,
    onMove: (String, Int) -> Unit,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val showFilter = tabs.size > 5
    val terms = if (showFilter) query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() } else emptyList()
    val isFiltering = showFilter && terms.isNotEmpty()
    val displayedTabs = if (isFiltering) {
        tabs.filter { tab -> terms.all { term -> tab.displayName.contains(term, ignoreCase = true) } }
    } else {
        tabs
    }

    val colors = MaterialTheme.colorScheme
    val amoled = LocalAmoled.current
    val dark = LocalDarkTheme.current
    val sheetBg = if (amoled) Color(0xff0A0E13) else colors.surfaceContainerLow

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = sheetBg,
        contentColor = colors.onSurface,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Open documents (${tabs.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpen) {
                Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Open")
            }
        }
        if (showFilter) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                placeholder = { Text("Search open documents") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = if (query.isNotEmpty()) {
                    { IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Clear, "Clear") } }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(displayedTabs, key = { _, t -> t.id }) { index, tab ->
                val isActive = tab.id == activeId
                val format = formats.find { it.kind == tab.kind }
                val iconTint = if (dark) format?.tint ?: colors.primary else format?.ink ?: colors.primary
                val cardBg = if (isActive) {
                    colors.primaryContainer
                } else if (amoled) {
                    Color(0xff0E1319)
                } else {
                    colors.surfaceContainerLowest
                }
                val cardBorder = if (isActive) {
                    colors.primary
                } else {
                    colors.outlineVariant
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onSelect(tab.id) }
                            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(
                                    iconTint.copy(alpha = if (dark) 0.18f else 0.12f),
                                    RoundedCornerShape(12.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(tab.kind.icon, null, modifier = Modifier.size(20.dp), tint = iconTint)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                tab.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isActive) colors.onPrimaryContainer else colors.onSurface,
                            )
                            if (tab.dirty) {
                                Surface(
                                    shape = CircleShape,
                                    color = colors.errorContainer,
                                ) {
                                    Text(
                                        "Unsaved changes",
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onErrorContainer,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!isFiltering) {
                                if (index > 0) {
                                    IconButton(onClick = { onMove(tab.id, index - 1) }) {
                                        Icon(Icons.Outlined.KeyboardArrowUp, "Move up")
                                    }
                                }
                                if (index < tabs.lastIndex) {
                                    IconButton(onClick = { onMove(tab.id, index + 1) }) {
                                        Icon(Icons.Outlined.KeyboardArrowDown, "Move down")
                                    }
                                }
                            }
                            IconButton(onClick = { onClose(tab) }) {
                                Icon(Icons.Outlined.Close, "Close ${tab.displayName}")
                            }
                        }
                    }
                }
            }
        }
    }
}
