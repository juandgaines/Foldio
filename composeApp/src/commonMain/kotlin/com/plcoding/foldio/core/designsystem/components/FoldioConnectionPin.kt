package com.plcoding.foldio.core.designsystem.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended

/**
 * 20dp connectivity dot per Figma `connection-pin` (1353:8081).
 *
 * - HIDDEN  -> renders nothing.
 * - RECONNECTING -> animated `extended.warning` dot (pulse alpha 1.0 <-> 0.4).
 * - OFFLINE -> static `extended.offline` dot.
 */
enum class ConnectionPinState {
    HIDDEN,
    RECONNECTING,
    OFFLINE,
}

@Composable
fun FoldioConnectionPin(
    state: ConnectionPinState,
    modifier: Modifier = Modifier,
) {
    when (state) {
        ConnectionPinState.HIDDEN -> Unit
        ConnectionPinState.RECONNECTING -> {
            val transition = rememberInfiniteTransition(label = "connection-pin-pulse")
            val alpha by transition.animateFloat(
                initialValue = 1f,
                targetValue = 0.4f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 700),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "alpha",
            )
            Pin(
                color = MaterialTheme.colorScheme.extended.warning,
                modifier = modifier.alpha(alpha),
            )
        }
        ConnectionPinState.OFFLINE -> Pin(
            color = MaterialTheme.colorScheme.extended.offline,
            modifier = modifier,
        )
    }
}

@Composable
private fun Pin(
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(color),
    )
}
