package app.akaread.ui.setting.compose.sourcessettings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.akaread.R
import app.akaread.source.icon
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.setting.SettingsSourcesController
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import app.akaread.util.system.LocaleHelper
import java.util.TreeMap
import com.fredporciuncula.flow.preferences.Preference as FlowPreference

@Composable
fun SourcesScreen(
    sources: List<HttpSource>,
    enabledLanguages: FlowPreference<Set<String>>,
    hiddenSources: FlowPreference<Set<String>>,
    sorting: SettingsSourcesController.SourcesSort,
    query: String,
    onLanguageCheckedChange: (String, Boolean) -> Unit,
    onSourceCheckedChange: (HttpSource, Boolean) -> Unit,
    onAllSourcesCheckedChange: (List<HttpSource>, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val enabledLangs by enabledLanguages.collectAsState()
    val hidden by hiddenSources.collectAsState()

    val sourcesByLang =
        remember(sources) {
            sources.groupByTo(TreeMap<String, MutableList<HttpSource>>()) { it.lang }
        }
    val orderedLangs =
        remember(sourcesByLang) {
            val activeLangs = enabledLangs
            sourcesByLang.keys.filter { it in activeLangs } +
                sourcesByLang.keys.filterNot { it in activeLangs }
        }

    val listState = rememberLazyListState()
    val keyToIndex =
        remember(orderedLangs, sourcesByLang, enabledLangs, hidden, sorting, query) {
            buildMap {
                var index = 0
                orderedLangs.forEach { lang ->
                    put("source_lang_$lang", index++)
                    if (lang in enabledLangs) {
                        val langSources = sortedSources(sourcesByLang[lang], hidden, sorting)
                        if (query.isEmpty()) {
                            put("all_$lang", index++)
                            langSources.forEach { source ->
                                put("source_${source.id}", index++)
                            }
                        } else {
                            langSources
                                .filter { it.name.contains(query, ignoreCase = true) }
                                .forEach { source ->
                                    put("source_${source.id}", index++)
                                }
                        }
                    }
                }
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        orderedLangs.forEach { lang ->
            val langKey = "source_lang_$lang"
            item(key = langKey) {
                LanguageHeaderRow(
                    lang = lang,
                    checked = lang in enabledLangs,
                    modifier =
                        Modifier
                            .animateItem(
                                fadeInSpec = tween(180),
                                placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                fadeOutSpec = tween(140),
                            ).then(
                                if (highlightedKey == langKey) Modifier.background(highlightedBackground) else Modifier,
                            ),
                    onCheckedChange = { onLanguageCheckedChange(lang, it) },
                )
            }
            if (lang in enabledLangs) {
                val langSources = sortedSources(sourcesByLang[lang], hidden, sorting)
                if (query.isEmpty()) {
                    val allKey = "all_$lang"
                    item(key = allKey) {
                        CheckPreferenceRow(
                            title = stringResource(R.string.all_sources),
                            checked = langSources.all { it.id.toString() !in hidden },
                            modifier =
                                Modifier
                                    .animateItem(
                                        fadeInSpec = tween(180),
                                        placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        fadeOutSpec = tween(140),
                                    ).then(
                                        if (highlightedKey == allKey) Modifier.background(highlightedBackground) else Modifier,
                                    ),
                            onCheckedChange = { onAllSourcesCheckedChange(langSources, it) },
                            titleStartPadding = 32.dp,
                        )
                    }
                    itemsIndexed(
                        langSources,
                        key = { index, source -> "source_${lang}_${source.id}_$index" },
                    ) { _, source ->
                        val sourceKey = "source_${source.id}"
                        SourceRow(
                            source = source,
                            checked = source.id.toString() !in hidden,
                            modifier =
                                Modifier
                                    .animateItem(
                                        fadeInSpec = tween(180),
                                        placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        fadeOutSpec = tween(140),
                                    ).then(
                                        if (highlightedKey == sourceKey) Modifier.background(highlightedBackground) else Modifier,
                                    ),
                            onCheckedChange = { onSourceCheckedChange(source, it) },
                        )
                    }
                } else {
                    itemsIndexed(
                        langSources.filter { it.name.contains(query, ignoreCase = true) },
                        key = { index, source -> "source_${lang}_${source.id}_$index" },
                    ) { _, source ->
                        val sourceKey = "source_${source.id}"
                        SourceRow(
                            source = source,
                            checked = source.id.toString() !in hidden,
                            modifier =
                                Modifier
                                    .animateItem(
                                        fadeInSpec = tween(180),
                                        placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        fadeOutSpec = tween(140),
                                    ).then(
                                        if (highlightedKey == sourceKey) Modifier.background(highlightedBackground) else Modifier,
                                    ),
                            onCheckedChange = { onSourceCheckedChange(source, it) },
                        )
                    }
                }
            }
        }
    }
}

private fun sortedSources(
    sources: List<HttpSource>?,
    hidden: Set<String>,
    sorting: SettingsSourcesController.SourcesSort,
): List<HttpSource> {
    val sourceAlpha = sources.orEmpty().sortedBy { it.name }
    return if (sorting == SettingsSourcesController.SourcesSort.Enabled) {
        sourceAlpha.filter { it.id.toString() !in hidden } +
            sourceAlpha.filterNot { it.id.toString() !in hidden }
    } else {
        sourceAlpha
    }
}

@Composable
private fun LanguageHeaderRow(
    lang: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val title = remember(lang, context) { LocaleHelper.getSourceDisplayName(lang, context) }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun SourceRow(
    source: HttpSource,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val iconPainter =
        remember(source.id) {
            source.icon()?.let { BitmapPainter(it.toBitmap(96, 96).asImageBitmap()) }
        }
    CheckPreferenceRow(
        title = source.name,
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        icon = iconPainter,
    )
}

@Composable
private fun CheckPreferenceRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: Painter? = null,
    titleStartPadding: Dp = 0.dp,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(16.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier
                    .weight(1f)
                    .padding(start = titleStartPadding),
        )
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
