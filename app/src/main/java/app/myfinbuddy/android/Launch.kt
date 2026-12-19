package app.myfinbuddy.android

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

/** Run the opening animation once per launch, concurrently with restoring auth and reading the ledger. */
@Composable
internal fun LaunchTransition(content: @Composable () -> Unit) {
    var opening by rememberSaveable { mutableStateOf(true) }
    AnimatedContent(opening, Modifier.fillMaxSize(), transitionSpec = {
        (fadeIn(tween(310, 65)) + slideInVertically(tween(360, easing = LinearOutSlowInEasing)) { it / 26 })
            .togetherWith(fadeOut(tween(240)) + scaleOut(tween(280), targetScale = 1.045f))
    }, label = "From launch to workspace") { splash ->
        if (splash) LaunchScene { opening = false } else content()
    }
}

@Composable
private fun LaunchScene(done: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(770, easing = LinearOutSlowInEasing))
        done()
    }
    val night = LocalNight.current
    val ink = if (night) Color(0xffe6deff) else Color(0xff362455)
    val sky = if (night) Color(0xff19172d) else Color(0xfff6f3ff)
    BoxWithConstraints(Modifier.fillMaxSize().background(sky), contentAlignment = Alignment.Center) {
        val height = maxHeight
        val compact = height < 520.dp
        if (!compact) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(minOf(height * .39f, 330.dp))
                .graphicsLayer { alpha = progress.value; translationY = (1f - progress.value) * 38.dp.toPx() }) {
                Landscape(Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to sky, .56f to sky.copy(alpha = 0f), 1f to Color.Transparent)))
            }
        }
        Box(Modifier.size(160.dp).graphicsLayer {
            translationY = -progress.value * (if (compact) 26.dp else 74.dp).toPx()
        }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val phase = progress.value
                drawCircle(ink.copy(alpha = .04f), size.minDimension * (.32f + phase * .15f))
                drawCircle(ink.copy(alpha = .07f), size.minDimension * (.28f + phase * .10f))
            }
            Image(painterResource(R.drawable.buddy), "FinBuddy", Modifier.size(110.dp).graphicsLayer {
                scaleX = 1f - .25f * progress.value
                scaleY = scaleX
            }, colorFilter = ColorFilter.tint(ink))
        }
        Text("FinBuddy", fontFamily = families["Google Sans"], color = ink,
            fontSize = 38.sp, letterSpacing = (-1.55).sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.graphicsLayer {
                alpha = ((progress.value - .22f) / .72f).coerceIn(0f, 1f)
                translationY = ((if (compact) 68.dp else 22.dp).toPx() + 45.dp.toPx() * (1f - progress.value))
            })
    }
}

private fun Modifier.placeholder(phase: State<Float>, base: Color, highlight: Color) =
    clip(CircleShape).drawWithCache {
        val gradient = Brush.linearGradient(listOf(base, highlight, base),
            start = Offset.Zero, end = Offset(size.width, 0f))
        onDrawBehind {
            drawRect(base)
            val x = (2f * phase.value - 1f) * size.width
            drawContext.canvas.save()
            drawContext.canvas.translate(x, 0f)
            drawRect(gradient)
            drawContext.canvas.restore()
        }
    }

/** Stand-ins never reuse amounts, account details or receipts from the previous profile. */
@Composable
internal fun LoadingWorkspace(vm: BuddyModel) {
    val colors = MaterialTheme.colorScheme
    val motion = rememberInfiniteTransition(label = "Opening workspace")
    val phase = motion.animateFloat(0f, 1f, infiniteRepeatable(tween(1280, easing = LinearEasing)), label = "Light sweep")
    val bar = Modifier.placeholder(phase, colors.primaryContainer, colors.surface)
    var longWait by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(2800); longWait = true }
    val label = when {
        vm.local -> "Opening private ledger…"
        vm.profileId.isNotEmpty() -> "Opening shared profile…"
        else -> "Opening your account…"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AccountPhoto(vm)
            Text(label, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(27.dp)).background(colors.surfaceContainerLow)) {
            Box(Modifier.fillMaxWidth().height(195.dp)) {
                Landscape(Modifier.matchParentSize())
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val mist = Modifier.placeholder(phase, Color.White.copy(alpha = .4f), Color.White.copy(alpha = .85f))
                    Box(Modifier.size(92.dp, 14.dp).then(mist))
                    Box(Modifier.size(158.dp, 34.dp).then(mist))
                    Box(Modifier.size(114.dp, 13.dp).then(mist))
                }
            }
            Row(Modifier.fillMaxWidth().padding(21.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                repeat(3) { Box(Modifier.size(58.dp, 24.dp).then(bar)) }
            }
        }
        androidx.compose.animation.AnimatedVisibility(vm.cloud && longWait) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                if (vm.profileId.isNotEmpty()) TextButton(onClick = vm::returnToPersonal) { Text("Open Personal") }
                TextButton(onClick = vm::exit) { Text("Back to sign in", textAlign = TextAlign.Center) }
            }
        }
        repeat(3) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(44.dp).then(bar))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth(.74f).height(14.dp).then(bar))
                    Box(Modifier.fillMaxWidth(.46f).height(11.dp).then(bar))
                }
                Box(Modifier.size(65.dp, 15.dp).then(bar))
            }
        }
    }
}

