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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable fun MoreScreen(vm:BuddyModel,dest:String){
    when(dest){
        "categories","people","templates"->LibraryScreen(vm,dest)
        "settings"->Settings(vm)
        "smsImport"->SmsSettings(vm)
        "smsHistory"->SmsHistoryScreen(vm)
        "licenses"->Licenses(vm)
        "profiles"->ProfileScreen(vm)
        else->Page("More",vm,false,{SmallButton("Settings","Settings"){vm.go("settings")}}){
            if (vm.cloud) {
                AccountSummary(vm)
                ProfilesLink(vm)
            } else Item(if(vm.local)"LockKeyhole" else "User",vm.name,
                if (vm.demo) "Changes reset when you leave" else "Private offline mode") {vm.go("settings")}
            if(vm.local && googleAvailable) OfflineSignIn(vm)
            Section("Money tools")
            AssistantEntry(vm)
            if(vm.hasMoneyReports())Item("Sparkles","Money reports","Monthly, quarterly and yearly",tone="purple"){vm.go("reports")}
            if(vm.canRead("goals"))Item("Target","FinVision","Goals and forecasts"){vm.go("vision")}
            if(vm.canRead("income"))Item("Wallet","Income","Money received",tone="mint"){vm.go("income")}
            if(vm.canRead("bills"))Item("CalendarDays","Bills & EMIs","Due and paid",tone="peach"){vm.go("bills")}
            if(vm.canRead("budgets"))Item("CircleGauge","Budgets","Category limits",tone="mint"){vm.go("budgets")}
            if(vm.canRead("expenses")){
                Item("ChartNoAxesCombined","Overview","Compare months",tone="blue"){vm.go("overview")}
                Item("Repeat2","Recurring","Expense templates",tone="yellow"){vm.go("templates")}
            }
            Section("Your FinBuddy")
            if(vm.canRead("expenses")){
                Item("Shapes","Categories",tone="pink"){vm.go("categories")}
                Item("Users","People",tone="blue"){vm.go("people")}
            }
            Item("Settings","Settings","Appearance and account"){vm.go("settings")}
            if(vm.cloud)Item("RefreshCw","Refresh workspace"){vm.refresh()}
            val uri=LocalUriHandler.current
            Item("CircleHelp","Help center","myfinbuddy.app",tone="mint"){uri.openUri("https://myfinbuddy.app/docs/")}
            Item("LogOut",if(vm.demo)"Leave sample" else if(vm.local)"Switch workspace" else "Sign out"){vm.exit()}
        }
    }
}

@Composable private fun OfflineSignIn(vm:BuddyModel){
    GoogleSignIn(vm)
    Text("Open your online account. Your private records stay on this phone and won’t be uploaded.",
        Modifier.padding(horizontal=4.dp,vertical=6.dp),style=MaterialTheme.typography.bodySmall,
        color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable private fun Settings(vm:BuddyModel){
    var selectFont by remember{mutableStateOf(false)}
    val cs=MaterialTheme.colorScheme
    val uri=LocalUriHandler.current
    Page("Settings",vm){
        Section("Expenses")
        SmsSettingsLink(vm)
        Section("Display")
        Row(Modifier.fillMaxWidth().background(cs.surfaceContainerLow,RoundedCornerShape(17.dp)).padding(4.dp)){
            for(mode in listOf("Light","Dark","System")){
                val active=vm.display==mode
                val fill by animateColorAsState(if(active)cs.surface else Color.Transparent,label="Mode selection")
                Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(fill)
                    .semantics{selected=active}.clickable{vm.appearance(mode=mode)}.heightIn(min=48.dp),contentAlignment=Alignment.Center){
                    Text(mode,style=MaterialTheme.typography.titleSmall,color=if(active)cs.primary else cs.onSurfaceVariant)
                }
            }
        }
        Section("Appearance")
        Column(Modifier.fillMaxWidth().border(1.dp,cs.outlineVariant,RoundedCornerShape(22.dp)).padding(16.dp)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                Text(if (vm.profileId.isEmpty()) "Palette" else "Personal palette",style=MaterialTheme.typography.titleMedium)
                Text(vm.palette,style=MaterialTheme.typography.bodyMedium)
            }
            if (vm.profileId.isNotEmpty()) {
                Text("This shared profile uses its own colour. Your choice below applies to Personal.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            AccentSwatches(vm.palette) { vm.appearance(color = it) }
            HorizontalDivider(Modifier.padding(vertical=8.dp))
            IconSettings(vm)
            HorizontalDivider(Modifier.padding(vertical=8.dp))
            Row(Modifier.fillMaxWidth().heightIn(min=58.dp).clip(RoundedCornerShape(14.dp)).clickable{selectFont=true},verticalAlignment=Alignment.CenterVertically){
                Text("Font",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                Text(vm.font,Modifier.widthIn(max=190.dp),style=MaterialTheme.typography.labelLarge,color=cs.primary)
                Glyph("ChevronDown",21,cs.primary)
            }
            AnimatedContent(vm.font,label="Font preview"){font->
                Text("FinBuddy  ·  ₹1,23,456.78",fontFamily=families[font],style=MaterialTheme.typography.bodyLarge)
            }
            Text("Applies immediately on this device.",Modifier.padding(top=6.dp),style=MaterialTheme.typography.bodySmall,color=cs.onSurfaceVariant)
            TextButton(onClick=vm::resetAppearance){Text("Reset appearance")}
        }
        Section("Account")
        if(vm.cloud){
            AccountSummary(vm)
            ProfilesLink(vm)
            Text("Changes sync to the selected profile on the web. Sign out to open your private offline ledger.",
                style=MaterialTheme.typography.bodyMedium)
            Item("RefreshCw","Refresh workspace"){vm.refresh()}
            Item("Trash2","Request account deletion","View instructions and contact the maintainer",tone="peach"){
                uri.openUri(deletionUrl)
            }
        } else {
            Text(if(vm.demo)"The sample is temporary. Leaving clears sample changes." else "Private offline mode keeps your records encrypted on this phone. Uninstalling removes them.",style=MaterialTheme.typography.bodyMedium)
            if(vm.local && googleAvailable) {
                Spacer(Modifier.height(14.dp))
                OfflineSignIn(vm)
            }
        }
        Item("LogOut",if(vm.demo)"Leave sample" else if(vm.local)"Switch workspace" else "Sign out"){vm.exit()}
        Section("Privacy")
        AndroidDiagnosticsSetting(vm)
        Section("About")
        Item("Shield","Privacy policy","myfinbuddy.app",tone="mint"){uri.openUri(privacyUrl)}
        Item("Book","Terms and conditions"){uri.openUri("https://myfinbuddy.app/docs/terms-and-conditions.html")}
        Item("FileText","Open-source notices","FinBuddy "+BuildConfig.VERSION_NAME){vm.go("licenses")}
    }
    if(selectFont) LedgerSheet("Choose a font",false,{selectFont=false}){finish->
        families.forEach { (name,family)->
            val checked=name==vm.font
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(if(checked)cs.primaryContainer else Color.Transparent)
                .semantics{selected=checked}.clickable { vm.appearance(family=name);finish() }
                .heightIn(min=56.dp).padding(horizontal=16.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
                Text(name,Modifier.weight(1f),fontFamily=family,fontWeight=FontWeight.SemiBold,fontSize=17.sp)
                if(checked)Glyph("Check",22,cs.primary)
            }
        }
    }
}

@Composable private fun Licenses(vm:BuddyModel){
    val ctx=LocalContext.current
    val list=remember {ctx.assets.list("licenses")?.toList().orEmpty()}
    var selected by remember{mutableStateOf(list.firstOrNull().orEmpty())}
    Page("Notices",vm){
        Choice("License",selected,list){selected=it}
        Text(remember(selected){ctx.assets.open("licenses/$selected").bufferedReader().use{it.readText()}},style=MaterialTheme.typography.bodySmall)
    }
}
