package com.plcoding.foldio.core.designsystem.components

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarVisuals

/**
 * [SnackbarVisuals] subclass that carries a [FoldioSnackbarKind] so the
 * `FoldioScaffold`'s `snackbarContent` slot can render the DS
 * [FoldioSnackbar] variant matching the call site's intent.
 *
 * Usage:
 * ```
 * snackbarHostState.showSnackbar(
 *     FoldioSnackbarVisuals(
 *         message = "File uploaded",
 *         kind = FoldioSnackbarKind.SUCCESS,
 *     ),
 * )
 * ```
 * The `FoldioScaffold` consumer pattern-matches `data.visuals` against
 * `FoldioSnackbarVisuals` to read the [kind] and the optional [actionLabel].
 */
data class FoldioSnackbarVisuals(
    override val message: String,
    val kind: FoldioSnackbarKind,
    override val actionLabel: String? = null,
    override val withDismissAction: Boolean = false,
    override val duration: SnackbarDuration =
        if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
) : SnackbarVisuals
