package app.myfinbuddy.android

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.core.graphics.PathParser
import androidx.core.graphics.toColorInt
import org.json.JSONObject
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun bundled(a:Int,b:Int,c:Int)=FontFamily(Font(a),Font(b,FontWeight.SemiBold),Font(c,FontWeight.Bold))
val families = linkedMapOf(
    "Google Sans" to bundled(R.font.google_sans_400,R.font.google_sans_600,R.font.google_sans_700),
    "Source Code Pro" to bundled(R.font.source_code_pro_400,R.font.source_code_pro_600,R.font.source_code_pro_700),
    "Source Sans 3" to bundled(R.font.source_sans_3_400,R.font.source_sans_3_600,R.font.source_sans_3_700),
    "Lato" to bundled(R.font.lato_400,R.font.lato_600,R.font.lato_700),
    "Open Sans" to bundled(R.font.open_sans_400,R.font.open_sans_600,R.font.open_sans_700),
    "Ubuntu" to bundled(R.font.ubuntu_400,R.font.ubuntu_600,R.font.ubuntu_700),
    "Source Serif 4" to bundled(R.font.source_serif_4_400,R.font.source_serif_4_600,R.font.source_serif_4_700),
    "Lora" to bundled(R.font.lora_400,R.font.lora_600,R.font.lora_700),
    "Roboto" to bundled(R.font.roboto_400,R.font.roboto_600,R.font.roboto_700)
)
val palettes=linkedMapOf(
    "Lavender" to Color(0xFF6245C6),"Ocean" to Color(0xFF12658A),"Forest" to Color(0xFF28664D),
    "Marigold" to Color(0xFF916013),"Rose" to Color(0xFF9F3D61),"Indigo" to Color(0xFF3E4594),
    "Clay" to Color(0xFFA24432),"Jade" to Color(0xFF006E63),"Slate" to Color(0xFF4C5969),"Black & white" to Color(0xFF222222)
)
val LocalNight=staticCompositionLocalOf { false }
@Composable fun BuddyTheme(vm:BuddyModel,content:@Composable ()->Unit){
    val night=when(vm.display){"Light"->false;"Dark"->true;else->isSystemInDarkTheme()}
    val accent=palettes.getValue(vm.activeAccent)
    @Composable fun tone(a:Color,b:Color)=animateColorAsState(if(night)b else a,tween(380),label="Appearance").value
    val primary=tone(accent,lerp(accent,Color.White,.61f))
    val surface=tone(Color.White,Color(0xFF191723))
    val text=tone(Color(0xFF232134),Color(0xFFF4EFFF))
    val subtle=tone(Color(0xFF68657A),Color(0xFFBBB5CE))
    val soft=tone(Color(0xFFF5F4FA),Color(0xFF262333))
    val shade=tone(lerp(accent,Color.White,.88f),lerp(accent,Color(0xFF282336),.40f))
    val scheme=(if(night) darkColorScheme() else lightColorScheme()).copy(
        primary=primary,onPrimary=surface,primaryContainer=shade,onPrimaryContainer=primary,
        secondary=primary,secondaryContainer=shade,onSecondaryContainer=primary,
        background=surface,onBackground=text,surface=surface,onSurface=text,
        surfaceContainerLowest=surface,surfaceContainerLow=soft,surfaceContainer=soft,surfaceContainerHigh=soft,
        onSurfaceVariant=subtle,outlineVariant=tone(Color(0xFFE9E6F0),Color(0xFF383447)))
    val typography=remember(vm.font){
        val family=families.getValue(vm.font)
        fun style(size:Int,bold:Boolean=false)=TextStyle(fontFamily=family,fontWeight=if(bold)FontWeight.SemiBold else FontWeight.Normal,
            fontSize=size.sp,lineHeight=(size*1.28f).sp,letterSpacing=if(size>19)(-0.6).sp else 0.sp)
        Typography(displayLarge=style(48,true),displayMedium=style(42,true),displaySmall=style(36,true),
            headlineLarge=style(31,true),headlineMedium=style(27,true),headlineSmall=style(23,true),
            titleLarge=style(21,true),titleMedium=style(16,true),titleSmall=style(14,true),
            bodyLarge=style(16),bodyMedium=style(14),bodySmall=style(13),
            labelLarge=style(15,true),labelMedium=style(13,true),labelSmall=style(12,true))
    }
    CompositionLocalProvider(LocalNight provides night){MaterialTheme(scheme,typography=typography,content=content)}
}

private lateinit var glyphs:JSONObject
@Composable fun Glyph(name:String,size:Int=24,tint:Color=LocalContentColor.current) {
    if (name == "BuddyMark") {
        BuddyMark(Modifier.size(size.dp))
        return
    }
    categoryArtwork[name]?.let { artwork ->
        Icon(painterResource(artwork), contentDescription = null, Modifier.size(size.dp), tint)
        return
    }
    val context=LocalContext.current
    val (path,box)=remember(name) {
        if(!::glyphs.isInitialized) glyphs=JSONObject(context.assets.open("glyphs.json").bufferedReader().use{it.readText()})
        val record=glyphs.optJSONArray(name) ?: glyphs.getJSONArray("Tag")
        val shape=PathParser.createPathFromPathData(record.getString(0)).asComposePath()
        shape to record.getString(1).split(" ").map{it.toFloat()}
    }
    Canvas(Modifier.size(size.dp)){
        withTransform({
            scale(this@Canvas.size.width/box[2],this@Canvas.size.height/box[3],Offset.Zero)
            translate(-box[0],-box[1])
        }){drawPath(path,tint)}
    }
}
@Composable fun SmallButton(name:String,label:String,click:()->Unit) {
    IconButton(onClick=click,modifier=Modifier.semantics{contentDescription=label}){Glyph(name)}
}
@Composable fun Page(title:String,vm:BuddyModel,back:Boolean=true,action:(@Composable ()->Unit)?=null,content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp).padding(bottom=28.dp)){
        Row(Modifier.fillMaxWidth().heightIn(min=72.dp),verticalAlignment=Alignment.CenterVertically){
            if(back)SmallButton("ArrowLeft","Back",vm::back)
            Column(Modifier.weight(1f)) {
                Text(title,Modifier.semantics{heading()},style=if(back)MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge)
                vm.profile?.let { current ->
                    Text(vm.activeProfileName + " · " + current.roleLabel(), color=MaterialTheme.colorScheme.primary,
                        style=MaterialTheme.typography.labelMedium, maxLines=2, overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            action?.invoke()
        }
        content()
    }
}
@Composable fun Section(title:String,action:String="",onAction:()->Unit={}){
    Row(Modifier.padding(top=10.dp).fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){
        Text(title,Modifier.weight(1f).semantics{heading()},style=MaterialTheme.typography.titleLarge)
        if(action.isNotEmpty())TextButton(onClick=onAction,contentPadding=PaddingValues(horizontal=2.dp)){
            Text(action,style=MaterialTheme.typography.titleSmall);Glyph("ChevronRight",17)
        }
    }
}
private val hexTone = Regex("#[0-9a-fA-F]{6}")

@Composable internal fun itemColors(tone:String):Pair<Color,Color>{
    val m=MaterialTheme.colorScheme
    val accent=when(tone){
        "mint"->Color(0xFF11755B)
        "blue"->Color(0xFF305FA6)
        "peach"->Color(0xFFA5461F)
        "yellow"->Color(0xFF825100)
        "pink"->Color(0xFF973562)
        "soft"->return m.surfaceContainerLow to m.onSurface
        else->if (hexTone.matches(tone)) Color(tone.toColorInt())
            else return m.primaryContainer to m.primary
    }
    val ink = if (accent.luminance() > .26f) lerp(accent, Color.Black, .42f) else accent
    return if(LocalNight.current)lerp(accent,m.surface,.65f) to lerp(ink,Color.White,.65f)
        else lerp(accent,Color.White,.87f) to ink
}
@Composable fun Panel(tone:String="soft",content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(itemColors(tone).first).padding(18.dp),content=content)
}
@Composable fun Item(icon:String,title:String,subtitle:String="",value:String="",tone:String="purple",onClick:(()->Unit)?=null){
    val (tint,fg)=itemColors(tone)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).then(if(onClick!=null)Modifier.clickable(onClick=onClick) else Modifier)
        .heightIn(min=68.dp).padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        if(icon.isNotEmpty())Box(Modifier.size(44.dp).background(tint,RoundedCornerShape(16.dp)),contentAlignment=Alignment.Center){ Glyph(icon,23,fg) }
        Column(Modifier.weight(1f)){
            Text(title,style=MaterialTheme.typography.titleMedium)
            if(subtitle.isNotEmpty())Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if(value.isNotEmpty())Text(value,Modifier.widthIn(max=150.dp),style=MaterialTheme.typography.titleMedium)
        else if(onClick!=null)Glyph("ChevronRight",18,MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable fun Action(label:String,enabled:Boolean=true,secondary:Boolean=false,onClick:()->Unit) {
    val colors=if(secondary)ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors()
    Button(onClick,Modifier.fillMaxWidth().padding(vertical=4.dp).heightIn(min=52.dp),enabled,shape=RoundedCornerShape(19.dp),colors=colors){
        Text(label,style=MaterialTheme.typography.titleMedium)
    }
}
@Composable
internal fun CompactSearch(label: String, value: String, change: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography.bodyMedium
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(modifier, contentAlignment = Alignment.CenterEnd) {
        BasicTextField(
            value = value,
            onValueChange = change,
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = label },
            textStyle = type.copy(color = colors.onSurface),
            singleLine = true,
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        ) { input ->
            Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 38.dp).background(colors.surfaceContainer, shape)
                        .then(if (focused) Modifier.border(1.dp, colors.primary, shape) else Modifier)
                        .padding(start = 12.dp, end = if (value.isEmpty()) 10.dp else 46.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Glyph("Search", 18, if (focused) colors.primary else colors.onSurfaceVariant)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Text(label, style = type, color = colors.onSurfaceVariant)
                        input()
                    }
                }
            }
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = { change("") }, modifier = Modifier.semantics { contentDescription = "Clear search" }) {
                Glyph("X", 17, colors.onSurfaceVariant)
            }
        }
    }
}

@Composable fun Field(label:String,value:String,onChange:(String)->Unit,numeric:Boolean=false){
    OutlinedTextField(value,onChange,Modifier.fillMaxWidth().padding(vertical=5.dp),label={Text(label)},singleLine=true,
        shape=RoundedCornerShape(16.dp),keyboardOptions=KeyboardOptions(keyboardType=if(numeric)KeyboardType.Decimal else KeyboardType.Text))
}
@Composable fun Choice(
    label: String, selected: String, choices: List<String>,
    leadingIcon: (@Composable (String) -> Unit)? = null,
    onSelect: (String) -> Unit
){
    var open by remember{mutableStateOf(false)}
    Box{
        Row(Modifier.fillMaxWidth().padding(vertical=5.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable{open=true}.padding(14.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)){
            if (selected.isNotBlank()) leadingIcon?.invoke(selected)
            Column(Modifier.weight(1f)){
                Text(label,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text(selected.ifBlank{"Choose"},style=MaterialTheme.typography.titleMedium)
            }
            Glyph("ChevronDown")
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false},modifier=Modifier.heightIn(max=380.dp)){
            for (choice in choices) DropdownMenuItem(
                text = { Text(choice) },
                leadingIcon = leadingIcon?.let { icon -> { icon(choice) } },
                trailingIcon = if (choice == selected && leadingIcon != null) ({ Glyph("Check", 19) }) else null,
                onClick = { open = false; onSelect(choice) }
            )
        }
    }
}
@Composable fun MonthPicker(vm:BuddyModel){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
        SmallButton("ChevronLeft","Previous month"){vm.month=vm.month.minusMonths(1)}
        AnimatedContent(vm.month,label="Month label"){Text(it.format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.ENGLISH)),style=MaterialTheme.typography.titleMedium)}
        IconButton(onClick={vm.month=vm.month.plusMonths(1)},enabled=vm.month<YearMonth.from(vm.today),modifier=Modifier.semantics{contentDescription="Next month"}){Glyph("ChevronRight")}
    }
}
