package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * Auth filled text field. Adapts to light/dark via `MaterialTheme.colorScheme`.
 *
 * Filled `surface` background with `outline` default border transitioning to
 * `primary` on focus and `error` on invalid. Uppercase `onSurfaceVariant`
 * label above the field. Figma ref `309:99-102` (light).
 *
 * Layout: an uppercase label above the field (Inter Medium 12sp
 * `onSurfaceVariant`), a filled 48dp field (`surface` bg, 1dp border,
 * 12dp radius), and an optional error helper row 6dp below the field
 * (13dp red icon + red 12sp text).
 *
 * Border color:
 * - default  -> `colorScheme.outline`
 * - focused  -> `colorScheme.primary`
 * - error    -> `colorScheme.error` (wins over focus)
 *
 * Implementation: wraps Material3 [TextField] with transparent indicators and
 * a custom border drawn on an enclosing [Box]. Uses the basic value /
 * onValueChange API so existing callers do not need to migrate to
 * TextFieldState.
 *
 * See docs/design-cache/auth-pixel-delta.md LOGIN-FIELD-1 / LOGIN-LABEL-1.
 */
@Composable
fun FoldioTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    error: String? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    enabled: Boolean = true,
) {
    val authTypography = FoldioTheme.authTypography
    val shapes = FoldioTheme.shapes
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val borderColor = when {
        !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        error != null -> MaterialTheme.colorScheme.error
        isFocused -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline
    }

    Column(modifier = modifier) {
        // External uppercase label — 6dp gap below to the field.
        Text(
            text = label,
            style = authTypography.fieldLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        VerticalSpacer(height = 6.dp)

        // NOTE: Material3 TextField has a ~56dp minimum height driven by
        // its internal content padding and cannot be shrunk via Modifier.
        // Figma specifies 48dp but the 8dp drift is acceptable for now — a
        // truly 48dp field would require a full BasicTextField + decorationBox
        // rewrite. Tracked in the final summary.
        TextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .clip(shapes.fieldShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 1.dp,
                    color = borderColor,
                    shape = shapes.fieldShape,
                ),
            singleLine = singleLine,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            interactionSource = interactionSource,
            textStyle = authTypography.fieldInput,
            placeholder = if (placeholder != null) {
                {
                    Text(
                        text = placeholder,
                        style = authTypography.fieldInput,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else null,
            leadingIcon = if (leadingIcon != null) {
                {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else null,
            trailingIcon = trailingIcon,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                errorContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                disabledTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                errorTextColor = MaterialTheme.colorScheme.onSurface,
                cursorColor = MaterialTheme.colorScheme.primary,
                errorCursorColor = MaterialTheme.colorScheme.error,
                focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                errorPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        )

        if (error != null) {
            VerticalSpacer(height = 6.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = error,
                    style = authTypography.ruleItem,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/**
 * Password variant of [FoldioTextField]. Visibility-toggle icon tint follows
 * `onSurfaceVariant`. Figma ref `309:334-335` (light visibility_off).
 *
 * The icon uses an 18dp visibility toggle trailing icon.
 */
@Composable
fun FoldioPasswordTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isPasswordVisible: Boolean,
    onTogglePasswordVisibility: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    error: String? = null,
    imeAction: ImeAction = ImeAction.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val interactionSource = remember { MutableInteractionSource() }
    FoldioTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        placeholder = placeholder,
        error = error,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = imeAction,
        ),
        keyboardActions = keyboardActions,
        visualTransformation = if (isPasswordVisible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        trailingIcon = {
            Icon(
                imageVector = if (isPasswordVisible) {
                    Icons.Default.Visibility
                } else {
                    Icons.Default.VisibilityOff
                },
                contentDescription = if (isPasswordVisible) {
                    "Hide password"
                } else {
                    "Show password"
                },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(18.dp)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onTogglePasswordVisibility,
                    ),
            )
        },
    )
}
