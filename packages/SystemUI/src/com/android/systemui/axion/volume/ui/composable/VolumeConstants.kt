/*
 * Copyright (C) 2025-2026 Axion OS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.axion.volume.ui.composable

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

internal val SliderTrackHeight = 224.dp
internal val SliderTrackWidthThick = 40.dp
internal val SliderThumbWidth = 52.dp
internal val SliderThumbHeight = 4.dp
internal val SliderIconSize = 20.dp

internal val CollapsedPanelWidth = 56.dp
internal val ExpandedPanelWidth = 288.dp
internal val SliderWidthExpanded = 56.dp
internal val SliderRowSpacing = 8.dp
internal val SliderRowHorizontalPadding = 8.dp

internal val RingerCircleSize = 56.dp
internal val RingerRowIconSize = 42.dp
internal val RingerRowOuterPadding = 8.dp
internal val RingerRowHeight = RingerRowIconSize + RingerRowOuterPadding * 2

internal val RingerToSliderGap = 10.dp
internal val SliderTopPadding = 4.dp
internal val TrackToIconSpacing = 4.dp
internal val IconToExpandSpacing = 4.dp
internal val SliderIconContainerSize = 40.dp

internal val DialogCornerRadius = 28.dp
internal val WindowPadding = 12.dp
internal val ContentSpacingSmall = 8.dp

internal const val MaxVisibleSliders = 5

// DriftVaneOS: AuroraOSP-style collapsed panel
internal val AuroraTrackWidth = 12.dp
internal val AuroraDotRadius = 1.5.dp
internal val AuroraDotSpacing = 9.dp
internal val AuroraTrackToIconGap = 6.dp
internal val AuroraRingerSize = 48.dp
internal val AuroraRingerGap = 10.dp
internal val AuroraPillColor = androidx.compose.ui.graphics.Color(0xF2101010)

internal val SeeMoreHeight = SliderIconContainerSize
internal val HeaderIconSize = 20.dp

@Composable
internal fun volumePanelSecondaryContentColor() =
    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)

// bitDroid Bloom volume: the glass panel, redone in Material You. A deep tonal pill from your
// wallpaper's palette with a soft accent rim, and a wide track that fills with your accent.
@Composable
internal fun bloomVolTone(id: Int, fallback: Long): androidx.compose.ui.graphics.Color {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember(id, ctx.resources.configuration) {
        runCatching { androidx.compose.ui.graphics.Color(ctx.getColor(id)) }
            .getOrElse { androidx.compose.ui.graphics.Color(fallback) }
    }
}

// bitDroid 2: dark glass over whatever is behind, a hairline white edge, white content
@Composable
internal fun bloomVolPanel() = androidx.compose.ui.graphics.Color(0xFF12101E).copy(alpha = 0.74f)

@Composable
internal fun bloomVolRim() = androidx.compose.ui.graphics.Brush.verticalGradient(
    listOf(
        androidx.compose.ui.graphics.Color.White.copy(alpha = 0.16f),
        androidx.compose.ui.graphics.Color.White.copy(alpha = 0.05f),
    )
)

@Composable
internal fun bloomVolContent() = androidx.compose.ui.graphics.Color.White
