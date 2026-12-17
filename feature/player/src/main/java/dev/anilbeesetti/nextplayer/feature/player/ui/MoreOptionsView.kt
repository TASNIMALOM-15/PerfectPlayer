package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.ui.platform.LocalContext
import dev.anilbeesetti.nextplayer.feature.player.service.FrameControl
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material3.Slider
import dev.anilbeesetti.nextplayer.feature.player.service.SleepTimer
import androidx.compose.material.icons.rounded.Tune
import dev.anilbeesetti.nextplayer.feature.player.BarButton
import dev.anilbeesetti.nextplayer.feature.player.LibraryDialog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.DarkMode
import dev.anilbeesetti.nextplayer.feature.player.LocalPlayerExtras
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.requestFocusUntilLanded
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusRing
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.feature.player.ui.controls.PlayerTopAction

@Composable
fun BoxScope.MoreOptionsView(
    show: Boolean,
    inlineActionCount: Int,
    player: Player,
    showingInfo: Boolean,
    onOptionClick: (OverlayView) -> Unit,
    onShare: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onInfo: (() -> Unit)?,
    onDismissInfo: () -> Unit,
    hdrEnabled: Boolean = false,
    hdrSwitchInProgress: Boolean = false,
    onHdrEnabledChange: ((Boolean) -> Unit)? = null,
) {
    val buttonsFocusRequester = remember { FocusRequester() }
    val infoFocusRequester = remember { FocusRequester() }
    val inputModeManager = LocalInputModeManager.current
    LaunchedEffect(
        show,
        showingInfo,
        inlineActionCount,
    ) {
        if (show && inputModeManager.inputMode == InputMode.Keyboard) {
            val requester = if (showingInfo) infoFocusRequester else buttonsFocusRequester
            requester.requestFocusUntilLanded()
        }
    }
    OverlayView(
        show = show,
        title = null,
    ) {
        AnimatedContent(
            targetState = showingInfo,
            modifier = Modifier.fillMaxSize().clipToBounds(),
            transitionSpec = {
                val direction = if (targetState) {
                    SlideDirection.Start
                } else {
                    SlideDirection.End
                }
                val animation = tween<IntOffset>(
                    durationMillis = 220,
                    easing = FastOutSlowInEasing,
                )
                slideIntoContainer(
                    towards = direction,
                    animationSpec = animation,
                ) togetherWith slideOutOfContainer(
                    towards = direction,
                    animationSpec = animation,
                )
            },
            label = "More options",
        ) { infoVisible ->
            val focusModifier = if (infoVisible) {
                Modifier.focusRequester(infoFocusRequester).focusGroup()
            } else {
                Modifier
            }
            Column(modifier = Modifier.fillMaxSize().then(focusModifier)) {
                if (infoVisible) {
                    OverlayTitle(
                        title = stringResource(R.string.info),
                        onBack = onDismissInfo,
                    )
                    PlaybackStatsView(player = player)
                } else {
                    OverlayTitle(title = stringResource(R.string.more))
                    MoreOptionsButtons(
                        player = player,
                        modifier = Modifier.focusRequester(buttonsFocusRequester).focusGroup(),
                        inlineActionCount = inlineActionCount,
                        onOptionClick = onOptionClick,
                        onShare = onShare,
                        onRename = onRename,
                        onInfo = onInfo,
                        hdrEnabled = hdrEnabled,
                        hdrSwitchInProgress = hdrSwitchInProgress,
                        onHdrEnabledChange = onHdrEnabledChange,
                    )
                }
            }
        }
    }
}

@Composable
private fun MoreOptionsButtons(
    player: Player,
    modifier: Modifier,
    inlineActionCount: Int,
    onOptionClick: (OverlayView) -> Unit,
    onShare: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onInfo: (() -> Unit)?,
    hdrEnabled: Boolean,
    hdrSwitchInProgress: Boolean,
    onHdrEnabledChange: ((Boolean) -> Unit)?,
) {
    val extras = LocalPlayerExtras.current
    val trackOptions = PlayerTopAction.entries.drop(inlineActionCount)
    val minColumnWidth = 72.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val columnGap = 8.dp
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        val columns = ((maxWidth + columnGap) / (minColumnWidth + columnGap))
            .toInt()
            .coerceAtLeast(1)
            .coerceAtMost(4)
            .coerceAtMost(trackOptions.size + 9 + extras.inMore.size)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(columnGap),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(
                items = trackOptions,
                key = { it.labelRes },
            ) { option ->
                MoreOptionButton(
                    label = stringResource(option.labelRes),
                    painter = painterResource(option.iconRes),
                    onClick = { onOptionClick(option.overlay) },
                )
            }
            items(
                items = extras.order.filter { it in extras.inMore },
                key = { "bar_${it.name}" },
            ) { id ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    BarButton(id, player, inMore = true)
                    Text(text = id.label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                }
            }
            item(key = "customize") {
                MoreOptionButton(
                    label = "Customize",
                    painter = rememberVectorPainter(Icons.Rounded.Tune),
                    onClick = {
                        extras.dismissOverlay()
                        extras.dialog = LibraryDialog.CUSTOMIZE
                    },
                )
            }
            item(key = "mirror") {
                MoreOptionButton(
                    label = if (extras.mirror) "Mirror: On" else "Mirror",
                    painter = rememberVectorPainter(Icons.Rounded.Flip),
                    onClick = { extras.mirror = !extras.mirror },
                )
            }
            item(key = "night") {
                MoreOptionButton(
                    label = if (extras.night) "Night: On" else "Night",
                    painter = rememberVectorPainter(Icons.Rounded.DarkMode),
                    onClick = { extras.night = !extras.night },
                )
            }
            item(key = "fps") {
                val context = LocalContext.current
                MoreOptionButton(
                    label = if (FrameControl.fpsLimit == 0) "FPS: Auto" else "FPS: ${FrameControl.fpsLimit}",
                    painter = rememberVectorPainter(Icons.Rounded.Speed),
                    onClick = { FrameControl.cycleFpsLimit(context) },
                )
            }
            item(key = "vivid") {
                MoreOptionButton(
                    label = if (extras.vivid) "Vivid: On" else "Vivid",
                    painter = rememberVectorPainter(Icons.Rounded.AutoAwesome),
                    onClick = { extras.vivid = !extras.vivid },
                )
            }
            if (extras.vivid) {
                item(key = "vivid_level", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text("Vivid strength", style = MaterialTheme.typography.labelMedium)
                        Slider(value = extras.vividLevel, onValueChange = { extras.vividLevel = it })
                    }
                }
            }
            item(key = "sleep") {
                MoreOptionButton(
                    label = if (SleepTimer.minutes > 0 || SleepTimer.endOfVideo) "Sleep: On" else "Sleep timer",
                    painter = rememberVectorPainter(Icons.Rounded.Bedtime),
                    onClick = {
                        extras.dismissOverlay()
                        extras.dialog = LibraryDialog.SLEEP
                    },
                )
            }
            if (extras.night) {
                item(key = "night_level", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text("Night strength", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = extras.nightLevel,
                            onValueChange = { extras.nightLevel = it },
                            valueRange = 0.1f..0.8f,
                        )
                    }
                }
            }
            item(key = R.string.share) {
                MoreOptionButton(
                    label = stringResource(R.string.share),
                    painter = rememberVectorPainter(NextIcons.Share),
                    onClick = onShare,
                )
            }
            item(key = R.string.rename) {
                MoreOptionButton(
                    label = stringResource(R.string.rename),
                    painter = rememberVectorPainter(NextIcons.Edit),
                    onClick = onRename,
                )
            }
            item(key = R.string.info) {
                MoreOptionButton(
                    label = stringResource(R.string.info),
                    painter = rememberVectorPainter(NextIcons.Info),
                    onClick = onInfo,
                )
            }
            if (onHdrEnabledChange != null) {
                item(
                    key = R.string.hdr_playback,
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusRing(shape = RoundedCornerShape(4.dp))
                            .clip(RoundedCornerShape(4.dp))
                            .toggleable(
                                value = hdrEnabled,
                                enabled = !hdrSwitchInProgress,
                                role = Role.Switch,
                                onValueChange = onHdrEnabledChange,
                            )
                            .heightIn(min = 48.dp)
                            .padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(text = stringResource(R.string.hdr_playback))
                        Switch(
                            checked = hdrEnabled,
                            enabled = !hdrSwitchInProgress,
                            onCheckedChange = null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreOptionButton(label: String, painter: Painter, onClick: (() -> Unit)?) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilledTonalIconButton(
            modifier = Modifier.tvFocusRing(),
            enabled = onClick != null,
            onClick = { onClick?.invoke() },
        ) {
            Icon(
                painter = painter,
                contentDescription = label,
            )
        }
        Text(
            text = label,
            modifier = Modifier.clearAndSetSemantics {},
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
        )
    }
}
