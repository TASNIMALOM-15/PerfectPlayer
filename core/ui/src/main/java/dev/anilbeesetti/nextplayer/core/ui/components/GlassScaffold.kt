package dev.anilbeesetti.nextplayer.core.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.FabPosition
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import dev.anilbeesetti.nextplayer.core.ui.components.blur.LocalGlassBackground
import dev.anilbeesetti.nextplayer.core.ui.components.blur.LocalPerfectBlurState
import dev.anilbeesetti.nextplayer.core.ui.components.blur.perfectBlurSource
import dev.anilbeesetti.nextplayer.core.ui.components.blur.rememberPerfectBlurState

/**
 * Drop-in replacement for [Scaffold] whose [topBar] floats above the content as frosted glass.
 * The content is the blur source and receives the measured top bar height as top padding, so
 * lists that use it as `contentPadding` scroll under the bar.
 */
@Composable
fun GlassScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: FabPosition = FabPosition.End,
    containerColor: Color = MaterialTheme.colorScheme.background,
    contentColor: Color = contentColorFor(containerColor),
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    content: @Composable (PaddingValues) -> Unit,
) {
    val blurState = rememberPerfectBlurState()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    var topBarPx by remember { mutableIntStateOf(value = 0) }

    Box(modifier = modifier) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = bottomBar,
            snackbarHost = snackbarHost,
            floatingActionButton = floatingActionButton,
            floatingActionButtonPosition = floatingActionButtonPosition,
            containerColor = containerColor,
            contentColor = contentColor,
            contentWindowInsets = contentWindowInsets,
        ) { padding ->
            val top = if (topBarPx > 0) {
                with(density) { topBarPx.toDp() }
            } else {
                padding.calculateTopPadding()
            }
            Box(modifier = Modifier.fillMaxSize().perfectBlurSource(blurState)) {
                content(
                    PaddingValues(
                        start = padding.calculateStartPadding(layoutDirection),
                        top = top,
                        end = padding.calculateEndPadding(layoutDirection),
                        bottom = padding.calculateBottomPadding(),
                    ),
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { topBarPx = it.height },
        ) {
            CompositionLocalProvider(
                LocalPerfectBlurState provides blurState,
                LocalGlassBackground provides containerColor,
            ) { topBar() }
        }
    }
}
