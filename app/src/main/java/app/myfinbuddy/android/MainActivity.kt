package app.myfinbuddy.android

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage

class BuddyApp:Application(){
    internal val smsImport by lazy { SmsExpenseImport(this) }
    internal val diagnostics by lazy { FinBuddyDiagnostics(this) }

    override fun onCreate(){
        super.onCreate()
        diagnostics.initialize()
        if(BuildConfig.USE_EMULATORS){
            check(BuildConfig.DEBUG && !BuildConfig.HAS_FIREBASE)
            FirebaseApp.initializeApp(this,FirebaseOptions.Builder()
                .setApplicationId("1:1234567890:android:0acafe0000")
                .setProjectId("demo-finbuddy").setApiKey("demo-finbuddy")
                .setStorageBucket("demo-finbuddy.appspot.com").build())
            FirebaseAuth.getInstance().useEmulator("127.0.0.1",9099)
            FirebaseFirestore.getInstance().useEmulator("127.0.0.1",8080)
            FirebaseStorage.getInstance().useEmulator("127.0.0.1",9199)
        }
        if(BuildConfig.HAS_FIREBASE || BuildConfig.USE_EMULATORS){
            val db=FirebaseFirestore.getInstance()
            db.firestoreSettings=com.google.firebase.firestore.FirebaseFirestoreSettings.Builder(db.firestoreSettings)
                .setLocalCacheSettings(com.google.firebase.firestore.MemoryCacheSettings.newBuilder().build()).build()
        }
    }
}
class FinBuddyActivity:ComponentActivity(){
    private val vm:BuddyModel by viewModels()
    override fun onCreate(savedInstanceState:Bundle?){
        installSplashScreen()
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                vm.checkDay()
                vm.checkSmsImport()
                if (vm.loaded && vm.cloud) vm.refreshProfiles()
                while (true) {
                    delay(15_000)
                    vm.checkDay()
                    if (vm.profileId.isNotEmpty()) vm.refreshProfiles()
                }
            }
        }
        enableEdgeToEdge()
        setContent {
            BuddyTheme(vm) {
                val view=LocalView.current
                val darkBars = LocalNight.current || vm.dest == "reports"
                SideEffect{
                    WindowCompat.getInsetsController(window,view).apply {
                        isAppearanceLightStatusBars = !darkBars
                        isAppearanceLightNavigationBars = !darkBars
                    }
                }
                val scenes=remember { android.util.LruCache<Int,ImageBitmap>(4) }
                CompositionLocalProvider(LocalLandscapeCache provides scenes) {
                    LaunchTransition {
                        AccountPhotoProvider(vm.signedInUser) {
                            // Dispose drafts, detail sheets and outgoing animations before drawing another ledger.
                            key(vm.workspaceKey, vm.profileId, vm.cloud, vm.local, vm.demo) { Workspace(vm) }
                            SmsPermissionOnLaunch(vm)
                        }
                    }
                }
            }
        }
    }
}

private val tabs=listOf("home","expenses","add","savings","more")
private val symbols=listOf("House","ReceiptText","Plus","Landmark","LayoutDashboard")
@Composable private fun Dock(vm:BuddyModel){
    val selected=when(vm.dest){
        "home","income","bills"->"home"
        "expenses"->"expenses"
        "savings","vision"->"savings"
        else->"more"
    }
    Column {
        HorizontalDivider(thickness=.7.dp)
        Row(Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal=7.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
            tabs.forEachIndexed{index,tab->
                val active=tab==selected
                if(tab=="add"){
                    if(vm.canWrite("expenses")){
                        Box(Modifier.weight(1f),contentAlignment=Alignment.Center){
                            val rotation by animateFloatAsState(if(vm.addExpense!=null)45f else 0f,spring(.7f),label="Add opens")
                            FloatingActionButton(onClick={vm.addExpense=emptyMap()},shape=RoundedCornerShape(20.dp),
                                modifier=Modifier.size(56.dp).semantics{contentDescription="Add expense"},
                                containerColor=MaterialTheme.colorScheme.primary,contentColor=MaterialTheme.colorScheme.onPrimary){
                                Box(Modifier.graphicsLayer{rotationZ=rotation}){Glyph("Plus",31)}
                            }
                        }
                    }
                } else if(tab !in listOf("expenses","savings") || vm.canRead(if(tab=="savings")"holdings" else "expenses")){
                    val color by animateColorAsState(if(active)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,label="Tab ink")
                    val fraction by animateFloatAsState(if(active)1f else .52f,spring(.69f),label="Active tab")
                    val opacity by animateFloatAsState(if(active)1f else 0f,label="Selection fade")
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable{vm.go(tab)}
                        .semantics{ this.selected=active }.padding(vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally){
                        Box(Modifier.width(58.dp).height(33.dp),contentAlignment=Alignment.Center){
                            Box(Modifier.matchParentSize().graphicsLayer{scaleX=fraction;alpha=opacity}
                                .background(MaterialTheme.colorScheme.primaryContainer,CircleShape))
                            Glyph(symbols[index],23,color)
                        }
                        Text(tab.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall,
                            color = color, maxLines = 1, autoSize = TextAutoSize.StepBased(9.sp, 12.sp))
                    }
                }
            }
        }
    }
}
@Composable private fun Workspace(vm:BuddyModel) {
    val snacks=remember{SnackbarHostState()}
    LaunchedEffect(vm.message){
        val msg=vm.message ?: return@LaunchedEffect
        snacks.showSnackbar(msg,duration=SnackbarDuration.Short)
        vm.message=null
    }
    BackHandler(enabled=vm.dest !in listOf("home","welcome","start","retry") && vm.addExpense==null){vm.back()}
    var calendarOpen by rememberSaveable(vm.dest) { mutableStateOf(false) }
    val reportOpen = vm.dest == "reports"
    Scaffold(bottomBar={if(vm.loaded && !reportOpen && !calendarOpen && vm.dest != "assistant") Dock(vm)},snackbarHost={SnackbarHost(snacks, if (vm.dest == "assistant") Modifier.padding(bottom = 84.dp) else Modifier)}) {pad->
        // Report artwork extends behind the system bars. The reader insets its own controls.
        val insets = if (reportOpen) Modifier else Modifier.padding(pad).consumeWindowInsets(pad)
        Box(Modifier.fillMaxSize().then(insets).imePadding(),contentAlignment=Alignment.TopCenter) {
            AnimatedContent(targetState=vm.dest,modifier=Modifier.widthIn(max=if(reportOpen) Dp.Infinity else 680.dp).fillMaxHeight(),
                transitionSpec={
                    if (initialState == "start" || targetState == "start") {
                        (fadeIn(tween(260)) + slideInVertically(tween(340, easing = LinearOutSlowInEasing)) { it/38 })
                            .togetherWith(fadeOut(tween(170)))
                    } else {
                        val reverse=vm.backwards || (initialState in tabs && targetState in tabs && tabs.indexOf(initialState)>tabs.indexOf(targetState))
                        val sign=if(reverse)-1 else 1
                        (slideInHorizontally(tween(360,easing=FastOutSlowInEasing)){sign*it/7}+fadeIn(tween(215,55,LinearEasing))) togetherWith
                            (slideOutHorizontally(tween(250)){-sign*it/11}+fadeOut(tween(205,easing=LinearEasing)))
                    }
                },label="Workspace navigation") {dest->
                when {
                    dest=="start" -> LoadingWorkspace(vm)
                    dest=="retry"->Column(Modifier.padding(24.dp)){
                        Text("Couldn’t open workspace",style=MaterialTheme.typography.headlineMedium)
                        Action("Try again",!vm.busy){vm.refresh()}
                        if(vm.profileId.isNotBlank())Action("Open Personal",!vm.busy,true){vm.switchProfile("")}
                        Action("Back to sign in",!vm.busy,true){vm.exit()}
                    }
                    dest=="welcome"->SignIn(vm)
                    !vm.loaded->Unit
                    dest=="home"->Home(vm)
                    dest=="reports"->MoneyReportsScreen(vm)
                    dest=="assistant"->MoneyAssistantScreen(vm)
                    dest=="expenses"->LedgerExpenses(vm, calendarOpen) { calendarOpen = it }
                    dest=="income"->LedgerIncome(vm)
                    dest=="bills"->LedgerBills(vm)
                    dest in listOf("savings","vision","budgets","overview")->PlanningScreen(vm,dest)
                    else->MoreScreen(vm,dest)
                }
            }
            androidx.compose.animation.AnimatedVisibility(vm.busy && vm.loaded,
                enter = fadeIn(tween(160)) + expandVertically(expandFrom = Alignment.Top),
                exit = fadeOut(tween(160)) + shrinkVertically(shrinkTowards = Alignment.Top)) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
    if(vm.loaded && vm.addExpense!=null && vm.canWrite("expenses"))ExpenseSheet(vm)
    vm.problem?.let{msg->
        AlertDialog(onDismissRequest={vm.problem=null},title={Text("FinBuddy")},text={Text(msg)},
            confirmButton={TextButton(onClick={vm.problem=null}){Text("OK")}})
    }
}
