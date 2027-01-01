package app.myfinbuddy.android

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable fun Brand(){
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
        Image(painterResource(R.drawable.buddy),null,Modifier.size(33.dp),colorFilter=ColorFilter.tint(MaterialTheme.colorScheme.primary))
        Text("FinBuddy",fontSize=23.sp,fontWeight=FontWeight.Bold,letterSpacing=(-.8).sp)
    }
}

// Reuse decoded artwork between Welcome and Home and on return from other tabs.
// The cache lives for one activity and keeps at most one set of layers.
internal val LocalLandscapeCache = staticCompositionLocalOf<android.util.LruCache<Int, ImageBitmap>> {
    error("Landscape requires a workspace")
}

@Composable fun Landscape(modifier:Modifier){
    val cache=LocalLandscapeCache.current
    val resources=LocalResources.current
    Crossfade(LocalNight.current,modifier,tween(450),label="Sky") {night->
        val rise=remember{Animatable(0f)}
        LaunchedEffect(Unit){rise.animateTo(1f,tween(900,easing=LinearOutSlowInEasing))}
        Box(Modifier.fillMaxSize()){
            @Composable fun layer(day:Int,dark:Int,moveX:Float=0f,moveY:Float=0f) {
                val id=if(night)dark else day
                val bitmap=remember(resources,id){
                    cache[id] ?: ImageBitmap.imageResource(resources,id).also {
                        it.prepareToDraw()
                        cache.put(id,it)
                    }
                }
                Image(bitmap,null,Modifier.matchParentSize().graphicsLayer{
                    translationX=moveX.dp.toPx()*(1-rise.value)
                    translationY=moveY.dp.toPx()*(1-rise.value)
                },contentScale=ContentScale.FillBounds)
            }
            layer(R.drawable.sky_day,R.drawable.sky_night)
            layer(R.drawable.sun_day,R.drawable.sun_night,0f,25f)
            layer(R.drawable.land_day,R.drawable.land_night)
            layer(R.drawable.birds_day,R.drawable.birds_night,-24f,8f)
        }
    }
}

@Composable private fun RowScope.Metric(vm:BuddyModel,label:String,value:String,icon:String,color:Color,dest:String){
    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable{vm.go(dest)}.padding(vertical=6.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)){
            Glyph(icon,16,color)
            Text(label,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value,fontWeight=FontWeight.SemiBold,letterSpacing=(-.4).sp,fontSize=when{ value.length>=10->12.sp;value.length>=8||vm.font=="Source Code Pro"->15.sp;else->17.sp },textAlign=TextAlign.Center)
    }
}
@Composable fun Home(vm:BuddyModel){
    val month=vm.month
    val through=minOf(month.atEndOfMonth(),vm.today).toString()
    fun inRange(r:Rec)=r.str("date").take(10) in month.atDay(1).toString()..through
    val expenses=vm.rows("expenses").filter(::inRange).sortedByDescending { it.str("date") }
    val income=vm.rows("income").filter(::inRange).sumOf{it.long("amountPaise")}
    val spent=expenses.sumOf{it.cost()}
    val open=vm.occurrences().filter{it.expense==null}
    val due=open.sumOf{it.bill.long("amountPaise")}
    val balance=income-spent-due
    val allowed=listOf("income","bills","expenses").all(vm::canRead)
    val colors=MaterialTheme.colorScheme
    var info by remember{mutableStateOf(false)}
    var picker by remember{mutableStateOf(false)}
    var selected by remember{mutableStateOf<Rec?>(null)}
    fun value(n:Long)=if(vm.masked)"₹ ••••" else money(n)
    val today=vm.today
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp).padding(bottom=20.dp)){
        HomeHeader(vm)
        if(allowed){
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(27.dp)).background(colors.surfaceContainerLow)){
                BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min=195.dp)){
                    val narrow=maxWidth<335.dp
                    Landscape(Modifier.matchParentSize())
                    CompositionLocalProvider(LocalContentColor provides if(LocalNight.current)Color.White else Color(0xFF272043)){
                        Column(Modifier.padding(start=18.dp,top=6.dp,end=12.dp,bottom=62.dp)){
                            Row(Modifier.clip(CircleShape).clickable{picker=true}.heightIn(min=45.dp),verticalAlignment=Alignment.CenterVertically){
                                Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.ENGLISH)),style=MaterialTheme.typography.labelLarge)
                                Glyph("ChevronDown",19)
                            }
                            key(vm.masked){
                                AnimatedContent(value(balance),transitionSpec={
                                    (slideInVertically(tween(300)){it/2}+fadeIn()) togetherWith (slideOutVertically(tween(200)){-it/2}+fadeOut())
                                },label="Balance"){
                                    val length=it.length+(if(vm.font=="Source Code Pro")2 else 0)
                                    val size=when{length>=12->24; length>=9->31; narrow||length>=8->38;else->46}
                                    Text(it,fontSize=size.sp,lineHeight=(size+4).sp,letterSpacing=(-1.6).sp,fontWeight=FontWeight.SemiBold)
                                }
                            }
                            Row(Modifier.clip(CircleShape).clickable { info=true }.heightIn(min=41.dp),verticalAlignment=Alignment.CenterVertically){
                                Text("Left after bills",style=MaterialTheme.typography.labelLarge)
                                Spacer(Modifier.width(6.dp));Glyph("CircleHelp",16)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal=3.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
                    Metric(vm,"Income",value(income),"ArrowDownLeft",if(LocalNight.current)Color(0xFF83E9C2) else Color(0xFF087054),"income")
                    VerticalDivider(Modifier.height(37.dp))
                    Metric(vm,"Spent",value(spent),"ArrowDownRight",if(LocalNight.current)Color(0xFFFFA999) else Color(0xFFAE442F),"expenses")
                    VerticalDivider(Modifier.height(37.dp))
                    Metric(vm,"Bills due",value(due),"CalendarDays",colors.primary,"bills")
                }
            }
            AnimatedVisibility(vm.local && vm.offerGoogleSignIn) {
                Column(Modifier.padding(top=12.dp)) {
                    Panel {
                        Text("Open your web account with Google. Your private records stay on this phone.",
                            style=MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(10.dp))
                        GoogleSignIn(vm)
                        TextButton(onClick=vm::dismissGoogleOffer,modifier=Modifier.align(Alignment.CenterHorizontally)){
                            Text("Stay offline")
                        }
                    }
                }
            }
            if(income==0L && vm.canWrite("income")){
                Section("Your month")
                Item("Wallet","Record income","Add money you’ve received",tone="mint"){vm.go("income")}
            }
        }else {
            Panel("purple"){
                Text(vm.activeProfileName,style=MaterialTheme.typography.titleLarge)
                val role=if(vm.profile?.str("role")=="viewer")"View only" else "Can edit"
                Text(role + " · " + vm.profile?.toolNames().orEmpty(),style=MaterialTheme.typography.bodyMedium)
            }
            if(vm.canRead("income"))Item("Wallet","Income",value=value(income)){vm.go("income")}
        }
        if (vm.hasMoneyReports()) {
            Spacer(Modifier.height(10.dp))
            Item("Sparkles", "Money reports", "Spending, budgets and savings", tone = "purple") { vm.go("reports") }
        }
        AssistantEntry(vm)
        if(vm.canRead("bills") && !vm.canRead("expenses")){
            Item("CalendarDays","Bills & EMIs","View schedules"){vm.go("bills")}
        } else if(vm.canRead("bills")){
            Section("Up next","Bills & EMIs"){vm.go("bills")}
            val upcoming=open.firstOrNull()
            if(upcoming==null)Item("CalendarDays",if(vm.rows("bills").isEmpty())"No bills scheduled" else "All caught up","View bills and schedules"){vm.go("bills")}
            else {
                val date=LocalDate.parse(upcoming.dueDate)
                val days=date.toEpochDay()-today.toEpochDay()
                val narrow=with(LocalDensity.current) {
                    LocalWindowInfo.current.containerSize.width.toDp().value / fontScale < 370f
                }
                val amount=value(upcoming.bill.long("amountPaise"))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(colors.surfaceContainerLow)
                    .clickable{vm.go("bills")}.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Column(Modifier.background(colors.surface,RoundedCornerShape(13.dp)).padding(9.dp,5.dp),horizontalAlignment=Alignment.CenterHorizontally){
                        Text(date.dayOfMonth.toString(),style=MaterialTheme.typography.titleLarge,color=colors.primary)
                        Text(date.format(DateTimeFormatter.ofPattern("MMM",Locale.ENGLISH)).uppercase(),style=MaterialTheme.typography.labelSmall,color=colors.primary)
                    }
                    Column(Modifier.weight(1f)){
                        Text(upcoming.bill.str("name"),style=MaterialTheme.typography.titleMedium)
                        Text(when{days<0->"Overdue";days==0L->"Due today";days==1L->"Due tomorrow";else->"Due in $days days"},
                            color=if(days<0)colors.error else colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                        if(narrow)Text(amount,style=MaterialTheme.typography.titleMedium)
                    }
                    if(!narrow) Text(amount,Modifier.widthIn(max=124.dp),style=MaterialTheme.typography.titleMedium)
                    Glyph("ChevronRight",18)
                }
            }
        }
        if(vm.canRead("expenses")){
            Section("Recent expenses","See all"){vm.go("expenses")}
            if(expenses.isEmpty()){
                Text("No expenses yet this month.",color=colors.onSurfaceVariant)
                if(vm.canWrite("expenses"))Action("Add expense"){vm.addExpense=emptyMap()}
            }
            expenses.take(3).forEachIndexed{i,r->
                val category=r.str("category")
                val (ic,tone)=vm.categoryMark(category)
                val day=r.str("date").ledgerDate
                val label=if(day==today)"Today" else day?.format(DateTimeFormatter.ofPattern("d MMM",Locale.ENGLISH)).orEmpty()
                if(i>0)HorizontalDivider(Modifier.padding(start=56.dp),thickness=.5.dp)
                Item(ic,r.str("description").ifBlank{category},"$label · $category","−"+value(r.cost()),tone){ selected=r }
            }
        }
        if(vm.canRead("holdings")){
            Section("Set aside","Savings"){vm.go("savings")}
            Item("Landmark","Recorded savings","Latest values",value(vm.rows("holdings").sumOf{it.long("amountPaise")}),"mint"){vm.go("savings")}
        }
        if(vm.canRead("goals"))Item("Target","FinVision","Plan a savings goal"){vm.go("vision")}
        if(vm.canRead("expenses"))Item("ChartNoAxesCombined","Overview","Compare months",tone="blue"){vm.go("overview")}
        if(vm.canRead("budgets"))Item("CircleGauge","Category budgets",tone="peach"){vm.go("budgets")}
        if(vm.demo)Text("Sample household · Changes reset when you leave.",style=MaterialTheme.typography.bodySmall)
    }
    selected?.let { LedgerDetails(vm,it){ selected=null } }
    if(picker) LedgerSheet("Choose a month",false,{picker=false}){finish->
        MonthPicker(vm)
        Action("This month",secondary=true){vm.month=YearMonth.from(today);finish()}
        Action("Done"){finish()}
    }
    if(info) LedgerSheet("Left after bills",false,{info=false}){finish->
        for((label,num) in listOf("Income received" to income,"Expenses logged" to -spent,"Unpaid bills" to -due,"Estimate" to balance)){
            Row(Modifier.fillMaxWidth().padding(vertical=4.dp),horizontalArrangement=Arrangement.SpaceBetween){
                Text(label);Text(value(num),style=MaterialTheme.typography.titleMedium)
            }
        }
        Text("Recording a payment moves it from bills due to expenses. Your savings stay separate.")
        Action("Got it"){finish()}
    }
}
