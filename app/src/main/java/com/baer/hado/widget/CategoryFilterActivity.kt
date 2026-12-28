package com.baer.hado.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.lifecycleScope
import com.baer.hado.R
import com.baer.hado.almondia.WidgetFilter
import com.baer.hado.data.local.TokenManager
import com.baer.hado.ui.theme.HadoTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The ToDo widget's categories (its lists) with a box to tick for each, in a small window over the home screen:
 * Android has no drop-down inside a widget. A tick filters the widget at once; Done or a tap outside closes it.
 */
class CategoryFilterActivity : ComponentActivity() {

    private class Category(val id: String, val name: String, val icon: ListIconManager.ResolvedIcon?)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Light bar icons over the dim in both themes, and no nav scrim on top of the dim.
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)

        val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) { load(appWidgetId) }
            if (loaded == null || loaded.first.isEmpty()) finish() else show(appWidgetId, loaded.first, loaded.second)
        }
    }

    /** The widget's categories as it shows them, and what is picked; null when the widget is gone. */
    private suspend fun load(appWidgetId: Int): Pair<List<Category>, WidgetFilter>? = try {
        val id = GlanceAppWidgetManager(this).getGlanceIdBy(appWidgetId)
        val prefs = getAppWidgetState(this, PreferencesGlanceStateDefinition, id)
        val settings = try {
            WidgetSettingsManager.parseJson(prefs[TodoWidgetKeys.SETTINGS_JSON_KEY])
        } catch (_: Exception) {
            WidgetSettings()
        }
        val categories = WidgetLists.shown(WidgetLists.parse(prefs[TodoWidgetKeys.ALL_LISTS_KEY]), settings).map { list ->
            Category(list.entityId, list.name, iconOf(list, settings))
        }
        categories to TodoWidgetKeys.filter(prefs).within(categories.map { it.id })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("HAdo", "Categories of widget $appWidgetId not readable", e)
        null
    }

    private fun iconOf(list: WidgetListData, settings: WidgetSettings): ListIconManager.ResolvedIcon? {
        val type = ListIconManager.IconType.entries.firstOrNull { it.name.equals(list.iconType, ignoreCase = true) }
        val value = list.iconValue
        return if (type != null && value != null) ListIconManager.ResolvedIcon(type, value)
        else ListIconManager.resolveIcon(this, TokenManager.scopedKey(settings.accountId, list.entityId))
    }

    private fun show(appWidgetId: Int, categories: List<Category>, saved: WidgetFilter) {
        val ids = categories.map { it.id }
        setContent {
            var filter by remember { mutableStateOf(saved) }
            fun change(next: WidgetFilter) {
                filter = next
                save(applicationContext, appWidgetId, next.lists)
            }
            HadoTheme {
                FilterCard(
                    categories = categories,
                    picked = filter.lists,
                    onToggle = { change(filter.toggled(it, ids)) },
                    onAll = { change(filter.copy(lists = emptySet())) },
                    onDismiss = { finish() }
                )
            }
        }
    }

    @Composable
    private fun FilterCard(
        categories: List<Category>, picked: Set<String>,
        onToggle: (String) -> Unit, onAll: () -> Unit, onDismiss: () -> Unit
    ) {
        val noRipple = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.32f))
                .clickable(interactionSource = noRipple, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .safeDrawingPadding()
                    .padding(24.dp)
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .clickable(interactionSource = noRipple, indication = null, onClick = {}),
                shape = RoundedCornerShape(28.dp),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp
            ) {
                Column(modifier = Modifier.padding(vertical = 16.dp)) {
                    Text(
                        text = stringResource(R.string.category_filter_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    )
                    // Takes what is left between the title and the buttons, and scrolls when there are many lists.
                    Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        CategoryRow(
                            name = stringResource(R.string.category_filter_all),
                            ticked = picked.isEmpty(),
                            onTap = onAll
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_line_categories),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp))
                        categories.forEach { category ->
                            CategoryRow(category.name, category.id in picked, { onToggle(category.id) }) {
                                ListIconPreview(
                                    resolvedIcon = category.icon,
                                    size = 28.dp,
                                    emojiColor = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 4.dp)) {
                        TextButton(onClick = onAll, enabled = picked.isNotEmpty()) {
                            Text(stringResource(R.string.category_filter_clear))
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.category_filter_done)) }
                    }
                }
            }
        }
    }

    @Composable
    private fun CategoryRow(name: String, ticked: Boolean, onTap: () -> Unit, icon: @Composable () -> Unit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = ticked, role = Role.Checkbox, onValueChange = { onTap() })
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) { icon() }
            Spacer(Modifier.width(16.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            // The row takes the tap; the box only shows the state.
            Checkbox(checked = ticked, onCheckedChange = null)
        }
    }

    companion object {
        // Outlives the window, so closing it right after a tick loses nothing.
        private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val turn = Mutex()

        @Volatile
        private var newest = 0L

        fun intent(context: Context, appWidgetId: Int): Intent =
            Intent(context, CategoryFilterActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

        /** Saves the picked categories, leaving the widget's counter filter as it is, and redraws the widget. */
        private fun save(context: Context, appWidgetId: Int, lists: Set<String>) {
            val ticket = synchronized(this) { ++newest }
            saveScope.launch {
                turn.withLock {
                    // Several ticks in a row: only the last one is saved and drawn.
                    if (ticket != newest) return@withLock
                    try {
                        val id = GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
                        updateAppWidgetState(context, id) { prefs ->
                            TodoWidgetKeys.putFilter(prefs, TodoWidgetKeys.filter(prefs).copy(lists = lists))
                        }
                        TodoWidget().publish(context, id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("HAdo", "Categories of widget $appWidgetId not saved", e)
                    }
                }
            }
        }
    }
}
