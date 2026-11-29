package com.v2ray.ang.ui.compose

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager

data class LayoutEntry(val id: String, val labelRes: Int, val content: @Composable () -> Unit, val customLabel: String? = null)

/** Display-only order: preference values and operational data are never moved. */
@Composable
fun EditableMenuLayout(storageKey: String, entries: List<LayoutEntry>) {
    val defaults = entries.map { it.id }
    var order by remember(storageKey) {
        mutableStateOf(MenuLayoutOrder.resolve(defaults, MmkvManager.decodeSettingsString(storageKey)))
    }
    var editing by remember(storageKey) { mutableStateOf(false) }
    var failed by remember(storageKey) { mutableStateOf(false) }
    fun save(items: List<String>) {
        if (MmkvManager.encodeSettings(storageKey, MenuLayoutOrder.encode(items))) {
            order = items
            failed = false
        } else failed = true
    }
    val move by rememberUpdatedState<(String, Int) -> Unit>({ id, direction ->
        save(MenuLayoutOrder.move(MenuLayoutOrder.resolve(defaults, MenuLayoutOrder.encode(order)), id, direction))
    })
    val visible = MenuLayoutOrder.resolve(defaults, MenuLayoutOrder.encode(order))
    Column {
        TextButton(onClick = { editing = !editing }) {
            Text(stringResource(if (editing) R.string.menu_layout_done else R.string.menu_layout_title))
        }
        if (editing) {
            Text(stringResource(R.string.menu_layout_drag), Modifier.padding(horizontal = 16.dp))
            TextButton(onClick = { save(defaults) }) { Text(stringResource(R.string.menu_layout_reset)) }
        }
        if (failed) Text(stringResource(R.string.menu_layout_save_error))
        visible.forEach { id ->
            val entry = entries.firstOrNull { it.id == id } ?: return@forEach
            key(id) {
                if (!editing) {
                    entry.content()
                } else {
                    val up = stringResource(R.string.menu_layout_up)
                    val down = stringResource(R.string.menu_layout_down)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "↕ " + (entry.customLabel ?: stringResource(entry.labelRes)),
                            Modifier.weight(1f).padding(12.dp).pointerInput(id) {
                                var dy = 0f
                                val step = 48.dp.toPx()
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { dy = 0f },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dy += amount.y
                                        if (dy >= step) { move(id, 1); dy = 0f }
                                        else if (dy <= -step) { move(id, -1); dy = 0f }
                                    }
                                )
                            }
                        )
                        TextButton(onClick = { move(id, -1) }, enabled = visible.firstOrNull() != id,
                            modifier = Modifier.semantics { contentDescription = up }) { Text("↑") }
                        TextButton(onClick = { move(id, 1) }, enabled = visible.lastOrNull() != id,
                            modifier = Modifier.semantics { contentDescription = down }) { Text("↓") }
                    }
                }
            }
        }
    }
}
