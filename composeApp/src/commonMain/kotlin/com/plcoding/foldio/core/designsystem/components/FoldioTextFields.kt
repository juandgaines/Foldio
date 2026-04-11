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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioDarkCharcoal
import com.plcoding.foldio.core.designsystem.theme.FoldioMutedGray
import com.plcoding.foldio.core.designsystem.theme.FoldioNearWhite
import com.plcoding.foldio.core.designsystem.theme.FoldioSubtleDark
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * Auth-only filled text field used inside `AuthTheme`.
 *
 * This component intentionally uses the auth palette constants
 * ([FoldioDarkCharcoal], [FoldioSubtleDark], [FoldioMutedGray],
 * [FoldioNearWhite]) because the auth flow is dark-forced by design
 * (see `AuthTheme` in `FoldioTheme.kt`). **Do not use this component
 * outside of `AuthTheme`** — its visual contract assumes the auth dark
 * palette and will look wrong on any other surface.
 *
 * Layout: an uppercase label above the field (Inter Medium 12sp
 * [FoldioMutedGray]), a filled 48dp field ([FoldioDarkCharcoal] bg, 1dp
 * border, 12dp radius), and an optional error helper row 6dp below the
 * field (13dp red icon + red 12sp text).
 *
 * Border color:
 * - default  -> [FoldioSubtleDark]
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
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
) {
    val authTypography = FoldioTheme.authTypography
    val shapes = FoldioTheme.shapes
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val borderColor = when {
        error != null -> MaterialTheme.colorScheme.error
        isFocused -> MaterialTheme.colorScheme.primary
        else -> FoldioSubtleDark
    }

    Column(modifier = modifier) {
        // External uppercase label — 6dp gap below to the field.
        Text(
            text = label,
            style = authTypography.fieldLabel,
            color = FoldioMutedGray,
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
            modifier = Modifier
                .fillMaxWidth()
                .clip(shapes.fieldShape)
                .background(FoldioDarkCharcoal)
                .border(
                    width = 1.dp,
                    color = borderColor,
                    shape = shapes.fieldShape,
                ),
            singleLine = singleLine,
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            interactionSource = interactionSource,
            textStyle = authTypography.fieldInput,
            placeholder = if (placeholder != null) {
                {
                    Text(
                        text = placeholder,
                        style = authTypography.fieldInput,
                        color = FoldioMutedGray,
                    )
                }
            } else null,
            leadingIcon = if (leadingIcon != null) {
                {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = FoldioMutedGray,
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
                focusedTextColor = FoldioNearWhite,
                unfocusedTextColor = FoldioNearWhite,
                disabledTextColor = FoldioNearWhite.copy(alpha = 0.5f),
                errorTextColor = FoldioNearWhite,
                cursorColor = MaterialTheme.colorScheme.primary,
                errorCursorColor = MaterialTheme.colorScheme.error,
                focusedPlaceholderColor = FoldioMutedGray,
                unfocusedPlaceholderColor = FoldioMutedGray,
                disabledPlaceholderColor = FoldioMutedGray,
                errorPlaceholderColor = FoldioMutedGray,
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
 * Auth-only password variant of [FoldioTextField] used inside `AuthTheme`.
 *
 * This component intentionally uses the auth palette ([FoldioMutedGray]) for
 * the visibility-toggle trailing icon because the auth flow is dark-forced
 * by design (see `AuthTheme` in `FoldioTheme.kt`). **Do not use this
 * component outside of `AuthTheme`** — it inherits the same auth dark
 * palette contract as [FoldioTextField].
 *
 * The icon uses an 18dp visibility toggle trailing icon. Figma spec
 * LOGIN-PWICON-1 tints the icon [FoldioMutedGray] to match the rest of
 * the hint chrome.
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
) {
    val interactionSource = remember { MutableInteractionSource() }
    FoldioTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        placeholder = placeholder,
        error = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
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
                tint = FoldioMutedGray,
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
