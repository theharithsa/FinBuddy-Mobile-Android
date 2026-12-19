package app.myfinbuddy.android

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.res.ResourcesCompat
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

@Composable
internal fun AccentSwatches(selected: String, onSelect: (String) -> Unit) {
    Column(Modifier.selectableGroup()) {
        palettes.entries.chunked(5).forEach { line ->
            Row(Modifier.fillMaxWidth()) {
                line.forEach { (name, colour) ->
                    val active = name == selected
                    val size by animateDpAsState(if (active) 39.dp else 33.dp, spring(.65f), label = "Selected palette")
                    Box(Modifier.weight(1f).heightIn(min = 52.dp).clip(CircleShape)
                        .semantics { contentDescription = name }
                        .selectable(active, role = Role.RadioButton) { onSelect(name) }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(size).background(colour, CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .14f), CircleShape),
                            contentAlignment = Alignment.Center) {
                            if (active) Glyph("Check", 20, Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconPreview(icon: LauncherIcon, size: Dp) {
    val context = LocalContext.current
    val resources = LocalResources.current
    // Drawing AdaptiveIconDrawable here uses the actual launcher mask on this phone.
    AnimatedContent(icon, modifier = Modifier.size(size), transitionSpec = {
        (fadeIn(tween(220)) + scaleIn(spring(.65f), initialScale = .78f))
            .togetherWith(fadeOut(tween(120)) + scaleOut(tween(140), targetScale = .84f))
    }, label = "Launcher preview") { item ->
        val drawable = remember(context, resources, item) {
            checkNotNull(ResourcesCompat.getDrawable(resources, item.resource(context), context.theme)).mutate()
        }
        Canvas(Modifier.fillMaxSize()) {
            drawIntoCanvas {
                drawable.setBounds(0, 0, this.size.width.roundToInt(), this.size.height.roundToInt())
                drawable.draw(it.nativeCanvas)
            }
        }
    }
}

@Composable
internal fun IconSettings(vm: BuddyModel) {
    val cs = MaterialTheme.colorScheme
    var open by rememberSaveable { mutableStateOf(false) }
    val choice = vm.iconChoice
    val icon = choice.resolve(vm.activeAccent)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { open = true }
        .heightIn(min = 68.dp).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconPreview(icon, 46.dp)
        Column(Modifier.weight(1f)) {
            Text("App icon", style = MaterialTheme.typography.titleMedium)
            Text("${icon.style} · " + (choice.fixedColour ?: "Matches accent"),
                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
        Glyph("ChevronRight", 20, cs.primary)
    }
    if (vm.iconUpdateFailed) {
        Text("The launcher couldn’t switch icons.", color = cs.error, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { vm.selectIcon(choice) }) { Text("Try again") }
    }
    if (open) IconPicker(choice, vm.activeAccent, close = { open = false }, apply = vm::selectIcon)
}

@Composable
private fun IconPicker(initial: IconChoice, accent: String, close: () -> Unit, apply: (IconChoice) -> Unit) {
    var style by rememberSaveable { mutableStateOf(initial.style) }
    var fixed by rememberSaveable { mutableStateOf(initial.fixedColour) }
    var lastFixed by rememberSaveable { mutableStateOf(initial.fixedColour ?: accent) }
    val draft = IconChoice(style, fixed)
    val icon = draft.resolve(accent)
    val cs = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    LedgerSheet("App icon", false, close, onFinish = { apply(draft); close() }) { finish ->
        Box(Modifier.fillMaxWidth().heightIn(min = 150.dp).clip(RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center) {
            Landscape(Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                listOf(Color.Transparent, Color(0x15201C53), Color(0x8C171635)))))
            Column(Modifier.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                IconPreview(icon, 78.dp)
                Text("FinBuddy", color = Color.White, style = type.titleSmall.copy(
                    shadow = Shadow(Color(0x99281A39), blurRadius = 6f)))
            }
        }

        BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
            val vertical = maxWidth.value / LocalDensity.current.fontScale < 255
            if (vertical) Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for (candidate in IconStyle.entries) StyleOption(candidate, icon, Modifier.fillMaxWidth(), true) { style = candidate }
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (candidate in IconStyle.entries) StyleOption(candidate, icon, Modifier.weight(1f), false) { style = candidate }
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .toggleable(value = fixed == null, role = Role.Switch) { enabled ->
                fixed = if (enabled) null else lastFixed
            }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Match accent", style = type.titleMedium)
                Text(if (fixed == null) "Follows your active palette · $accent" else "Keep one colour across profiles",
                    style = type.bodyMedium, color = cs.onSurfaceVariant)
            }
            Switch(checked = fixed == null, onCheckedChange = null)
        }
        AnimatedVisibility(fixed != null) {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Icon colour", style = type.titleSmall)
                    Text(lastFixed, style = type.bodyMedium, color = cs.onSurfaceVariant)
                }
                AccentSwatches(lastFixed) { lastFixed = it; fixed = it }
            }
        }
        Text("Your home screen may take a moment to update. Android’s themed icons can override these colours.",
            style = type.bodySmall, color = cs.onSurfaceVariant)
        Button(onClick = finish, enabled = draft != initial,
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(18.dp)) {
            Text("Apply icon")
        }
    }
}

@Composable
private fun StyleOption(style: IconStyle, icon: LauncherIcon, modifier: Modifier, compact: Boolean, choose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val selected = style == icon.style
    val shape = RoundedCornerShape(20.dp)
    val background by animateColorAsState(if (selected) cs.primaryContainer else cs.surface, label = "Style background")
    val border by animateColorAsState(if (selected) cs.primary else cs.outlineVariant, label = "Style border")
    Box(modifier.clip(shape).background(background).border(if (selected) 2.dp else 1.dp, border, shape)
        .selectable(selected, role = Role.RadioButton, onClick = choose).padding(vertical = 12.dp),
        contentAlignment = Alignment.Center) {
        val sample = LauncherIcon(style, icon.colour)
        if (compact) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconPreview(sample, 40.dp)
                Text(style.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (selected) Glyph("Check", 20, cs.primary)
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    IconPreview(sample, 52.dp)
                    if (selected) Box(Modifier.align(Alignment.BottomEnd).offset(x = 4.dp).size(21.dp)
                        .background(cs.primary, CircleShape).border(2.dp, background, CircleShape),
                        contentAlignment = Alignment.Center) { Glyph("Check", 13, cs.onPrimary) }
                }
                Text(style.name, style = MaterialTheme.typography.labelMedium, color = if (selected) cs.primary else cs.onSurface)
            }
        }
    }
}
