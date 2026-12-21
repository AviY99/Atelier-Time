package com.ateliertime.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ateliertime.domain.PlanningMode

/** Controlled launch-dialog choices. No write or planning on selection. */
@Composable
internal fun PlanningModeChoice(
    mode: PlanningMode,
    onChange: (PlanningMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.selectableGroup().testTag("planning_mode_choice")) {
        Text("Planning mode", style = MaterialTheme.typography.labelLarge)
        PlanningMode.entries.forEach { value ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(selected = mode == value, onClick = { onChange(value) }, role = Role.RadioButton)
                    .testTag("planning_mode_${value.storageKey}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RadioButton(selected = mode == value, onClick = null)
                Text(value.label, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** A read-only run header item. No click, preference read or switch. */
@Composable
internal fun PlanningModeIndicator(mode: PlanningMode, modifier: Modifier = Modifier) {
    Text(mode.label, modifier = modifier.testTag("running_planning_mode"),
        style = MaterialTheme.typography.labelMedium)
}
