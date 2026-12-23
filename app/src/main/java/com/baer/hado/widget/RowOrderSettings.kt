package com.baer.hado.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.baer.hado.R
import com.baer.hado.ui.components.SettingsDivider
import com.baer.hado.ui.components.SettingsGroup
import com.baer.hado.ui.components.settingsListItemColors
import com.baer.hado.widget.WidgetSettings.RowElement

/**
 * Widget settings group "Row elements": the left-to-right order of an item row's parts. A sample row shows the
 * result; each element moves with its arrows or by holding its handle and dragging.
 */
@Composable
fun RowOrderGroup(order: List<RowElement>, onOrderChange: (List<RowElement>) -> Unit) {
    val current by rememberUpdatedState(order)
    val changeOrder by rememberUpdatedState(onOrderChange)

    SettingsGroup(title = stringResource(R.string.settings_a5_group_row)) {
        Text(
            text = stringResource(R.string.settings_a5_row_order_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
        )
        RowOrderPreview(order)
        SettingsDivider(inset = false)

        val haptic = LocalHapticFeedback.current
        val fallbackRowHeightPx = with(LocalDensity.current) { 64.dp.toPx() }
        var rowHeightPx by remember { mutableFloatStateOf(fallbackRowHeightPx) }
        var draggedIndex by remember { mutableIntStateOf(-1) }
        var dragTargetIndex by remember { mutableIntStateOf(-1) }
        var dragOffsetY by remember { mutableFloatStateOf(0f) }

        order.forEachIndexed { index, element ->
            key(element) {
                val isDragging = draggedIndex == index
                // Rows between the dragged one and its target slide over to show where it will land.
                val visualShift = when {
                    draggedIndex < 0 -> 0f
                    isDragging -> dragOffsetY
                    draggedIndex < dragTargetIndex ->
                        if (index in (draggedIndex + 1)..dragTargetIndex) -rowHeightPx else 0f
                    draggedIndex > dragTargetIndex ->
                        if (index in dragTargetIndex until draggedIndex) rowHeightPx else 0f
                    else -> 0f
                }
                val label = stringResource(element.labelResId)
                ListItem(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coordinates ->
                            if (coordinates.size.height > 0) rowHeightPx = coordinates.size.height.toFloat()
                        }
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = visualShift
                            if (isDragging) {
                                shadowElevation = 8f
                                scaleX = 1.02f
                                scaleY = 1.02f
                            }
                        },
                    headlineContent = { Text(label) },
                    supportingContent = { Text(stringResource(rowElementHint(element))) },
                    leadingContent = {
                        Icon(
                            Icons.Default.DragIndicator,
                            contentDescription = stringResource(R.string.cd_drag_reorder),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(40.dp)
                                .pointerInput(element, index) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggedIndex = index
                                            dragTargetIndex = index
                                            dragOffsetY = 0f
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            if (draggedIndex == index) {
                                                dragOffsetY += dragAmount.y
                                                val rawTarget = (index + dragOffsetY / rowHeightPx + 0.5f).toInt()
                                                dragTargetIndex = rawTarget.coerceIn(0, current.lastIndex)
                                            }
                                        },
                                        onDragEnd = {
                                            val from = draggedIndex
                                            val to = dragTargetIndex
                                            draggedIndex = -1
                                            dragTargetIndex = -1
                                            dragOffsetY = 0f
                                            if (from >= 0 && to != from) changeOrder(RowElement.move(current, from, to))
                                        },
                                        onDragCancel = {
                                            draggedIndex = -1
                                            dragTargetIndex = -1
                                            dragOffsetY = 0f
                                        }
                                    )
                                }
                                .padding(8.dp)
                        )
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { changeOrder(RowElement.move(current, index, index - 1)) },
                                enabled = index > 0
                            ) {
                                Icon(
                                    Icons.Filled.KeyboardArrowUp,
                                    contentDescription = stringResource(R.string.settings_a5_row_move_up, label)
                                )
                            }
                            IconButton(
                                onClick = { changeOrder(RowElement.move(current, index, index + 1)) },
                                enabled = index < order.lastIndex
                            ) {
                                Icon(
                                    Icons.Filled.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.settings_a5_row_move_down, label)
                                )
                            }
                        }
                    },
                    colors = if (isDragging) {
                        ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                    } else {
                        settingsListItemColors()
                    }
                )
            }
        }

        SettingsDivider(inset = false)
        TextButton(
            onClick = { onOrderChange(RowElement.DEFAULT_ORDER) },
            enabled = order != RowElement.DEFAULT_ORDER,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(stringResource(R.string.settings_a5_row_reset))
        }
    }
}

private fun rowElementHint(element: RowElement): Int = when (element) {
    RowElement.CHECKBOX -> R.string.settings_a5_row_checkbox_desc
    RowElement.CATEGORY_ICON -> R.string.settings_a5_row_category_icon_desc
    RowElement.HIGH_LABEL -> R.string.settings_a5_row_high_label_desc
    RowElement.TITLE -> R.string.settings_a5_row_title_desc
    RowElement.DUE -> R.string.settings_a5_row_due_desc
}

/** A sample item drawn in [order], with the same spacing rules as the widget row. */
@Composable
private fun RowOrderPreview(order: List<RowElement>) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            order.forEach { element ->
                when (element) {
                    RowElement.CHECKBOX -> Icon(
                        Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    RowElement.CATEGORY_ICON -> Icon(
                        Icons.Outlined.Category,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    RowElement.HIGH_LABEL -> Box(
                        modifier = Modifier
                            .background(Color(0xFFD32F2F), RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.priority_high),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    RowElement.TITLE -> Text(
                        text = stringResource(R.string.settings_a5_row_preview_title),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    RowElement.DUE -> Text(
                        text = stringResource(R.string.settings_a5_row_preview_due),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
