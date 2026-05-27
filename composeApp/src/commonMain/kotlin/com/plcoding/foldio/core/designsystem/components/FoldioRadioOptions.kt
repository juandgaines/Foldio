package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * One selectable option in a [FoldioRadioOptions] group. [value] is the caller's
 * domain key (an enum entry, a Duration preset, …); [label] is the already-resolved
 * display string. Kept generic so a settings picker (Theme System/Light/Dark,
 * Auto-lock presets) and any future single-choice list share one stateless group.
 */
data class FoldioRadioOption<T>(
    val value: T,
    val label: String,
)

/**
 * Stateless single-choice radio group per Figma `radio-options` (825:281). Renders
 * each option as a [FoldioRadioRow] inside a `selectableGroup()` so assistive tech
 * announces it as one radio group. The selection is fully hoisted: the caller owns
 * [selected] and reacts to [onSelect] — no internal `remember`/`mutableStateOf`,
 * per the DS stateless-component rule.
 *
 * Used by the Settings Theme picker and Auto-lock picker.
 */
@Composable
fun <T> FoldioRadioOptions(
    options: List<FoldioRadioOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
    ) {
        options.forEach { option ->
            FoldioRadioRow(
                selected = option.value == selected,
                onSelect = { onSelect(option.value) },
                label = option.label,
                enabled = enabled,
            )
        }
    }
}
