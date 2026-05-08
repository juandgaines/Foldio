package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.app_name
import org.jetbrains.compose.resources.stringResource

/**
 * Foldio wordmark + folder glyph used as the auth-screen brand block.
 *
 * Authored separately from the screen bodies so [FoldioAuthAdaptiveLayout] can
 * place it in the brand slot of the landscape two-pane composition (Figma
 * `Sign In — Landscape` 467:2 and siblings). On phone-portrait and
 * tablet-portrait surfaces the same composable renders inline above the form.
 *
 * Sizing matches `Sign In — Tablet Portrait` 479:2 (44dp icon, headlineMedium
 * extra-bold wordmark) — identical to the original LoginScreen header that
 * shipped in PR #44.
 */
@Composable
fun FoldioBrandHeader(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(44.dp),
        )
        VerticalSpacer(height = 10.dp)
        Text(
            text = stringResource(Res.string.app_name),
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.ExtraBold,
            ),
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}
