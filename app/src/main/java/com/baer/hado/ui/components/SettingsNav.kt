package com.baer.hado.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.baer.hado.R
import kotlinx.coroutines.delay

/*
 * What turns one long settings list into short pages: chips to pick a page, a search field, the list of what a
 * search found, and the mark a setting gets after a jump to it.
 */

/** A page of a settings screen, shown as a chip above the content. */
data class SettingsPage(val key: String, val title: String, val icon: ImageVector)

/** One chip per page, in a row that scrolls sideways when the screen is narrow. */
@OptIn(ExperimentalMaterial3Api::class)
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsPageChips(
    pages: List<SettingsPage>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        pages.forEach { page ->
            // On a narrow screen the row is wider than the phone: the open page's chip scrolls into view.
            val inView = remember { BringIntoViewRequester() }
            LaunchedEffect(selected) { if (page.key == selected) inView.bringIntoView() }
            FilterChip(
                modifier = Modifier.bringIntoViewRequester(inView),
                selected = page.key == selected,
                onClick = { onSelect(page.key) },
                label = { Text(page.title) },
                leadingIcon = {
                    Icon(
                        imageVector = page.icon,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                    )
                }
            )
        }
    }
}

@Composable
fun SettingsSearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.settings_search_hint)) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.settings_search_clear))
                }
            }
        } else null,
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
    )
}

/** One thing a search found: where it lives ([path]), its name, and what tells it apart ([summary]). */
data class SettingsSearchHit(
    val key: String,
    val path: String,
    val title: String,
    val summary: String?,
    @DrawableRes val logo: Int?,
    val icon: ImageVector?
)

/** What a search for [query] found. A tap on a row opens its page with the setting marked. */
@Composable
fun SettingsSearchResults(query: String, hits: List<SettingsSearchHit>, onOpen: (SettingsSearchHit) -> Unit) {
    if (hits.isEmpty()) {
        Text(
            text = stringResource(R.string.settings_search_none, query.trim()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
        return
    }
    SettingsGroup(title = pluralStringResource(R.plurals.settings_search_count, hits.size, hits.size)) {
        hits.forEachIndexed { index, hit ->
            if (index > 0) SettingsDivider()
            ListItem(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(hit) },
                overlineContent = { Text(hit.path, color = MaterialTheme.colorScheme.primary) },
                headlineContent = { Text(hit.title) },
                supportingContent = if (hit.summary != null) { { Text(hit.summary, maxLines = 2) } } else null,
                leadingContent = {
                    if (hit.logo != null) SettingsLogo(hit.logo, sizeDp = 32)
                    else SettingsRowIcon(hit.icon)
                },
                colors = settingsListItemColors()
            )
        }
    }
}

/** An app's or widget's own logo, in full color. */
@Composable
fun SettingsLogo(@DrawableRes logo: Int, modifier: Modifier = Modifier, sizeDp: Int = 40) {
    Image(
        painter = painterResource(logo),
        contentDescription = null,
        modifier = modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape((sizeDp * 0.22f).dp))
    )
}

/** A row that opens a widget's or a section's own page: its logo or icon, name, one line about it, an arrow. */
@Composable
fun SettingsNavRow(
    title: String,
    summary: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes logo: Int? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    ListItem(
        modifier = modifier
            .settingsHighlight(title)
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick),
        headlineContent = {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f)
            )
        },
        supportingContent = if (summary != null) { { Text(summary) } } else null,
        leadingContent = {
            if (logo != null) SettingsLogo(logo) else SettingsRowIcon(icon)
        },
        trailingContent = {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f)
            )
        },
        colors = settingsListItemColors()
    )
}

/** The title of the setting a search jumped to. Its row marks itself for a moment and scrolls into view. */
val LocalSettingsHighlight = compositionLocalOf<String?> { null }

/** Marks the row whose [title] is the one in [LocalSettingsHighlight], then lets the mark fade. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.settingsHighlight(title: String?): Modifier = composed {
    val target = LocalSettingsHighlight.current
    if (title == null || target == null || title != target) {
        Modifier
    } else {
        val requester = remember { BringIntoViewRequester() }
        var lit by remember { mutableStateOf(true) }
        LaunchedEffect(target) {
            delay(350)
            requester.bringIntoView()
            delay(2600)
            lit = false
        }
        val color by animateColorAsState(
            targetValue = if (lit) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent,
            animationSpec = tween(700),
            label = "settingsHighlight"
        )
        Modifier
            .bringIntoViewRequester(requester)
            .background(color, RoundedCornerShape(20.dp))
    }
}
