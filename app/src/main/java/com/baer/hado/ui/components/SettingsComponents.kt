package com.baer.hado.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.baer.hado.R

/*
 * Settings building blocks in the style of Android 14 to 16 system Settings and Pixel apps:
 * a small primary-colored label over a rounded card (surfaceContainer) that holds ListItem rows
 * separated by inset dividers.
 */

private val GroupShape = RoundedCornerShape(24.dp)

/** Start inset for dividers so they line up with the row text, past the leading icon. */
val SettingsDividerInset = 56.dp

/** Transparent row colors, so rows take the color of the group card behind them. */
@Composable
fun settingsListItemColors(): ListItemColors = ListItemDefaults.colors(
    containerColor = Color.Transparent
)

/** A titled, rounded group of settings rows. Put [SettingsDivider] between rows. */
@Composable
fun SettingsGroup(
    title: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = GroupShape,
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                content = content
            )
        }
    }
}

/** Thin divider between two rows of a [SettingsGroup]. */
@Composable
fun SettingsDivider(inset: Boolean = true) {
    HorizontalDivider(
        modifier = Modifier.padding(start = if (inset) SettingsDividerInset else 16.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    )
}

/** Leading icon slot used by every row, so text lines up across rows with and without icons. */
@Composable
fun SettingsRowIcon(icon: ImageVector?, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    if (icon != null) {
        Icon(imageVector = icon, contentDescription = null, tint = tint)
    }
}

/** A row that opens something (a screen, a dialog) or only shows information when [onClick] is null. */
@Composable
fun SettingsLinkRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val clickModifier = if (onClick != null) {
        Modifier.clickable(enabled = enabled, onClick = onClick)
    } else {
        Modifier
    }
    ListItem(
        modifier = modifier
            .settingsHighlight(title)
            .fillMaxWidth()
            .then(clickModifier),
        headlineContent = {
            Text(
                text = title,
                color = if (enabled) titleColor else titleColor.copy(alpha = 0.38f)
            )
        },
        supportingContent = if (summary != null) { { Text(summary) } } else null,
        leadingContent = if (icon != null) { { SettingsRowIcon(icon, iconTint) } } else null,
        trailingContent = trailing,
        colors = settingsListItemColors()
    )
}

/** A row with a trailing switch. The whole row toggles it. */
@Composable
fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    ListItem(
        modifier = modifier
            .settingsHighlight(title)
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            ),
        headlineContent = {
            Text(
                text = title,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
        },
        supportingContent = if (summary != null) { { Text(summary) } } else null,
        leadingContent = if (icon != null) { { SettingsRowIcon(icon) } } else null,
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                thumbContent = if (checked) {
                    {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    null
                }
            )
        },
        colors = settingsListItemColors()
    )
}

/** A row with a leading radio button, for short inline choices. The whole row selects it. */
@Composable
fun SettingsRadioRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null
) {
    ListItem(
        modifier = modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        headlineContent = { Text(title) },
        supportingContent = if (summary != null) { { Text(summary) } } else null,
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        colors = settingsListItemColors()
    )
}

/** A row with a trailing checkbox. The whole row toggles it. */
@Composable
fun SettingsCheckboxRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    ListItem(
        modifier = modifier
            .settingsHighlight(title)
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange
            ),
        headlineContent = { Text(title) },
        supportingContent = if (summary != null) { { Text(summary) } } else null,
        leadingContent = if (icon != null) { { SettingsRowIcon(icon) } } else null,
        trailingContent = {
            Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        },
        colors = settingsListItemColors()
    )
}

/**
 * A row that shows the current choice as its summary and opens a dialog with radio buttons.
 * [summary] replaces the current choice's label when given.
 */
@Composable
fun <T> SettingsChoiceRow(
    title: String,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    var showDialog by remember { mutableStateOf(false) }
    SettingsLinkRow(
        title = title,
        modifier = modifier,
        summary = summary ?: optionLabel(selected),
        icon = icon,
        enabled = enabled,
        onClick = { showDialog = true }
    )
    if (showDialog) {
        SingleChoiceDialog(
            title = title,
            options = options,
            selected = selected,
            optionLabel = optionLabel,
            onDismiss = { showDialog = false },
            onSelected = { option ->
                showDialog = false
                onSelected(option)
            }
        )
    }
}

/** Material 3 dialog with one radio button per option. Picking an option closes it. */
@Composable
fun <T> SingleChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onDismiss: () -> Unit,
    onSelected: (T) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                options.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(role = Role.RadioButton) { onSelected(option) }
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Spacer(Modifier.width(16.dp))
                        Text(
                            text = optionLabel(option),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/** A titled row with a full-width segmented button bar, for two or three short options. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SettingsSegmentedRow(
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    icon: ImageVector? = null
) {
    Column(modifier = modifier.settingsHighlight(title).fillMaxWidth()) {
        if (title != null) {
            ListItem(
                headlineContent = { Text(title) },
                supportingContent = if (summary != null) { { Text(summary) } } else null,
                leadingContent = if (icon != null) { { SettingsRowIcon(icon) } } else null,
                colors = settingsListItemColors()
            )
        }
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (title != null && icon != null) SettingsDividerInset else 16.dp,
                    end = 16.dp,
                    top = if (title != null) 0.dp else 12.dp,
                    bottom = 12.dp
                )
        ) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == selected,
                    onClick = { onSelected(option) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size)
                ) {
                    Text(text = optionLabel(option), maxLines = 1)
                }
            }
        }
    }
}

/** A titled row with a slider under it. [valueText] is shown as the row's summary. */
@Composable
fun SettingsSliderRow(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueText: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null
) {
    Column(modifier = modifier.settingsHighlight(title).fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(valueText) },
            leadingContent = if (icon != null) { { SettingsRowIcon(icon) } } else null,
            colors = settingsListItemColors()
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (icon != null) SettingsDividerInset else 16.dp,
                    end = 16.dp,
                    bottom = 12.dp
                )
        ) {
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                steps = steps
            )
            footer?.invoke(this)
        }
    }
}
