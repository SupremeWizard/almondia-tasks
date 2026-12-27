package com.baer.hado.widget

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LooksOne
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.MoveToInbox
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.baer.hado.R
import com.baer.hado.feed.FeedTextSize
import com.baer.hado.feed.MoneyLook
import com.baer.hado.feed.MoneyPart
import com.baer.hado.feed.PeopleLook
import com.baer.hado.ui.components.SettingsChoiceRow
import com.baer.hado.ui.components.SettingsDivider
import com.baer.hado.ui.components.SettingsGroup
import com.baer.hado.ui.components.SettingsRowIcon
import com.baer.hado.ui.components.SettingsSegmentedRow
import com.baer.hado.ui.components.SettingsSliderRow
import com.baer.hado.ui.components.SettingsSwitchRow
import com.baer.hado.ui.components.settingsHighlight
import com.baer.hado.ui.components.settingsListItemColors
import com.baer.hado.ui.settings.ThemeRow
import kotlin.math.roundToInt

/*
 * The People and Money widgets' own settings pages: what each shows, in what order, and how it looks. Every row
 * here has a line in SettingsIndex, so search finds it.
 */

/** "All", or the number itself. */
@Composable
private fun countLabel(count: Int): String =
    if (count <= 0) stringResource(R.string.feed_count_all) else count.toString()

/** People: which lines each person gets, and how many people and lines. */
@Composable
internal fun PeopleContentPage(look: PeopleLook, onChange: (PeopleLook) -> Unit) {
    SettingsGroup(title = stringResource(R.string.people_set_lines)) {
        SettingsSwitchRow(
            title = stringResource(R.string.people_set_ask),
            icon = Icons.Outlined.ChatBubbleOutline,
            checked = look.ask,
            onCheckedChange = { onChange(look.copy(ask = it)) }
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.people_set_owe),
            icon = Icons.AutoMirrored.Outlined.ArrowForward,
            checked = look.owe,
            onCheckedChange = { onChange(look.copy(owe = it)) }
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.people_set_reply),
            icon = Icons.Outlined.Mail,
            checked = look.reply,
            onCheckedChange = { onChange(look.copy(reply = it)) }
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.people_set_know),
            icon = Icons.Outlined.Info,
            checked = look.know,
            onCheckedChange = { onChange(look.copy(know = it)) }
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.people_set_private),
            summary = stringResource(R.string.people_set_private_desc),
            icon = Icons.Outlined.Lock,
            checked = look.privateCount,
            onCheckedChange = { onChange(look.copy(privateCount = it)) }
        )
    }
    SettingsGroup(title = stringResource(R.string.people_set_amount)) {
        SettingsChoiceRow(
            title = stringResource(R.string.people_set_max_people),
            icon = Icons.Outlined.Groups,
            options = listOf(0, 3, 5, 8),
            selected = look.maxPeople,
            optionLabel = { countLabel(it) },
            onSelected = { onChange(look.copy(maxPeople = it)) }
        )
        SettingsDivider()
        SettingsChoiceRow(
            title = stringResource(R.string.people_set_max_lines),
            icon = Icons.Outlined.FormatListNumbered,
            options = listOf(0, 2, 3, 5),
            selected = look.maxLines,
            optionLabel = { countLabel(it) },
            onSelected = { onChange(look.copy(maxLines = it)) }
        )
    }
}

/** What every widget's Look page starts with: the theme, the text size, and how solid the backdrop is. */
@Composable
internal fun <T> WidgetDisplayGroup(
    textSizes: List<T>,
    textSize: T,
    textSizeLabel: @Composable (T) -> String,
    onTextSize: (T) -> Unit,
    background: Float,
    onBackground: (Float) -> Unit
) {
    SettingsGroup(title = stringResource(R.string.feed_display)) {
        ThemeRow(summary = stringResource(R.string.settings_theme_everywhere))
        SettingsDivider()
        SettingsSegmentedRow(
            title = stringResource(R.string.section_font_size),
            icon = Icons.Outlined.FormatSize,
            options = textSizes,
            selected = textSize,
            optionLabel = textSizeLabel,
            onSelected = onTextSize
        )
        SettingsDivider()
        SettingsSliderRow(
            title = stringResource(R.string.section_bg_opacity),
            icon = Icons.Outlined.Opacity,
            value = background,
            // In tenths, so a drag saves and redraws a few times, not hundreds.
            onValueChange = { value ->
                val tenths = (value * 10).roundToInt() / 10f
                if (tenths != background) onBackground(tenths)
            },
            valueRange = 0.0f..1.0f,
            steps = 9,
            valueText = "${(background * 100).roundToInt()}%"
        )
    }
}

/** The Look group of People and Money. */
@Composable
internal fun FeedDisplayGroup(
    textSize: FeedTextSize,
    background: Float,
    onTextSize: (FeedTextSize) -> Unit,
    onBackground: (Float) -> Unit
) = WidgetDisplayGroup(
    textSizes = FeedTextSize.entries,
    textSize = textSize,
    textSizeLabel = {
        stringResource(
            when (it) {
                FeedTextSize.SMALL -> R.string.font_small
                FeedTextSize.MEDIUM -> R.string.font_medium
                FeedTextSize.LARGE -> R.string.font_large
            }
        )
    },
    onTextSize = onTextSize,
    background = background,
    onBackground = onBackground
)

internal val MoneyPart.tabIcon: ImageVector
    get() = when (this) {
        MoneyPart.HOME -> Icons.Outlined.Home
        MoneyPart.WORTH -> Icons.AutoMirrored.Outlined.TrendingUp
        MoneyPart.PORTFOLIO -> Icons.Outlined.PieChart
        MoneyPart.CARDS -> Icons.Outlined.CreditCard
    }

internal val MoneyPart.tabName: Int
    get() = when (this) {
        MoneyPart.HOME -> R.string.money_home
        MoneyPart.WORTH -> R.string.money_net_worth
        MoneyPart.PORTFOLIO -> R.string.money_portfolio
        MoneyPart.CARDS -> R.string.money_cards
    }

/**
 * Money: which tabs the widget has, their order, and the one it shows first. Tabs that Money itself keeps from
 * this person ([keptByMoney]) are not listed: no setting here can bring them back. [onChange]'s flag says the
 * first tab changed, so the widgets should go back to it.
 */
@Composable
internal fun MoneyTabsGroups(look: MoneyLook, keptByMoney: Set<MoneyPart>, onChange: (MoneyLook, Boolean) -> Unit) {
    val listed = look.fullOrder.filter { it !in keptByMoney }
    val on = listed.filter { it !in look.off }
    // The order is changed among the tabs listed here; the ones Money keeps back trail behind, unseen.
    fun move(from: Int, to: Int) {
        val parts = listed.toMutableList()
        parts.add(to, parts.removeAt(from))
        onChange(look.copy(order = parts + look.fullOrder.filter { it in keptByMoney }), false)
    }

    SettingsGroup(title = stringResource(R.string.money_set_tabs)) {
        Text(
            text = stringResource(R.string.money_set_tabs_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
        )
        ReorderColumn(items = listed, onMove = { from, to -> move(from, to) }) { index, part, handle ->
            val name = stringResource(part.tabName)
            val shown = part !in look.off
            ListItem(
                modifier = Modifier.settingsHighlight(name).fillMaxWidth(),
                headlineContent = { Text(name) },
                leadingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.DragIndicator,
                            contentDescription = stringResource(R.string.cd_drag_reorder),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = handle.size(36.dp).padding(6.dp)
                        )
                        SettingsRowIcon(part.tabIcon)
                    }
                },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(enabled = index > 0, onClick = { move(index, index - 1) }) {
                            Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = stringResource(R.string.money_set_move_up, name))
                        }
                        IconButton(enabled = index < listed.lastIndex, onClick = { move(index, index + 1) }) {
                            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = stringResource(R.string.money_set_move_down, name))
                        }
                        Switch(
                            checked = shown,
                            // The last tab stays: a widget with none would be empty.
                            enabled = !shown || on.size > 1,
                            onCheckedChange = { onChange(look.copy(off = if (it) look.off - part else look.off + part), false) }
                        )
                    }
                },
                colors = settingsListItemColors()
            )
        }
    }
    SettingsGroup(title = stringResource(R.string.money_set_opens)) {
        SettingsChoiceRow(
            title = stringResource(R.string.money_set_first),
            icon = Icons.Outlined.LooksOne,
            options = listOf<MoneyPart?>(null) + on,
            selected = look.first?.takeIf { it in on },
            optionLabel = { if (it == null) stringResource(R.string.money_set_first_auto) else stringResource(it.tabName) },
            onSelected = { onChange(look.copy(first = it), true) }
        )
    }
}

/** Money: the sections of the Home view, and how far ahead Coming up looks. */
@Composable
internal fun MoneyHomeGroup(look: MoneyLook, onChange: (MoneyLook) -> Unit) {
    SettingsGroup(title = stringResource(R.string.money_set_sections)) {
        SettingsSwitchRow(
            title = stringResource(R.string.money_home_transfers),
            icon = Icons.Outlined.SwapHoriz,
            checked = look.transfers,
            onCheckedChange = { onChange(look.copy(transfers = it)) }
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.money_home_on_the_way),
            icon = Icons.Outlined.MoveToInbox,
            checked = look.onTheWay,
            onCheckedChange = { onChange(look.copy(onTheWay = it)) }
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.money_checks),
            icon = Icons.Outlined.Payments,
            checked = look.checks,
            onCheckedChange = { onChange(look.copy(checks = it)) }
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.money_home_coming),
            icon = Icons.Outlined.CalendarMonth,
            checked = look.coming,
            onCheckedChange = { onChange(look.copy(coming = it)) }
        )
        SettingsDivider()
        SettingsChoiceRow(
            title = stringResource(R.string.money_set_days),
            icon = Icons.Outlined.DateRange,
            options = listOf(0, 7, 14, 30),
            selected = look.comingDays,
            optionLabel = {
                if (it <= 0) stringResource(R.string.money_set_days_all) else stringResource(R.string.money_set_days_n, it)
            },
            onSelected = { onChange(look.copy(comingDays = it)) },
            enabled = look.coming
        )
    }
}

/** Money: the buttons under the checking account. */
@Composable
internal fun MoneyActionsPage(look: MoneyLook, onChange: (MoneyLook) -> Unit) {
    SettingsGroup(title = stringResource(R.string.settings_group_buttons)) {
        SettingsSwitchRow(
            title = stringResource(R.string.money_set_check_buttons),
            summary = stringResource(R.string.money_set_check_buttons_desc),
            icon = Icons.Outlined.AddAPhoto,
            checked = look.checkButtons,
            onCheckedChange = { onChange(look.copy(checkButtons = it)) }
        )
    }
}

/**
 * Rows that can be put in another order: hold a row's handle and drag. The dragged row follows the finger and
 * the others make room; [onMove] is called once, when the finger lifts. [row] puts the handle modifier it is
 * given on whatever the person should hold.
 */
@Composable
private fun <T> ReorderColumn(
    items: List<T>,
    onMove: (from: Int, to: Int) -> Unit,
    row: @Composable (index: Int, item: T, handle: Modifier) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val fallbackHeight = with(LocalDensity.current) { 56.dp.toPx() }
    var rowHeight by remember { mutableFloatStateOf(fallbackHeight) }
    var dragged by remember { mutableIntStateOf(-1) }
    var target by remember { mutableIntStateOf(-1) }
    var offset by remember { mutableFloatStateOf(0f) }
    val lastIndex by rememberUpdatedState(items.lastIndex)
    val move by rememberUpdatedState(onMove)

    items.forEachIndexed { index, item ->
        val shift = when {
            dragged < 0 -> 0f
            dragged == index -> offset
            dragged < target && index in (dragged + 1)..target -> -rowHeight
            dragged > target && index in target until dragged -> rowHeight
            else -> 0f
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { if (it.size.height > 0) rowHeight = it.size.height.toFloat() }
                .zIndex(if (dragged == index) 1f else 0f)
                .graphicsLayer { translationY = shift }
        ) {
            row(
                index, item,
                Modifier.pointerInput(index, items.size) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            dragged = index
                            target = index
                            offset = 0f
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            if (dragged == index) {
                                offset += amount.y
                                target = (index + offset / rowHeight + 0.5f).toInt().coerceIn(0, lastIndex)
                            }
                        },
                        onDragEnd = {
                            val from = dragged
                            val to = target
                            dragged = -1
                            target = -1
                            offset = 0f
                            if (from >= 0 && to >= 0 && to != from) move(from, to)
                        },
                        onDragCancel = {
                            dragged = -1
                            target = -1
                            offset = 0f
                        }
                    )
                }
            )
        }
    }
}
