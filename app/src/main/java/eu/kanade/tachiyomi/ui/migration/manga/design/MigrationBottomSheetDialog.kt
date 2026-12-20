package eu.kanade.tachiyomi.ui.migration.manga.design

import android.app.Activity
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bluelinelabs.conductor.Controller
import com.google.android.material.bottomsheet.BottomSheetBehavior
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.presentation.core.components.SheetActionFooter
import eu.kanade.tachiyomi.presentation.core.components.SheetCardDivider
import eu.kanade.tachiyomi.presentation.core.components.SheetCardGroup
import eu.kanade.tachiyomi.presentation.core.components.SheetDragHandle
import eu.kanade.tachiyomi.presentation.core.components.SheetHeader
import eu.kanade.tachiyomi.presentation.core.components.SheetSectionLabel
import eu.kanade.tachiyomi.presentation.core.components.SheetSwitchRow
import eu.kanade.tachiyomi.ui.migration.MigrationFlags
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.widget.ComposeBottomSheetDialog
import uy.kohesive.injekt.injectLazy

class MigrationBottomSheetDialog(
    activity: Activity,
    private val listener: StartMigrationListener,
) : ComposeBottomSheetDialog(activity as ComponentActivity) {
    private val preferences by injectLazy<PreferencesHelper>()

    init {
        setContent {
            MigrationSheetContent(
                preferences = preferences,
                onSkipStepChecked = {
                    (listener as? Controller)?.activity?.toast(
                        R.string.to_show_again_setting_sources,
                        Toast.LENGTH_LONG,
                    )
                },
                onStartMigration = { skipStep, extraParam ->
                    preferences.skipPreMigration().set(skipStep)
                    listener.startMigration(extraParam)
                    dismiss()
                },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        val sheet = findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return
        val behavior = BottomSheetBehavior.from(sheet)
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
        behavior.skipCollapsed = true
    }
}

@Composable
private fun MigrationSheetContent(
    preferences: PreferencesHelper,
    onSkipStepChecked: () -> Unit,
    onStartMigration: (skipStep: Boolean, extraParam: String?) -> Unit,
) {
    val flagTitles = remember { MigrationFlags.titles }
    val allFlags = remember { MigrationFlags.flags }
    val dataFlagIndices =
        remember {
            allFlags.indices.filter { allFlags[it] != MigrationFlags.REMOVE_DOWNLOAD }
        }
    val removeDownloadIndex =
        remember {
            allFlags.indexOf(MigrationFlags.REMOVE_DOWNLOAD)
        }
    val enabledFlags =
        remember {
            mutableStateListOf<Boolean>().apply {
                addAll(MigrationFlags.getEnabledFlags(preferences.migrateFlags().get()))
            }
        }
    var useSourceWithMost by remember { mutableStateOf(preferences.useSourceWithMost().get()) }
    var deepSearch by remember { mutableStateOf(preferences.migrationDeepSearch().get()) }
    var hideUnmatched by remember { mutableStateOf(preferences.migrationHideUnmatched().get()) }
    var hideWithoutUpdates by remember { mutableStateOf(preferences.migrationHideWithoutUpdates().get()) }
    var includeExtraSearch by remember { mutableStateOf(false) }
    var extraSearchText by remember { mutableStateOf("") }
    var skipStep by remember { mutableStateOf(preferences.skipPreMigration().get()) }
    val scrollState = rememberScrollState()

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .imePadding(),
    ) {
        SheetDragHandle()
        SheetHeader(title = stringResource(R.string.migration))
        if (scrollState.canScrollBackward) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState)
                    .padding(bottom = 8.dp),
        ) {
            SheetSectionLabel(text = stringResource(R.string.data_to_include_in_migration))
            SheetCardGroup {
                dataFlagIndices.forEachIndexed { displayIndex, flagIndex ->
                    if (displayIndex > 0) {
                        SheetCardDivider()
                    }
                    SheetSwitchRow(
                        label = stringResource(flagTitles[flagIndex]),
                        checked = enabledFlags.getOrElse(flagIndex) { false },
                        onCheckedChange = { checked ->
                            enabledFlags[flagIndex] = checked
                            val updatedFlags =
                                MigrationFlags.getFlagsFromPositions(enabledFlags.toTypedArray())
                            preferences.migrateFlags().set(updatedFlags)
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            SheetSectionLabel(text = stringResource(R.string.options))
            SheetCardGroup {
                MigrationRadioRow(
                    label = stringResource(R.string.use_first_source),
                    selected = !useSourceWithMost,
                    onClick = {
                        useSourceWithMost = false
                        preferences.useSourceWithMost().set(false)
                    },
                )
                SheetCardDivider()
                MigrationRadioRow(
                    label = stringResource(R.string.use_most_chapters),
                    selected = useSourceWithMost,
                    onClick = {
                        useSourceWithMost = true
                        preferences.useSourceWithMost().set(true)
                    },
                )
                SheetCardDivider()
                SheetSwitchRow(
                    label = stringResource(R.string.migration_deep_search),
                    subtitle = stringResource(R.string.migration_deep_search_summary),
                    checked = deepSearch,
                    onCheckedChange = { checked ->
                        deepSearch = checked
                        preferences.migrationDeepSearch().set(checked)
                    },
                )
                SheetCardDivider()
                SheetSwitchRow(
                    label = stringResource(R.string.migration_hide_unmatched),
                    checked = hideUnmatched,
                    onCheckedChange = { checked ->
                        hideUnmatched = checked
                        preferences.migrationHideUnmatched().set(checked)
                    },
                )
                SheetCardDivider()
                SheetSwitchRow(
                    label = stringResource(R.string.migration_hide_without_updates),
                    checked = hideWithoutUpdates,
                    onCheckedChange = { checked ->
                        hideWithoutUpdates = checked
                        preferences.migrationHideWithoutUpdates().set(checked)
                    },
                )
                SheetCardDivider()
                SheetSwitchRow(
                    label = stringResource(R.string.include_extra_search_parameter),
                    checked = includeExtraSearch,
                    onCheckedChange = { includeExtraSearch = it },
                )
                AnimatedVisibility(visible = includeExtraSearch) {
                    OutlinedTextField(
                        value = extraSearchText,
                        onValueChange = { extraSearchText = it },
                        placeholder = { Text(text = stringResource(R.string.search_parameter_eg)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    )
                }
                SheetCardDivider()
                SheetSwitchRow(
                    label = stringResource(R.string.skip_this_step_next_time),
                    checked = skipStep,
                    onCheckedChange = { checked ->
                        skipStep = checked
                        if (checked) {
                            onSkipStepChecked()
                        }
                    },
                )
                if (removeDownloadIndex >= 0) {
                    SheetCardDivider()
                    SheetSwitchRow(
                        label = stringResource(flagTitles[removeDownloadIndex]),
                        checked = enabledFlags.getOrElse(removeDownloadIndex) { false },
                        onCheckedChange = { checked ->
                            enabledFlags[removeDownloadIndex] = checked
                            val updatedFlags =
                                MigrationFlags.getFlagsFromPositions(enabledFlags.toTypedArray())
                            preferences.migrateFlags().set(updatedFlags)
                        },
                    )
                }
            }
        }
        if (scrollState.canScrollForward) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
        SheetActionFooter(
            primaryLabel = stringResource(R.string.migrate),
            onPrimaryClick = {
                onStartMigration(
                    skipStep,
                    extraSearchText.takeIf { it.isNotBlank() && includeExtraSearch },
                )
            },
        )
    }
}

@Composable
private fun MigrationRadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = onClick,
                ).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        RadioButton(
            selected = selected,
            onClick = null,
        )
    }
}

interface StartMigrationListener {
    fun startMigration(extraParam: String?)
}
