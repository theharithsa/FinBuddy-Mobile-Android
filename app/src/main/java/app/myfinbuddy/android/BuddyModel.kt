package app.myfinbuddy.android

import android.app.Application
import androidx.core.content.edit
import androidx.compose.runtime.*
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.exceptions.ClearCredentialException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import java.io.File
import java.time.LocalTime
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

class BuddyModel(app:Application):AndroidViewModel(app) {
    private val prefs=app.getSharedPreferences("appearance",0)
    val repo by lazy { Repository() }
    private val disk=LocalBooks(app)
    internal val smsImport = (app as BuddyApp).smsImport
    internal val diagnostics = (app as BuddyApp).diagnostics
    val auth:FirebaseAuth? get()=if(BuildConfig.HAS_FIREBASE || BuildConfig.USE_EMULATORS) FirebaseAuth.getInstance() else null
    var font by mutableStateOf(prefs.getString("font",null) ?: "Google Sans")
        private set
    var display by mutableStateOf(prefs.getString("display",null) ?: "System")
        private set
    var palette by mutableStateOf(prefs.getString("palette",null)?.takeIf { it in palettes } ?: "Lavender")
        private set
    internal val activeAccent get() = profile?.paletteName() ?: palette
    internal var iconChoice by mutableStateOf(IconChoice.restore(
        prefs.getString("iconStyle", null), prefs.getString("iconColour", null)))
        private set
    internal var iconUpdateFailed by mutableStateOf(false)
        private set
    private var iconAttempt by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var problem by mutableStateOf<String?>(null)
    var demo by mutableStateOf(false)
        private set
    var local by mutableStateOf(false)
        private set
    // 1.0.0 remembers local mode and skips Welcome. Offer the new option without changing the ledger.
    var offerGoogleSignIn by mutableStateOf(googleAvailable && prefs.getBoolean("local",false) &&
        !prefs.getBoolean("accountOptionsSeen",false))
        private set
    private var accountId by mutableStateOf<String?>(null)
    val cloud get()=accountId!=null && accountId==auth?.currentUser?.uid
    var profileId by mutableStateOf("")
        private set
    val activeProfileName get() = profile?.str("name") ?: if (profileId.isEmpty()) "Personal" else "Shared profile"
    private fun profilePreference() = "selectedProfile/" + checkNotNull(accountId)
    var profileRefreshFailed by mutableStateOf(false)
        private set
    var refreshingProfiles by mutableStateOf(false)
        private set
    private var directoryJob: Job? = null
    var workspaceKey by mutableIntStateOf(0)
        private set
    var hour by mutableIntStateOf(LocalTime.now().hour)
        private set
    var today by mutableStateOf(LocalDate.now())
        private set
    var month by mutableStateOf(YearMonth.from(today))
    var expenseFilter by mutableStateOf("")
    var addExpense by mutableStateOf<Rec?>(null)
    var masked by mutableStateOf(false)
    private var data by mutableStateOf<Books>(emptyMap())
    internal var smsLedger by mutableStateOf(SmsLedgerStatus())
        private set
    internal val smsScope get() = when {
        local -> deviceSmsScope
        cloud -> accountId?.let { cloudSmsScope(it, profileId) }
        else -> null
    }
    internal var smsSettingsBusy by mutableStateOf(false)
        private set
    internal var smsSettingsError by mutableStateOf<Pair<String, String>?>(null)
        private set

    internal fun smsDestinationName(scope: String): String {
        if (scope == deviceSmsScope) return "Private offline ledger"
        val target = SmsCloudDestination.from(scope)?.profileId ?: return "Personal"
        return rows("profiles").firstOrNull { it.str("id") == target }?.str("name") ?: "Selected profile"
    }

    private val demoFiles=mutableMapOf<String,ByteArray>()
    private val history=mutableStateListOf<String>()
    var dest by mutableStateOf("start")
        private set
    var backwards by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set
    val signedInUser get() = if (cloud) auth?.currentUser else null
    val name get()=when {
        demo -> "Sample household"
        local -> "On this device"
        else -> signedInUser?.displayName?.takeIf { it.isNotBlank() } ?: signedInUser?.email ?: "Personal"
    }
    private var retry:Pair<Pair<String,Rec>,String>?=null
    private var work:Job?=null
    private var clearingCredential:Job?=null
    private val authListener=FirebaseAuth.AuthStateListener { client ->
        if(accountId!=null && accountId!=client.currentUser?.uid){
            work?.cancel()
            leaveAccount()
            problem="Your account changed. Sign in again to open your records."
        }
    }
    init {
        when {
            prefs.getBoolean("local",false)->open("local")
            auth?.currentUser!=null->open("cloud")
            else->dest="welcome"
        }
        auth?.addAuthStateListener(authListener)
        val launcher = IconLauncher(app)
        viewModelScope.launch {
            snapshotFlow {
                // Keep the last icon during loading instead of flashing the Personal palette.
                if (profileId.isNotEmpty() && !loaded) null else iconChoice.resolve(activeAccent) to iconAttempt
            }.collectLatest { request ->
                if (request == null) return@collectLatest
                delay(250) // Coalesce rapid swatch taps into a single change on the launcher.
                iconUpdateFailed = !withContext(Dispatchers.IO) {
                    try { launcher.apply(request.first) }
                    catch (e: CancellationException) { throw e }
                    catch (_: RuntimeException) { false }
                }
            }
        }
        observeSmsImports()
    }

    private fun observeSmsImports() = viewModelScope.launch {
        var lastCloudRefresh: Pair<Int, Long>? = null
        snapshotFlow { workspaceKey to smsScope.takeIf { loaded && !busy && canRead("expenses") } }
            .combine(smsImport.changes) { (key, scope), update -> Triple(key, scope, update) }
            .collectLatest { (key, scope, update) ->
                if (scope == null) return@collectLatest
                try {
                    val books = disk.load()
                    if (key != workspaceKey || busy) return@collectLatest
                    val status = books.smsStatus(scope)
                    if (scope == deviceSmsScope) {
                        data = books.offlineWorkspace()
                    } else if (lastCloudRefresh != (key to update) &&
                        status.links.any { id -> rows("expenses").none { it.str("id") == id } }
                    ) {
                        lastCloudRefresh = key to update
                        val expenses = repo.refreshExpenses(requireNotNull(SmsCloudDestination.from(scope)))
                        ensureActive()
                        if (key == workspaceKey && !busy) data = data + ("expenses" to expenses)
                    }
                    if (key == workspaceKey && !busy) smsLedger = status
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // Refresh workspace can retry. An attachment or background sync error stays out of the ledger.
                }
            }
    }

    internal fun checkSmsImport() {
        smsImport.refreshPermission()
        if (cloud) viewModelScope.launch {
            try {
                smsImport.resume()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Keep queued imports in encrypted storage for the next launch.
            }
        }
    }

    internal fun changeSmsSettings(
        scope: String, task: suspend SmsExpenseImport.() -> Unit, done: () -> Unit = {}
    ) {
        if (smsSettingsBusy || scope != smsScope) return
        val key = workspaceKey
        smsSettingsBusy = true
        smsSettingsError = null
        viewModelScope.launch {
            try {
                smsImport.task()
                if (key == workspaceKey && dest == "smsImport") done()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (key == workspaceKey) {
                    smsSettingsError = scope to (if (error is DataApiException) error.message
                        else "Couldn’t update SMS import. Check your connection and try again.").orEmpty()
                }
            } finally {
                smsSettingsBusy = false
            }
        }
    }

    internal suspend fun smsSource(id: String): SmsSource? {
        val scope = smsScope ?: return null
        return smsImport.source(scope, id).takeIf { smsScope == scope }
    }

    internal fun detachSms(id: String, onSuccess: () -> Unit) {
        val scope = smsScope ?: return
        runBusy {
            smsImport.removeSource(scope, id)
            message = "SMS attachment removed"
            onSuccess()
        }
    }
    override fun onCleared() {
        auth?.removeAuthStateListener(authListener)
        super.onCleared()
    }
    fun appearance(family:String=font,mode:String=display,color:String=palette) {
        font=family; display=mode; palette=color
        prefs.edit { putString("font",font); putString("display",display); putString("palette",palette) }
    }
    internal fun selectIcon(choice: IconChoice) {
        iconChoice = choice
        iconUpdateFailed = false
        iconAttempt++
        prefs.edit {
            putString("iconStyle", choice.style.name)
            putString("iconColour", choice.fixedColour)
        }
    }
    internal fun resetAppearance() {
        appearance("Google Sans", "System", "Lavender")
        selectIcon(IconChoice())
    }
    fun dismissGoogleOffer() {
        offerGoogleSignIn=false
        prefs.edit { putBoolean("accountOptionsSeen",true) }
    }
    fun checkDay(){
        hour=LocalTime.now().hour
        val now=LocalDate.now()
        if(today!=now){
            if(month==YearMonth.from(today))month=YearMonth.from(now)
            today=now
        }
    }
    fun go(dest:String) {
        if(this.dest==dest)return
        backwards=false
        if(dest in listOf("home","expenses","savings","more")){
            history.clear()
            if(dest!="home") history.add("home")
        } else history.add(this.dest)
        this.dest=dest
    }
    fun back(){
        backwards=true
        if(addExpense!=null) addExpense=null
        else dest=history.removeLastOrNull() ?: if(loaded)"home" else "welcome"
    }
    fun rows(kind:String)=data[kind].orEmpty()
    val categoryNames get() = (defaultCategoryMarks.keys + rows("categories").map { it.str("name") })
        .filter(String::isNotBlank)
    val appNames get()=(listOf("Cash","Google Pay","PhonePe","Paytm","CRED","MobiKwik","Swiggy","Zomato","UberEats","Dunzo","Amazon","Flipkart","Myntra","Nykaa","BigBasket","Grofers/Blinkit","JioMart","Meesho","Ola","Uber","Rapido","Metro","IRCTC","RedBus","Netflix","Amazon Prime","Disney+ Hotstar","Zee5","SonyLIV","YouTube Premium","Spotify","BookMyShow","Practo","1mg","PharmEasy","BYJU'S","Unacademy","Vedantu","MakeMyTrip","Goibibo","OYO","Airbnb","Other")+rows("apps").map{it.str("name")}+rows("expenses").map {it.str("app")}).filter{it.isNotBlank()}.distinct()
    val profile get()=rows("profiles").find { it.str("id")==profileId }
    fun canRead(kind:String):Boolean {
        if(profileId.isBlank())return true
        val access=profile ?: return false
        if(access.str("role")=="owner")return true
        val tools=access["tools"] as? List<*> ?: return false
        val required=financeKinds[kind]?.grants ?: setOf(if(kind in listOf("schedules","goals","vision"))"finvision" else kind)
        return required.all{it in tools}
    }
    fun canWrite(kind:String)=canRead(kind) && (profileId.isEmpty() || profile?.str("role") in listOf("editor","owner"))
    fun occurrences()=occurrencesFor(rows("bills"),rows("payments"),rows("expenses"),month,minOf(today,month.atEndOfMonth()))
    // Always throw away in-memory drafts before crossing a storage boundary. LocalBooks is untouched.
    private fun resetWorkspace(mode:String?) {
        stopDirectoryRefresh()
        if(accountId!=null)repo.clearSession()
        workspaceKey++
        accountId=if(mode=="cloud")checkNotNull(auth?.currentUser).uid else null
        demo=mode=="demo";local=mode=="local";masked=false
        if(googleAvailable && (!local || !offerGoogleSignIn))dismissGoogleOffer()
        prefs.edit { putBoolean("local",local) }
        data=emptyMap(); history.clear(); demoFiles.clear(); loaded=false
        smsLedger = SmsLedgerStatus()
        smsSettingsError = null
        profileId=if (mode=="cloud") prefs.getString(profilePreference(), "").orEmpty() else ""
        month=YearMonth.from(today);expenseFilter="";addExpense=null
        retry=null; problem=null; message=null; backwards=false
        dest=if(mode==null)"welcome" else "start"
    }
    fun open(mode:String){
        if(busy)return
        require(mode in setOf("local","demo","cloud"))
        if(mode=="cloud" && auth?.currentUser==null)return
        if(mode!="cloud" && auth?.currentUser!=null)leaveAccount()
        resetWorkspace(mode)
        if(demo) { data=sampleData(today);loaded=true;dest="home" }
        else refresh()
    }
    fun exit(){
        if(busy){
            if(loaded || !cloud)return
            work?.cancel()
            busy=false
        }
        leaveAccount()
    }
    private fun leaveAccount(){
        val signedIn=accountId!=null || auth?.currentUser!=null
        resetWorkspace(null)
        if(!signedIn)return
        auth?.signOut()
        if(googleAvailable)clearingCredential=viewModelScope.launch {
            try {
                CredentialManager.create(getApplication<Application>())
                    .clearCredentialState(ClearCredentialStateRequest())
            }catch(_:ClearCredentialException){
                // Firebase has already signed out. The next sign-in always requests an explicit choice.
            }
        }
    }
    private suspend fun reload() {
        val result=when {
            demo->data
            local->disk.load().offlineWorkspace()
            else->{
                check(cloud)
                try {
                    repo.load(profileId)
                } catch (e: DataApiException) {
                    currentCoroutineContext().ensureActive()
                    if (profileId.isEmpty() || e.code != "profile_access") throw e
                    resetProfile("")
                    message = "Access changed. You’re back in Personal."
                    repo.load("")
                }
            }
        }
        currentCoroutineContext().ensureActive()
        profileRefreshFailed=result["warnings"].orEmpty().any { it["kind"]=="profiles" }
        if(cloud) {
            check(accountId == auth?.currentUser?.uid)
            prefs.edit { putString(profilePreference(), profileId) }
            val fresh = result["profiles"]?.find { it.str("id") == profileId }
            if (loaded && profileId.isNotEmpty() && accessChanged(profile, fresh)) resetProfile(profileId)
        }
        data=result
        if(!loaded){loaded=true;dest="home"}
        if (cloud) checkSmsImport()
        result["warnings"]?.firstOrNull()?.str("message")?.let{message=it}
    }
    private fun accessChanged(old: Rec?, new: Rec?) =
        old?.get("role") != new?.get("role") || old?.get("tools") != new?.get("tools")

    private fun stopDirectoryRefresh() {
        directoryJob?.cancel()
        directoryJob = null
        refreshingProfiles = false
        profileRefreshFailed = false
    }

    // Refresh membership on focus and when the switcher opens. Discard late replies on any transition.
    fun refreshProfiles() {
        if (!cloud || !loaded || busy || refreshingProfiles) return
        val currentKey = workspaceKey
        refreshingProfiles = true
        directoryJob = viewModelScope.launch {
            try {
                val latest = repo.profiles()
                ensureActive()
                if (currentKey != workspaceKey || !cloud || busy) return@launch
                val fresh = latest["profiles"]?.find { it.str("id") == profileId }
                profileRefreshFailed = false
                if (profileId.isNotEmpty() && accessChanged(profile, fresh)) {
                    directoryJob = null
                    val next = if (fresh == null) "" else profileId
                    changeProfile { next }
                    message = if (fresh == null) "Access changed. You’re back in Personal." else "Your permissions changed."
                } else {
                    data = data + latest
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                if (currentKey == workspaceKey) {
                    profileRefreshFailed = true
                    protect(e)
                }
            } finally {
                if (currentKey == workspaceKey) refreshingProfiles = false
            }
        }
    }

    fun refresh()=runBusy { reload() }
    fun perform(job:suspend ()->Unit,onSuccess:()->Unit={})=runBusy {
        job()
        retry=null
        onSuccess()
        if(cloud) {
            try { reload() } catch (e:CancellationException) { throw e } catch (failure:Exception) {
                protect(failure)
                problem="Saved. Refresh your workspace to get the latest records."
            }
        }
    }
    private fun protect(error:Exception) {
        if(accountId!=null && error is DataApiException &&
            (error.code=="environment_not_allowed" || error.status==401)){
            leaveAccount()
        }else if(error is DataApiException && error.status in setOf(401,403) && profileId.isNotEmpty()) {
            resetProfile(profileId)
            dest="retry"
        }
    }
    private fun resetProfile(next:String) {
        stopDirectoryRefresh()
        workspaceKey++
        history.clear()
        data=emptyMap()
        smsLedger = SmsLedgerStatus()
        smsSettingsError = null
        addExpense=null
        retry=null
        loaded=false
        profileId=next
        expenseFilter=""
        month=YearMonth.from(today)
        message=null
        problem=null
        backwards=false
        dest="start"
    }
    fun returnToPersonal() {
        if (loaded || !cloud || profileId.isEmpty()) return
        work?.cancel()
        busy = false
        switchProfile("")
    }
    fun switchProfile(next:String) {
        if (!cloud || busy || (loaded && profileId == next)) return
        if (next.isNotEmpty() && rows("profiles").none { it.str("id") == next }) return
        changeProfile { next }
    }
    fun changeProfile(job:suspend ()->String)=runBusy {
        check(cloud)
        val next=job()
        currentCoroutineContext().ensureActive()
        check(cloud)
        repo.clearSession()
        resetProfile(next)
        reload()
    }
    internal fun signIn(action:suspend (FirebaseAuth)->FirebaseUser?) {
        val client=auth ?: return
        if(accountId!=null || demo)return
        runBusy {
            clearingCredential?.join()
            val user=action(client) ?: return@runBusy
            check(user.uid==client.currentUser?.uid)
            resetWorkspace("cloud")
            reload()
        }
    }
    fun runBusy(job:suspend ()->Unit){
        if(busy)return
        if (refreshingProfiles) stopDirectoryRefresh()
        busy=true
        work=viewModelScope.launch(start=CoroutineStart.LAZY){
            try{job()}
            catch(e:CancellationException){throw e}
            catch(e:Exception){
                ensureActive()
                protect(e)
                if(!loaded && dest=="start")dest="retry"
                problem=when(e){
                    is FirebaseAuthException->when(e.errorCode){
                        "ERROR_USER_DISABLED"->"This account is disabled. Contact FinBuddy support for help."
                        "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL"->"Use the Google Account linked to your FinBuddy account."
                        else->"Google sign-in failed. Try again or continue in private offline mode."
                    }
                    is com.google.firebase.FirebaseNetworkException->"Check your internet connection or use FinBuddy offline."
                    is DataApiException->e.message ?: "Request failed. Please retry."
                    is IllegalArgumentException->e.message ?: "Review your details."
                    else->if(local)"Couldn’t open or save your records. Your existing data has been kept." else "We couldn’t complete that request. Check your connection and try again."
                }
            } finally { if (work == coroutineContext[Job]) busy=false }
        }
        work?.start()
    }
    private fun Books.offlineWorkspace() =
        minus(smsImportsKey) + ("planningState" to listOf(mapOf("available" to true, "adopted" to true)))

    private suspend fun replace(prune: Boolean = false, change: (Books) -> Books) {
        data = if (local) disk.update(prune, change).offlineWorkspace() else change(data)
    }
    suspend fun receipt(row:Rec):ByteArray=when {
        demo->checkNotNull(demoFiles[row.str("id")])
        local->disk.receipt(row)
        else->repo.receipt(profileId,row)
    }
    fun save(kind:String,row:Rec,onSuccess:()->Unit={})=perform({
        require(canWrite(kind)){"You no longer have edit access."}
        val id=retry?.takeIf{it.first==(kind to row)}?.second ?: UUID.randomUUID().toString()
        retry=(kind to row) to id
        if(cloud)repo.save(profileId,kind,row,id)
        else {
            check(local||demo)
            val recordId=row.str("id").ifBlank { id }
            var item=row.filterKeys{!it.startsWith("_")}+("id" to recordId)
            if(kind=="expenses") {
                val file=row["_receipt"] as? File
                if (local) {
                    data = disk.saveExpense(item, file, row.flag("_removeReceipt")).offlineWorkspace()
                    return@perform
                }
                if(file!=null){
                    demoFiles[recordId]=withContext(Dispatchers.IO){file.readBytes()}
                    item=item+mapOf("hasReceipt" to true,"receiptFileName" to "receipt."+file.extension,"attachment" to recordId)
                } else if(row.flag("_removeReceipt")) {
                    item=item+mapOf("hasReceipt" to false,"receiptFileName" to null,"attachment" to null)
                    demoFiles.remove(recordId)
                }
            }
            replace { it.upsert(kind, item) }
        }
    },{message="Saved";onSuccess()})
    fun delete(kind:String,id:String,onSuccess:()->Unit={})=perform({
        require(canWrite(kind)){"You no longer have edit access."}
        if (cloud) {
            repo.delete(profileId,kind,id)
            if (kind == "expenses" && id in smsLedger.links) smsScope?.let { smsImport.removeSource(it, id) }
        } else {
            replace(prune = kind == "expenses") { books ->
                var next = books + (kind to books[kind].orEmpty().filterNot { it.str("id") == id })
                if (kind == "expenses") {
                    next = next + ("payments" to books["payments"].orEmpty().filterNot { it.str("expenseId") == id })
                    next = next.removeSmsSource(deviceSmsScope, id)
                    demoFiles.remove(id)
                }
                if (kind == "goals") next += ("schedules" to books["schedules"].orEmpty().map {
                    if (it.str("goalId") == id) it + ("goalId" to null) else it
                })
                next
            }
        }
    },{message="Removed";onSuccess()})
    fun pay(bill:Rec,dueDate:String,paidOn:String,expenseId:String?,onSuccess:()->Unit={})=perform({
        require(canWrite("payments")){"You need permission for bills and expenses."}
        if(cloud)repo.pay(profileId,bill,dueDate,paidOn,expenseId,UUID.randomUUID().toString())
        else replace { it.recordPayment(bill,dueDate,paidOn,expenseId) }
    },{message="Payment recorded";onSuccess()})
}
