package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.auth.domain.PasswordRule
import com.plcoding.foldio.auth.domain.PasswordRuleResult
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.password_rule_digit
import foldio.composeapp.generated.resources.password_rule_lowercase
import foldio.composeapp.generated.resources.password_rule_min_length
import foldio.composeapp.generated.resources.password_rule_special
import foldio.composeapp.generated.resources.password_rule_uppercase
import org.jetbrains.compose.resources.stringResource

/**
 * Live-validating password rules checklist used on Register and Reset Password.
 *
 * Figma spec (per delta REG-RULES-1 / RP-RULES-1):
 * - 5dp vertical spacing between rows
 * - Each row: 13dp Material check/close icon + Inter Regular 12sp label,
 *   6dp gap between icon and label
 * - Passed rule → `colorScheme.extended.success` (green)
 * - Failed rule → `colorScheme.error` (red)
 *
 * The component is stateless. The ViewModel calls
 * [com.plcoding.foldio.auth.domain.AuthValidator.evaluatePasswordRules] and
 * passes the result here; the component only renders. Rule labels are resolved
 * from string resources inside the component so callers do not need to pre-map
 * them.
 */
@Composable
fun FoldioPasswordRulesChecklist(
    rules: List<PasswordRuleResult>,
    modifier: Modifier = Modifier,
    header: String? = null,
) {
    val authTypography = FoldioTheme.authTypography
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // Optional dynamic header (e.g. "Partially met (typing)" / "All met ✓",
        // Change-password Figma 1614:9737). Bold, muted; omitted when null so the
        // Register / Reset checklists render unchanged.
        if (header != null) {
            Text(
                text = header,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        rules.forEach { result ->
            val label = result.rule.label()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val tint = if (result.passed) {
                    MaterialTheme.colorScheme.extended.success
                } else {
                    MaterialTheme.colorScheme.error
                }
                Icon(
                    imageVector = if (result.passed) Icons.Default.Check else Icons.Default.Close,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = label,
                    style = authTypography.ruleItem,
                    color = tint,
                )
            }
        }
    }
}

@Composable
private fun PasswordRule.label(): String = when (this) {
    PasswordRule.MinLength -> stringResource(Res.string.password_rule_min_length)
    PasswordRule.Lowercase -> stringResource(Res.string.password_rule_lowercase)
    PasswordRule.Uppercase -> stringResource(Res.string.password_rule_uppercase)
    PasswordRule.Digit -> stringResource(Res.string.password_rule_digit)
    PasswordRule.Special -> stringResource(Res.string.password_rule_special)
}
