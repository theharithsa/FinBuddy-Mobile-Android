package app.myfinbuddy.android

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import com.dynatrace.agent.api.EventModifier
import com.dynatrace.agent.api.UserActionConfiguration
import com.dynatrace.android.agent.Dynatrace
import com.dynatrace.android.agent.conf.DataCollectionLevel
import com.dynatrace.android.agent.conf.DynatraceConfigurationBuilder
import com.dynatrace.android.agent.conf.UserPrivacyOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class SmsDiagnostic(val action: String) {
    SETTINGS_OPENED("finbuddy.android.sms.settings.opened"),
    DISCLOSURE_SHOWN("finbuddy.android.sms.disclosure.shown"),
    PERMISSION_NEEDED("finbuddy.android.sms.permission.needed"),
    PERMISSION_REQUESTED("finbuddy.android.sms.permission.requested"),
    PERMISSION_GRANTED("finbuddy.android.sms.permission.granted"),
    PERMISSION_DENIED("finbuddy.android.sms.permission.denied"),
    PERMISSION_SETTINGS_OPENED("finbuddy.android.sms.permission.android_settings"),
    IMPORT_CONSENT_GRANTED("finbuddy.android.sms.import.enabled"),
    IMPORT_DISABLED("finbuddy.android.sms.import.disabled"),
    DEVICE_EXPENSE_ADDED("finbuddy.android.sms.expense.added.device"),
    PERSONAL_EXPENSE_SYNCED("finbuddy.android.sms.expense.synced.personal"),
    PROFILE_EXPENSE_SYNCED("finbuddy.android.sms.expense.synced.profile"),
    HISTORY_SCANNED("finbuddy.android.sms.history.scanned"),
    HISTORY_IMPORT_FINISHED("finbuddy.android.sms.history.import.finished"),
    ATTACHMENT_VIEWED("finbuddy.android.sms.attachment.viewed"),
    ATTACHMENT_REMOVED("finbuddy.android.sms.attachment.removed")
}

/** Named actions use only the fixed names above. Ledger values and SMS fields stay outside this API. */
internal class FinBuddyDiagnostics(private val app: Application) {
    private val prefs = app.getSharedPreferences("finbuddy-diagnostics", Context.MODE_PRIVATE)
    private val optedIn = MutableStateFlow(prefs.getBoolean("usage", false))
    val enabled = optedIn.asStateFlow()
    private var started = false

    @Synchronized
    fun initialize() {
        if (!optedIn.value) return
        try {
            start()
        } catch (_: RuntimeException) {
            // Starting optional diagnostics must never affect the ledger.
        }
    }

    @Synchronized
    fun setEnabled(value: Boolean) {
        prefs.edit { putBoolean("usage", value) }
        optedIn.value = value
        if (value) initialize()
        else if (started) {
            try {
                Dynatrace.applyUserPrivacyOptions(privacyOptions(false))
            } catch (_: RuntimeException) {
                // Suppress app actions immediately. A subsequent launch also skips the agent entirely.
            }
        }
    }

    private fun start() {
        if (!started) {
            Dynatrace.startup(
                app,
                DynatraceConfigurationBuilder(
                    "e112e92b-cc82-4da1-b452-95740ea4c470",
                    "https://bf12470wrz.bf.dynatrace.com/mbeacon"
                )
                    .withUserOptIn(true)
                    .withStartupWithGrailEnabled(true)
                    .withActivityMonitoring(true)
                    .withCrashReporting(false)
                    .withAnrReporting(false)
                    .buildConfiguration()
            )
            Dynatrace.addEventModifier(EventModifier { event ->
                val characteristics = event.optJSONObject("characteristics")
                if (event.optBoolean("characteristics.has_user_interaction") ||
                    characteristics?.optBoolean("has_user_interaction") == true ||
                    event.has("ui_element.name") || event.has("ui_element")
                ) null else event
            })
            started = true
        }
        Dynatrace.applyUserPrivacyOptions(privacyOptions(true))
        Dynatrace.setAutomaticUserActionDetection(false)
    }

    private fun privacyOptions(allowed: Boolean) = UserPrivacyOptions.builder()
        .withDataCollectionLevel(if (allowed) DataCollectionLevel.USER_BEHAVIOR else DataCollectionLevel.OFF)
        .withCrashReportingOptedIn(false)
        .withScreenRecordOptedIn(false)
        .build()

    @Synchronized
    fun record(event: SmsDiagnostic) {
        if (!started || !optedIn.value) return
        try {
            Dynatrace.createUserAction(UserActionConfiguration(event.action)).complete()
        } catch (_: RuntimeException) {
            // An action is independent of the user operation that it measures.
        }
    }
}
