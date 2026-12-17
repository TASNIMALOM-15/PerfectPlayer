package dev.anilbeesetti.nextplayer.core.ui.components.blur

import androidx.compose.runtime.staticCompositionLocalOf

/** Shared blur source state. `null` when no glass effect is available (e.g. nav rail layouts). */
val LocalPerfectBlurState = staticCompositionLocalOf<PerfectBlurState?> { null }

/** Color visible behind the blur source; the glass composites its blur over this. */
val LocalGlassBackground = staticCompositionLocalOf { androidx.compose.ui.graphics.Color.Unspecified }
