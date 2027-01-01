package app.myfinbuddy.android

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import kotlin.math.PI
import kotlin.math.sin

internal enum class SquirrelPose { Still, Welcome, Thinking, Reply }

/**
 * Use the same 208-unit squirrel as the wordmark and splash. The paths follow
 * its transparent gaps. Only the tail and head pivot independently of the body.
 */
@Composable
internal fun BuddyMark(modifier: Modifier, pose: SquirrelPose = SquirrelPose.Still) {
    val ink = MaterialTheme.colorScheme.primary
    val tint = remember(ink) { ColorFilter.tint(ink) }
    if (pose == SquirrelPose.Still) {
        Image(painterResource(R.drawable.buddy), null, modifier, colorFilter = tint)
        return
    }
    val buddy = ImageBitmap.imageResource(R.drawable.buddy)
    val tail = remember {
        Path().apply {
            moveTo(-2f, -2f)
            lineTo(210f, -2f)
            lineTo(210f, 71f)
            lineTo(121f, 71f)
            cubicTo(111f, 131f, 57f, 114f, 59f, 171f)
            lineTo(61f, 187f)
            lineTo(40f, 187f)
            lineTo(-2f, 187f)
            close()
        }
    }
    val head = remember {
        Path().apply {
            moveTo(119f, 73f)
            lineTo(208f, 73f)
            lineTo(208f, 129f)
            lineTo(145f, 129f)
            lineTo(117f, 116f)
            lineTo(111f, 116f)
            close()
        }
    }
    val thinking = pose == SquirrelPose.Thinking
    val phase = if (thinking) {
        rememberInfiniteTransition(label = "Squirrel thinking").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2100, easing = LinearEasing)),
            label = "Tail flick and nibble")
    } else {
        val once = remember(pose) { Animatable(0f) }
        LaunchedEffect(once) {
            once.animateTo(1f, tween(if (pose == SquirrelPose.Reply) 830 else 1480, easing = LinearEasing))
        }
        once.asState()
    }
    Canvas(modifier) {
        // Draw-time state keeps the rest of the chat out of the animation loop.
        val time = phase.value
        fun pulse(start: Float, end: Float): Float {
            val position = ((time - start) / (end - start)).coerceIn(0f, 1f)
            val wave = sin(PI * position).toFloat()
            return wave * wave
        }
        val leap = pulse(0f, .32f) + .26f * pulse(.32f, .48f)
        val flick = -10f * pulse(.04f, .43f) - 5f * pulse(.46f, .78f)
        val nibble = pulse(.50f, .67f) + .72f * pulse(.69f, .83f)
        val blink = pulse(.39f, .47f) + pulse(.82f, .90f)
        val scale = size.minDimension / if (pose == SquirrelPose.Reply) 224f else 264f
        val rise = 17f * leap
        val width = 61f - leap * 10f
        val seat = Offset(61f, 187f)
        val neck = Offset(117f, 116f)
        withTransform({
            translate(center.x - 104f*scale, center.y - 98f*scale)
            scale(scale, scale, Offset.Zero)
        }) {
            if (pose != SquirrelPose.Reply) {
                drawOval(ink.copy(alpha = .11f - leap * .04f), Offset(105f - width, 211f), Size(2*width, 9f))
                // A short trail of dots follows the rising acorn.
                for (i in 0..2) {
                    val pop = pulse(.42f + .09f*i, .7f + .09f*i)
                    drawCircle(ink.copy(alpha = .65f * pop), 5f * pop,
                        Offset(195f + i * 14f, 148f - pop * 16f - i * 5f))
                }
            }
            translate(0f, -rise) {
                rotate(-3.5f * leap, Offset(110f, 201f)) {
                    fun DrawScope.drawBody() {
                        if (nibble < .001f && blink < .001f) {
                            drawImage(buddy, colorFilter = tint)
                            return
                        }
                        clipPath(head, ClipOp.Difference) { drawImage(buddy, colorFilter = tint) }
                        // Keep the neck connected as the snout dips towards the nut.
                        clipRect(116f, 114f, 145f, 131f) { drawImage(buddy, colorFilter = tint) }
                        rotate(7f * nibble, neck) {
                            clipPath(head) {
                                drawImage(buddy, colorFilter = tint)
                                if (blink > .001f) {
                                    val lid = 6f * blink
                                    drawRect(ink, Offset(156f, 99f), Size(15f, lid))
                                    drawRect(ink, Offset(156f, 112f - lid), Size(15f, lid))
                                }
                            }
                        }
                    }
                    if (flick > -.001f) {
                        drawBody()
                    } else {
                        rotate(flick, seat) {
                            clipPath(tail) { drawImage(buddy, colorFilter = tint) }
                        }
                        clipPath(tail, ClipOp.Difference) { drawBody() }
                        // Nest the tail root in the seated silhouette.
                        drawOval(ink, Offset(49f, 187f), Size(17f, 4f))
                    }
                }
            }
        }
    }
}
