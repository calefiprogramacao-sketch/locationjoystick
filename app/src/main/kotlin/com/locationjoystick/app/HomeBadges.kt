package com.locationjoystick.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.locationjoystick.core.designsystem.LjSpacing

/**
 * The two Home badges at opposite sides of the bottom edge, above the phone's navigation keys: a badge under the
 * Back key gets dismissed by a slip. Long labels that do not fit side by side wrap to a second row.
 */
@Composable
internal fun HomeBadges(
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(LjSpacing.sm),
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(LjSpacing.md),
    ) {
        // A hidden badge leaves its empty box behind, which keeps the other badge on its own side.
        Box { start() }
        Box(modifier = Modifier.padding(start = LjSpacing.sm)) { end() }
    }
}
