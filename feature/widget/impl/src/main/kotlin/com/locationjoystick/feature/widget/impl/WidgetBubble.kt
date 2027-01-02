package com.locationjoystick.feature.widget.impl

import android.view.MotionEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.locationjoystick.core.designsystem.ActivityState
import com.locationjoystick.core.designsystem.LjError
import com.locationjoystick.core.designsystem.LjTheme
import com.locationjoystick.core.designsystem.UiConstants
import com.locationjoystick.core.model.GuidedPath
import kotlin.math.hypot

private val BubbleRingWidth = 3.dp

private sealed interface BubbleTouch {
    data object None : BubbleTouch

    data class Pressed(
        val rawX: Float,
        val rawY: Float,
    ) : BubbleTouch

    data object Dragging : BubbleTouch
}

/**
 * The round app button that stands for the whole widget. Tap calls [onTap], a drag moves the window.
 * A ring in the activity colour shows that the position still moves while no other control is on screen.
 * [transparencyPct] leaves the completion dot solid, because it is an alert.
 */
@Composable
internal fun WidgetBubble(
    contentDescription: String,
    hasPendingCompletion: Boolean,
    onTap: () -> Unit,
    onDragStart: (rawX: Float, rawY: Float) -> Unit,
    onDragMove: (rawX: Float, rawY: Float) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = UiConstants.FAB_CONTAINER_SIZE,
    activity: ActivityState = ActivityState.IDLE,
    transparencyPct: Int = 0,
) {
    val activityDescription = activityStateDescription(activity)
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    activityDescription?.let { stateDescription = it }
                    onClick {
                        onTap()
                        true
                    }
                }.tapOrDragWindow(onTap, onDragStart, onDragMove),
    ) {
        Box(
            modifier =
                Modifier
                    .size(size)
                    .alpha(1f - transparencyPct / 100f)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_app_launcher),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
            if (activity != ActivityState.IDLE) {
                Box(Modifier.fillMaxSize().border(BubbleRingWidth, activityTint(activity), CircleShape))
            }
        }
        Box(modifier = Modifier.align(Alignment.TopEnd)) {
            AnimatedVisibility(
                visible = hasPendingCompletion,
                enter = scaleIn(tween(150)) + fadeIn(tween(150)),
                exit = scaleOut(tween(150)) + fadeOut(tween(150)),
            ) {
                val completionDescription = stringResource(R.string.widget_panel_completion_pending_cd)
                Box(
                    modifier =
                        Modifier
                            .size(10.dp)
                            .background(LjError, CircleShape)
                            .semantics { this.contentDescription = completionDescription },
                )
            }
        }
    }
}

/** Raw screen coordinates, because the window moves under the finger and local deltas would under-count. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.tapOrDragWindow(
    onTap: () -> Unit,
    onDragStart: (rawX: Float, rawY: Float) -> Unit,
    onDragMove: (rawX: Float, rawY: Float) -> Unit,
): Modifier {
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragMove by rememberUpdatedState(onDragMove)
    val touchSlop = LocalViewConfiguration.current.touchSlop
    var touch by remember { mutableStateOf<BubbleTouch>(BubbleTouch.None) }
    return pointerInteropFilter { event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touch = BubbleTouch.Pressed(event.rawX, event.rawY)
            }

            MotionEvent.ACTION_MOVE -> {
                when (val current = touch) {
                    is BubbleTouch.Pressed -> {
                        if (hypot(event.rawX - current.rawX, event.rawY - current.rawY) > touchSlop) {
                            touch = BubbleTouch.Dragging
                            currentOnDragStart(current.rawX, current.rawY)
                            currentOnDragMove(event.rawX, event.rawY)
                        }
                    }

                    BubbleTouch.Dragging -> {
                        currentOnDragMove(event.rawX, event.rawY)
                    }

                    BubbleTouch.None -> {}
                }
            }

            MotionEvent.ACTION_UP -> {
                val wasTap = touch is BubbleTouch.Pressed
                touch = BubbleTouch.None
                if (wasTap) currentOnTap()
            }

            MotionEvent.ACTION_CANCEL -> {
                touch = BubbleTouch.None
            }
        }
        true
    }
}

@Preview(name = "Widget bubble — moving")
@Composable
private fun WidgetBubblePreview() {
    LjTheme(guidedPath = GuidedPath.DEFAULT, darkTheme = true) {
        WidgetBubble(
            contentDescription = "",
            hasPendingCompletion = true,
            onTap = {},
            onDragStart = { _, _ -> },
            onDragMove = { _, _ -> },
            activity = ActivityState.MOVING,
        )
    }
}
