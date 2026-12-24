package app.akaread.ui.setting.compose.sourcessettings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.akaread.R
import app.akaread.source.icon
import app.akaread.ui.setting.SettingsSourcesController
import app.akaread.ui.setting.compose.ExpressiveSwitch
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.expressiveSegmentedColors
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import app.akaread.ui.setting.compose.rememberSettingsSurfacePalette
import app.akaread.util.system.LocaleHelper
import com.fredporciuncula.flow.preferences.Preference as FlowPreference
import eu.kanade.tachiyomi.source.online.HttpSource
import java.util.TreeMap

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

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
    ) {
        orderedLangs.forEach { lang ->
            val langKey = "source_lang_$lang"
            val isLangEnabled = lang in enabledLangs
            val langSources =
                if (isLangEnabled) {
                    val sorted = sortedSources(sourcesByLang[lang], hidden, sorting)
                    if (query.isEmpty()) sorted else sorted.filter { it.name.contains(query, ignoreCase = true) }
                } else {
                    emptyList()
                }
            val showAllRow = isLangEnabled && query.isEmpty()
            val groupCount = 1 + (if (showAllRow) 1 else 0) + langSources.size

            item(key = langKey) {
                LanguageHeaderRow(
                    lang = lang,
                    checked = isLangEnabled,
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = groupCount),
                    highlighted = highlightedKey == langKey,
                    modifier =
                        Modifier
                            .padding(start = 16.dp, end = 16.dp, top = 10.dp)
                            .animateItem(
                                fadeInSpec = tween(180),
                                placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                fadeOutSpec = tween(140),
                            ),
                    onCheckedChange = { onLanguageCheckedChange(lang, it) },
                )
            }
            if (isLangEnabled) {
                if (showAllRow) {
                    val allKey = "all_$lang"
                    item(key = allKey) {
                        CheckPreferenceRow(
                            title = stringResource(R.string.all_sources),
                            checked = langSources.all { it.id.toString() !in hidden },
                            shapes = ListItemDefaults.segmentedShapes(index = 1, count = groupCount),
                            highlighted = highlightedKey == allKey,
                            modifier =
                                Modifier
                                    .padding(start = 16.dp, end = 16.dp, top = ListItemDefaults.SegmentedGap)
                                    .animateItem(
                                        fadeInSpec = tween(180),
                                        placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        fadeOutSpec = tween(140),
                                    ),
                            onCheckedChange = { onAllSourcesCheckedChange(langSources, it) },
                        )
                    }
                }
                val sourceBaseIndex = if (showAllRow) 2 else 1
                itemsIndexed(
                    langSources,
                    key = { index, source -> "source_${lang}_${source.id}_$index" },
                ) { idx, source ->
                    val sourceKey = "source_${source.id}"
                    SourceRow(
                        source = source,
                        checked = source.id.toString() !in hidden,
                        shapes = ListItemDefaults.segmentedShapes(index = sourceBaseIndex + idx, count = groupCount),
                        highlighted = highlightedKey == sourceKey,
                        modifier =
                            Modifier
                                .padding(start = 16.dp, end = 16.dp, top = ListItemDefaults.SegmentedGap)
                                .animateItem(
                                    fadeInSpec = tween(180),
                                    placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    fadeOutSpec = tween(140),
                                ),
                        onCheckedChange = { onSourceCheckedChange(source, it) },
                    )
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
    shapes: ListItemShapes,
    highlighted: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = rememberSettingsSurfacePalette()
    val title = remember(lang, context) { LocaleHelper.getSourceDisplayName(lang, context) }
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = shapes,
        colors = expressiveSegmentedColors(highlighted = highlighted),
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    palette.cardBorder?.let { borderColor ->
                        Modifier.border(1.dp, borderColor, shapes.shape)
                    } ?: Modifier,
                ),
        trailingContent = {
            ExpressiveSwitch(
                checked = checked,
                onCheckedChange = null,
                modifier = Modifier.clearAndSetSemantics {},
            )
        },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.primary,
            )
        },
    )
}

@Composable
private fun SourceRow(
    source: HttpSource,
    checked: Boolean,
    shapes: ListItemShapes,
    highlighted: Boolean,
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
        shapes = shapes,
        highlighted = highlighted,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        icon = iconPainter,
    )
}

@Composable
private fun CheckPreferenceRow(
    title: String,
    checked: Boolean,
    shapes: ListItemShapes,
    highlighted: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: Painter? = null,
) {
    val palette = rememberSettingsSurfacePalette()
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = shapes,
        colors = expressiveSegmentedColors(highlighted = highlighted),
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    palette.cardBorder?.let { borderColor ->
                        Modifier.border(1.dp, borderColor, shapes.shape)
                    } ?: Modifier,
                ),
        leadingContent =
            icon?.let { painter ->
                {
                    Icon(
                        painter = painter,
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)),
                    )
                }
            },
        trailingContent = {
            Checkbox(
                checked = checked,
                onCheckedChange = null,
                modifier = Modifier.clearAndSetSemantics {},
            )
        },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
        },
    )
}
