package com.draftniga.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.draftniga.app.scoring.EngineConfig
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.Sizes
import com.draftniga.app.ui.theme.Space
import com.draftniga.app.ui.theme.T


@Composable
fun LensPicker(
    lens: Int?,
    onLens: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "lens",
) {
    var open by remember { mutableStateOf(false) }
    val text = lens?.let { EngineConfig.bracketLabel(it) } ?: "auto"
    Box(modifier) {
        Row(
            modifier = Modifier
                .heightIn(min = Sizes.touch)
                .semantics { role = Role.Button }
                .tap { open = true }
                .padding(horizontal = Space.s8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s8),
        ) {
            Label(label)
            Text(text = text, style = T.nameS, color = Ink.c.ink, maxLines = 1)
        }
        Menu(expanded = open, onDismiss = { open = false }) {
            MenuRow(
                text = "auto",
                onClick = { onLens(null); open = false },
                selected = lens == null,
            )
            EngineConfig.UI_BRACKETS.forEach { bracket ->
                MenuRow(
                    text = EngineConfig.bracketLabel(bracket),
                    onClick = { onLens(bracket); open = false },
                    selected = lens == bracket,
                )
            }
        }
    }
}
