// Perfect_Blur v1 — Jetpack Compose. Change the package to match the target app.
package dev.anilbeesetti.nextplayer.core.ui.components.blur

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@RequiresApi(31)
private class BlurNodes {
    val content = RenderNode("pbContent")
}

class PerfectBlurState {
    internal val nodes: Any? = if (Build.VERSION.SDK_INT >= 31) BlurNodes() else null
    internal var origin by mutableStateOf(Offset.Zero)
    val supported get() = nodes != null
}

@Composable
fun rememberPerfectBlurState() = remember { PerfectBlurState() }

/** Put on the content BEHIND the glass. The glass element must not be a child of it. */
fun Modifier.perfectBlurSource(state: PerfectBlurState): Modifier {
    val placed = onGloballyPositioned { state.origin = it.positionInRoot() }
    val nodes = state.nodes
    if (Build.VERSION.SDK_INT < 31 || nodes !is BlurNodes) return placed
    return placed.drawWithContent {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (!native.isHardwareAccelerated) {
                drawContent()
            } else {
                nodes.content.setPosition(0, 0, size.width.toInt(), size.height.toInt())
                val rec = nodes.content.beginRecording()
                try {
                    draw(this, layoutDirection, Canvas(rec), size) { this@drawWithContent.drawContent() }
                } finally {
                    nodes.content.endRecording()
                }
                native.drawRenderNode(nodes.content)
            }
        }
    }
}

/**
 * Put on the glass element. [background] = the color visible behind the source content.
 * Apply outer margin and size BEFORE this modifier, inner padding AFTER it.
 */
fun Modifier.perfectBlur(
    state: PerfectBlurState,
    dark: Boolean,
    background: Color,
    shape: Shape = CircleShape
): Modifier = composed {
    var pos by remember { mutableStateOf(Offset.Zero) }
    val tint = (if (dark) Color(0xFF3A3A3D) else Color(0xFFF4F4F6))
        .copy(alpha = if (state.supported) 0.55f else 0.94f)
    val nodes = state.nodes
    // each glass element gets its own blur node
    val blur: Any? = remember { if (Build.VERSION.SDK_INT >= 31) RenderNode("pbBlur") else null }
    var m = onGloballyPositioned { pos = it.positionInRoot() }.clip(shape)
    if (Build.VERSION.SDK_INT >= 31 && nodes is BlurNodes && blur is RenderNode) m = m.drawWithContent {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (native.isHardwareAccelerated && nodes.content.hasDisplayList()) {
                val o = pos - state.origin
                val r = 22.dp.toPx()
                blur.setPosition(0, 0, size.width.toInt(), size.height.toInt())
                blur.setRenderEffect(
                    RenderEffect.createColorFilterEffect(
                        ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.6f) }),
                        RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
                    )
                )
                val rec = blur.beginRecording()
                try {
                    draw(this, layoutDirection, Canvas(rec), size) {
                        translate(-o.x, -o.y) {
                            drawRect(
                                background,
                                size = Size(nodes.content.width.toFloat(), nodes.content.height.toFloat())
                            )
                            drawIntoCanvas { it.nativeCanvas.drawRenderNode(nodes.content) }
                        }
                    }
                } finally {
                    blur.endRecording()
                }
                native.drawRenderNode(blur)
            }
        }
        drawContent()
    }
    m.background(tint).pointerInput(Unit) { detectTapGestures { } }
}

class PerfectNavItem(val label: String, val icon: @Composable () -> Unit)

/** Ready-made slim floating navigation bar. */
@Composable
fun PerfectBlurNavBar(
    state: PerfectBlurState,
    items: List<PerfectNavItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    dark: Boolean,
    background: Color,
    modifier: Modifier = Modifier
) {
    val ink = if (dark) Color.White else Color(0xFF151517)
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .height(56.dp)
            .perfectBlur(state, dark, background)
            .padding(4.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val itemW = maxWidth / items.size
            val x by animateDpAsState(itemW * selected, spring(dampingRatio = 0.78f, stiffness = 320f), label = "pbPill")
            Box(
                Modifier.offset(x = x).width(itemW).fillMaxHeight().clip(CircleShape)
                    .background(ink.copy(alpha = if (dark) 0.14f else 0.09f))
            )
            Row(Modifier.fillMaxSize()) {
                items.forEachIndexed { i, item ->
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(i) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CompositionLocalProvider(LocalContentColor provides ink) {
                            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { item.icon() }
                            Text(item.label, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
