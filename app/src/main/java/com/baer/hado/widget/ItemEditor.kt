package com.baer.hado.widget

import android.content.Context
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.baer.hado.R
import com.baer.hado.almondia.HexColor
import com.baer.hado.almondia.ItemForm
import com.baer.hado.almondia.Person
import com.baer.hado.almondia.TaskPriority
import com.baer.hado.almondia.TaskType
import com.baer.hado.data.model.TodoItem
import com.baer.hado.data.model.TodoItemStatus
import com.baer.hado.data.model.TodoListFeature
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A list the editor can add to (add mode) or shows the item in (edit mode). */
data class EditorList(val entityId: String, val name: String, val supportedFeatures: Int) {
    companion object {
        /** "todo.home_lab" -> "Home lab", for a list whose friendly name is unknown. */
        fun displayName(entityId: String): String =
            entityId.substringAfter('.').replace('_', ' ').replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }
}

/** What the editor saves: the target list and the item (uid empty for a new item). */
data class ItemEditorResult(val entityId: String, val item: TodoItem)

/**
 * The item editor as a dialog over the current screen (in-app list screens). See [ItemEditorSheet].
 */
@Composable
fun ItemEditorDialog(
    item: TodoItem?,
    lists: List<EditorList>,
    initialEntityId: String,
    persons: List<Person>,
    onDismiss: () -> Unit,
    onSave: (ItemEditorResult) -> Unit,
    newItemDefaults: ItemForm = ItemForm.newItem(),
    createdBy: String? = null,
    onDelete: (() -> Unit)? = null,
    onToggleComplete: (() -> Unit)? = null,
    onMoveToList: (() -> Unit)? = null
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        // Let the form follow the keyboard (imePadding needs a resizing window).
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        ItemEditorSheet(
            item = item,
            lists = lists,
            initialEntityId = initialEntityId,
            persons = persons,
            onDismiss = onDismiss,
            onSave = onSave,
            newItemDefaults = newItemDefaults,
            createdBy = createdBy,
            onDelete = onDelete,
            onToggleComplete = onToggleComplete,
            onMoveToList = onMoveToList,
            drawScrim = false
        )
    }
}

/**
 * Structured item editor: title, list, type, priority, due date and time, assignee, repeat and
 * notes, with the headers it does not edit shown read-only under Details and kept on save.
 * [item] null is add mode. A card at the bottom of a phone screen, centered on wide screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemEditorSheet(
    item: TodoItem?,
    lists: List<EditorList>,
    initialEntityId: String,
    persons: List<Person>,
    onDismiss: () -> Unit,
    onSave: (ItemEditorResult) -> Unit,
    newItemDefaults: ItemForm = ItemForm.newItem(),
    createdBy: String? = null,
    onDelete: (() -> Unit)? = null,
    onToggleComplete: (() -> Unit)? = null,
    onMoveToList: (() -> Unit)? = null,
    drawScrim: Boolean = true
) {
    val context = LocalContext.current
    val isAdd = item == null
    val key = item?.uid ?: "new"
    val initial = remember(key) { if (item != null) ItemForm.fromItem(item) else newItemDefaults }

    var title by rememberSaveable(key) { mutableStateOf(initial.title) }
    var notes by rememberSaveable(key) { mutableStateOf(initial.notes) }
    var due by rememberSaveable(key) { mutableStateOf<String?>(initial.due) }
    var type by rememberSaveable(key) { mutableStateOf(initial.type) }
    var priority by rememberSaveable(key) { mutableStateOf(initial.priority) }
    var assigned by rememberSaveable(key) { mutableStateOf<String?>(initial.assigned) }
    var repeat by rememberSaveable(key) { mutableStateOf<String?>(initial.repeat) }
    var entityId by rememberSaveable(key) { mutableStateOf(initialEntityId) }
    var detailsExpanded by rememberSaveable(key) { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val currentList = lists.firstOrNull { it.entityId == entityId }
        ?: EditorList(entityId, EditorList.displayName(entityId), 0)
    val features = currentList.supportedFeatures
    val supportsDescription = TodoListFeature.hasFeature(features, TodoListFeature.SET_DESCRIPTION_ON_ITEM)
    val supportsDueDate = TodoListFeature.hasFeature(features, TodoListFeature.SET_DUE_DATE_ON_ITEM)
    val supportsDueDatetime = TodoListFeature.hasFeature(features, TodoListFeature.SET_DUE_DATETIME_ON_ITEM)
    val supportsDue = supportsDueDate || supportsDueDatetime
    val otherHeaders = remember(item?.description) { ItemForm.otherHeaders(item?.description) }

    val dirty = title != initial.title || notes != initial.notes || due != initial.due ||
        type != initial.type || priority != initial.priority || assigned != initial.assigned ||
        repeat != initial.repeat || entityId != initialEntityId

    fun save() {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return
        // A time is only kept where the list takes one (the list may have changed in add mode).
        val savedDue = due?.let { if (!supportsDueDatetime && ItemForm.dueHasTime(it)) it.take(10) else it }
        val form = ItemForm(trimmedTitle, notes, savedDue, type, priority, assigned, repeat)
        val result = if (item != null) {
            item.copy(
                summary = trimmedTitle,
                description = if (supportsDescription) form.toDescription(item) else item.description,
                due = if (supportsDue) savedDue else item.due
            )
        } else {
            TodoItem(
                uid = "",
                summary = trimmedTitle,
                status = TodoItemStatus.NEEDS_ACTION,
                description = if (supportsDescription) form.newItemDescription(LocalDate.now(), createdBy) else null,
                due = if (supportsDue) savedDue else null
            )
        }
        onSave(ItemEditorResult(entityId, result))
    }

    val titleFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (isAdd) {
            // Wait for the window to take input focus before showing the keyboard.
            delay(150)
            titleFocus.requestFocus()
            keyboard?.show()
        }
    }

    val noRipple = remember { MutableInteractionSource() }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .then(if (drawScrim) Modifier.background(Color.Black.copy(alpha = 0.32f)) else Modifier)
            // Tapping outside closes the editor only when nothing was changed.
            .clickable(interactionSource = noRipple, indication = null) { if (!dirty) onDismiss() }
            .systemBarsPadding()
            .imePadding()
            .padding(8.dp)
    ) {
        val wide = maxWidth >= 600.dp
        val compactActions = maxWidth < 420.dp
        Surface(
            modifier = Modifier
                .align(if (wide) Alignment.Center else Alignment.BottomCenter)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .clickable(interactionSource = noRipple, indication = null, onClick = {}),
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 6.dp,
            shadowElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header: what this is and where it lives.
                Row(
                    modifier = Modifier.padding(start = 24.dp, end = 8.dp, top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(if (isAdd) R.string.editor_title_new else R.string.editor_title_edit),
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (!isAdd || lists.size <= 1) {
                            Text(
                                currentList.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (onMoveToList != null) {
                        TextButton(onClick = onMoveToList) { Text(stringResource(R.string.action_move_to_list)) }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close))
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.label_title_field)) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(titleFocus)
                    )

                    if (isAdd && lists.size > 1) {
                        DropdownField(
                            label = stringResource(R.string.editor_label_list),
                            selectedText = currentList.name,
                            options = lists.map { it.entityId to it.name },
                            onSelect = { entityId = it },
                            leadingIcon = Icons.Default.Category
                        )
                    }

                    if (supportsDescription) {
                        LabeledField(stringResource(R.string.editor_label_type)) {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                TaskType.entries.forEachIndexed { index, option ->
                                    SegmentedButton(
                                        selected = type == option,
                                        onClick = { type = option },
                                        shape = SegmentedButtonDefaults.itemShape(index, TaskType.entries.size)
                                    ) {
                                        Text(stringResource(typeLabel(option)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }

                        LabeledField(stringResource(R.string.editor_label_priority)) {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                TaskPriority.entries.forEachIndexed { index, option ->
                                    SegmentedButton(
                                        selected = priority == option,
                                        onClick = { priority = option },
                                        shape = SegmentedButtonDefaults.itemShape(index, TaskPriority.entries.size)
                                    ) {
                                        Text(stringResource(priorityLabel(option)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    if (supportsDue) {
                        LabeledField(stringResource(R.string.editor_label_due)) {
                            DueChips(
                                context = context,
                                due = due,
                                supportsTime = supportsDueDatetime,
                                onSetDue = { due = it },
                                onPickDate = { showDatePicker = true },
                                onPickTime = { showTimePicker = true }
                            )
                        }
                    }

                    if (supportsDescription) {
                        AssignedField(
                            assigned = assigned,
                            persons = persons,
                            onChange = { assigned = it }
                        )
                        RepeatField(repeat = repeat, onChange = { repeat = it })

                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            label = { Text(stringResource(R.string.editor_label_notes)) },
                            placeholder = { Text(stringResource(R.string.editor_placeholder_notes)) },
                            minLines = 3,
                            maxLines = 12,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (otherHeaders.isNotEmpty()) {
                            DetailsSection(
                                headers = otherHeaders,
                                persons = persons,
                                expanded = detailsExpanded,
                                onToggle = { detailsExpanded = !detailsExpanded }
                            )
                        }
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onDelete != null) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (onToggleComplete != null && item != null) {
                        val completed = item.isCompleted
                        val icon = if (completed) Icons.Default.RemoveDone else Icons.Default.TaskAlt
                        val label = stringResource(if (completed) R.string.editor_action_reopen else R.string.editor_action_complete)
                        if (compactActions) {
                            IconButton(onClick = onToggleComplete) { Icon(icon, contentDescription = label) }
                        } else {
                            TextButton(onClick = onToggleComplete) {
                                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(label, maxLines = 1)
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                    Spacer(Modifier.width(4.dp))
                    Button(onClick = { save() }, enabled = title.isNotBlank()) {
                        Text(stringResource(R.string.action_save))
                    }
                }
            }
        }
    }

    // DatePicker works in UTC midnight millis: convert with ZoneOffset.UTC both ways.
    if (showDatePicker) {
        val current = dueDateOf(due)
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (current ?: LocalDate.now())
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        val time = dueTimeOf(due)
                        due = composeDue(date, time)
                        // Reminders and alarms need a time: ask for one right away.
                        if (time == null && supportsDueDatetime && type != TaskType.TASK) showTimePicker = true
                    }
                    showDatePicker = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showTimePicker && supportsDueDatetime) {
        val existing = dueTimeOf(due)
        val timeState = rememberTimePickerState(
            initialHour = existing?.hour ?: 9,
            initialMinute = existing?.minute ?: 0,
            is24Hour = android.text.format.DateFormat.is24HourFormat(context)
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text(stringResource(R.string.dialog_set_time)) },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    val date = dueDateOf(due) ?: LocalDate.now()
                    due = composeDue(date, LocalTime.of(timeState.hour, timeState.minute))
                    showTimePicker = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showDeleteConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.editor_delete_title)) },
            text = { Text(stringResource(R.string.editor_delete_text, item?.summary ?: title)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun LabeledField(label: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DueChips(
    context: Context,
    due: String?,
    supportsTime: Boolean,
    onSetDue: (String?) -> Unit,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit
) {
    val date = dueDateOf(due)
    val time = dueTimeOf(due)
    val today = LocalDate.now()
    val tomorrow = today.plusDays(1)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (date == null) {
            FilterChip(
                selected = false,
                onClick = { onSetDue(today.toString()) },
                label = { Text(stringResource(R.string.due_today)) }
            )
            FilterChip(
                selected = false,
                onClick = { onSetDue(tomorrow.toString()) },
                label = { Text(stringResource(R.string.due_tomorrow)) }
            )
            AssistChip(
                onClick = onPickDate,
                label = { Text(stringResource(R.string.editor_due_pick_date)) },
                leadingIcon = {
                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
                }
            )
        } else {
            val dateLabel = when (date) {
                today -> stringResource(R.string.due_today)
                tomorrow -> stringResource(R.string.due_tomorrow)
                else -> formatDueDate(date)
            }
            InputChip(
                selected = true,
                onClick = onPickDate,
                label = { Text(dateLabel) },
                leadingIcon = {
                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(InputChipDefaults.IconSize))
                },
                trailingIcon = {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_clear_due_date),
                        modifier = Modifier
                            .size(InputChipDefaults.IconSize)
                            .clip(CircleShape)
                            .clickable { onSetDue(null) }
                    )
                }
            )
            if (supportsTime) {
                if (time != null) {
                    InputChip(
                        selected = true,
                        onClick = onPickTime,
                        label = { Text(formatDueTime(context, time)) },
                        leadingIcon = {
                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(InputChipDefaults.IconSize))
                        },
                        trailingIcon = {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = stringResource(R.string.editor_cd_clear_time),
                                modifier = Modifier
                                    .size(InputChipDefaults.IconSize)
                                    .clip(CircleShape)
                                    .clickable { onSetDue(composeDue(date, null)) }
                            )
                        }
                    )
                } else {
                    AssistChip(
                        onClick = onPickTime,
                        label = { Text(stringResource(R.string.editor_due_add_time)) },
                        leadingIcon = {
                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AssignedField(assigned: String?, persons: List<Person>, onChange: (String?) -> Unit) {
    val label = stringResource(R.string.editor_label_assigned)
    if (persons.isEmpty()) {
        // No person list cached yet (first run, local mode): edit the raw value.
        OutlinedTextField(
            value = assigned.orEmpty(),
            onValueChange = { onChange(it.trim().ifEmpty { null }) },
            label = { Text(label) },
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
            supportingText = { Text(stringResource(R.string.editor_assigned_hint)) },
            modifier = Modifier.fillMaxWidth()
        )
        return
    }
    val nobody = stringResource(R.string.editor_assigned_nobody)
    val claude = stringResource(R.string.editor_assigned_claude)
    val options = buildList<Pair<String?, String>> {
        add(null to nobody)
        persons.forEach { add(it.entityId to it.name) }
        if (persons.none { it.entityId == CLAUDE }) add(CLAUDE to claude)
        if (assigned != null && this.none { it.first == assigned }) add(assigned to assigned)
    }
    DropdownField(
        label = label,
        selectedText = options.firstOrNull { it.first == assigned }?.second ?: nobody,
        options = options,
        onSelect = onChange,
        leadingIcon = Icons.Default.Person
    )
}

@Composable
private fun RepeatField(repeat: String?, onChange: (String?) -> Unit) {
    val noneLabel = stringResource(R.string.editor_repeat_none)
    val presetLabels = mapOf(
        "daily" to stringResource(R.string.editor_repeat_daily),
        "weekly" to stringResource(R.string.editor_repeat_weekly),
        "monthly" to stringResource(R.string.editor_repeat_monthly),
        "yearly" to stringResource(R.string.editor_repeat_yearly)
    )
    val options = buildList<Pair<String?, String>> {
        add(null to noneLabel)
        ItemForm.REPEAT_PRESETS.forEach { add(it to (presetLabels[it] ?: it)) }
        // A stored value the presets do not cover (or another spelling) stays selectable as it is.
        if (repeat != null && this.none { it.first == repeat }) add(repeat to repeat)
    }
    DropdownField(
        label = stringResource(R.string.editor_label_repeat),
        selectedText = options.firstOrNull { it.first == repeat }?.second ?: noneLabel,
        options = options,
        onSelect = onChange,
        leadingIcon = Icons.Default.Repeat
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> DropdownField(
    label: String,
    selectedText: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    leadingIcon: ImageVector? = null
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedText,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            leadingIcon = if (leadingIcon != null) {
                { Icon(leadingIcon, contentDescription = null) }
            } else null,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        onSelect(value)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun DetailsSection(
    headers: List<Pair<String, String>>,
    persons: List<Person>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.editor_details, headers.size),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                headers.forEach { (k, v) ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            k,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(80.dp)
                        )
                        val swatch = if (k == "Color") HexColor.parse(v) else null
                        if (swatch != null) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp, end = 6.dp)
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(swatch))
                            )
                        }
                        Text(
                            detailValue(k, v.trim(), persons),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

private const val CLAUDE = "claude"

/** Person ids read as names (Created, For); everything else as stored. */
private fun detailValue(key: String, value: String, persons: List<Person>): String {
    if (value.startsWith("person.")) {
        persons.firstOrNull { it.entityId == value }?.let { return it.name }
    }
    if (key == ItemForm.KEY_ADDED) {
        try {
            return formatDueDate(LocalDate.parse(value))
        } catch (_: Exception) {
        }
    }
    return value
}

private fun typeLabel(type: TaskType): Int = when (type) {
    TaskType.TASK -> R.string.type_task
    TaskType.REMINDER -> R.string.type_reminder
    TaskType.ALARM -> R.string.type_alarm
}

private fun priorityLabel(priority: TaskPriority): Int = when (priority) {
    TaskPriority.HIGH -> R.string.priority_high
    TaskPriority.MEDIUM -> R.string.priority_medium
    TaskPriority.LOW -> R.string.priority_low
}

private fun dueDateOf(due: String?): LocalDate? =
    due?.takeIf { it.isNotBlank() }?.let { TodoItem(uid = "", summary = "", status = TodoItemStatus.NEEDS_ACTION, due = it).dueDate }

private fun dueTimeOf(due: String?): LocalTime? =
    due?.takeIf { it.isNotBlank() }?.let { TodoItem(uid = "", summary = "", status = TodoItemStatus.NEEDS_ACTION, due = it).dueDateTime }
        ?.toLocalTime()

/** `YYYY-MM-DD`, or `YYYY-MM-DDTHH:MM:00` with a time, as the rest of the app writes dues. */
private fun composeDue(date: LocalDate, time: LocalTime?): String =
    if (time == null) date.toString()
    else "${date}T" + String.format(Locale.US, "%02d:%02d:00", time.hour, time.minute)

private fun formatDueDate(date: LocalDate): String {
    val pattern = if (date.year == LocalDate.now().year) "EEE, MMM d" else "EEE, MMM d, yyyy"
    return date.format(DateTimeFormatter.ofPattern(pattern))
}

private fun formatDueTime(context: Context, time: LocalTime): String {
    val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return time.format(DateTimeFormatter.ofPattern(pattern))
}
