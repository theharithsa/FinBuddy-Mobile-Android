---
name: service-android
description: Maintain the native FinBuddy app built with Kotlin and Jetpack Compose, including private ledgers, Google sign-in, shared profiles, and SMS expense import.
---

# FinBuddy Android service

For the Android landing page use only sample screens from the Play listing or review fixtures. Check for private data before publishing. Verify the six landscape and screenshot groups against the generated host page and hash each added PNG in the web integration lock. No Kotlin or Play release is needed for site-only changes.

Maintain the Android tour in integration/site/android.html and android.css. Match the live navigation, permissions and local storage model. Test both Home illustrations and both example totals. Keep the integration API and privacy files outside visual changes.

This checkout builds the Kotlin and Jetpack Compose client with package `app.myfinbuddy.android`. Current version, SDK levels and Firebase configuration checks are in [app/build.gradle](../../app/build.gradle). Use the [service continuation](continuation.md) for dated source, test and release evidence.

| Work area | Start here |
| --- | --- |
| Application, navigation and state | [MainActivity.kt](../../app/src/main/java/app/myfinbuddy/android/MainActivity.kt), [BuddyModel.kt](../../app/src/main/java/app/myfinbuddy/android/BuddyModel.kt) |
| Sign-in and shared access | [Accounts.kt](../../app/src/main/java/app/myfinbuddy/android/Accounts.kt), [Profiles.kt](../../app/src/main/java/app/myfinbuddy/android/Profiles.kt) |
| Private device storage | [LocalBooks.kt](../../app/src/main/java/app/myfinbuddy/android/LocalBooks.kt) |
| Firebase and shared API | [Repository.kt](../../app/src/main/java/app/myfinbuddy/android/Repository.kt), [DataPersonal.kt](../../app/src/main/java/app/myfinbuddy/android/DataPersonal.kt), [DataTransport.kt](../../app/src/main/java/app/myfinbuddy/android/DataTransport.kt) |
| Ledger and planning logic | [Domain.kt](../../app/src/main/java/app/myfinbuddy/android/Domain.kt), [PlanMath.kt](../../app/src/main/java/app/myfinbuddy/android/PlanMath.kt) |
| Ask FinBuddy, expense suggestions and local training | [Model and reproduction](../../tools/assistant/README.md), [Kotlin decoder](../../app/src/main/java/app/myfinbuddy/android/FinBuddyLanguageModel.kt), [retrieval](../../app/src/main/java/app/myfinbuddy/android/MoneyAssistant.kt), [Compose screen](../../app/src/main/java/app/myfinbuddy/android/MoneyAssistantScreen.kt) |
| Agent welcome, icon and permission-filtered prompts | [AssistantMark.kt](../../app/src/main/java/app/myfinbuddy/android/AssistantMark.kt) and [AssistantExamples.kt](../../app/src/main/java/app/myfinbuddy/android/AssistantExamples.kt) |
| Conversation, optional chat and reviewed actions | [Thread and follow-ups](../../app/src/main/java/app/myfinbuddy/android/MoneyConversation.kt), [download and runtime](../../app/src/main/java/app/myfinbuddy/android/LocalChat.kt), [proposal planner](../../app/src/main/java/app/myfinbuddy/android/MoneyActions.kt), [review](../../app/src/main/java/app/myfinbuddy/android/AssistantReview.kt), [release rules](../../app/assistant-rules.pro) |
| Spending calendar and money reports | [MoneyInsights.kt](../../app/src/main/java/app/myfinbuddy/android/MoneyInsights.kt), [SpendingCalendar.kt](../../app/src/main/java/app/myfinbuddy/android/SpendingCalendar.kt), [MoneyReports.kt](../../app/src/main/java/app/myfinbuddy/android/MoneyReports.kt), [ReportStories.kt](../../app/src/main/java/app/myfinbuddy/android/ReportStories.kt) |
| SMS permissions and expense import | [SMS import contract](references/sms-import.md) |
| Hosted Android API, install page, and disclosure | [Hosted Android source](../../integration/README.md) |
| Receipt recognition and files | [LedgerRecognition.kt](../../app/src/main/java/app/myfinbuddy/android/LedgerRecognition.kt), [LedgerFiles.kt](../../app/src/main/java/app/myfinbuddy/android/LedgerFiles.kt) |
| Appearance and launcher aliases | [AppIcons.kt](../../app/src/main/java/app/myfinbuddy/android/AppIcons.kt), [AndroidManifest.xml](../../app/src/main/AndroidManifest.xml) |

Google Credential Manager and Firebase Auth establish a signed-in session. Personal's regular ledger uses owner-scoped Firestore and Storage. Shared profiles use the membership API and its current permissions. Both signed-in destinations use the SMS import API for assignments and imported expenses. Recovery from a failed shared request must respect the selected account and profile. Keep the user in control of which ledger receives each record.

Private records and attachments are encrypted locally using Android Keystore. Keep the private ledger independent of cloud sign-in and the sample workspace. Verify a same-package update over a prior test installation to check data retention. An uninstall or storage reset removes private data.

For device tests, use [project-testing](../project-testing/SKILL.md). For changes to telemetry or distribution, use [project-observability](../project-observability/SKILL.md) or [project-deployment](../project-deployment/SKILL.md). The [web repository](https://github.com/theharithsa/finbuddy) owns shared server-side access, data contracts, and hosting. It consumes the Android-specific API and website source from a pinned revision of this repository. Keep the Android landing path, its existing `#join` fragment, `#android-closed-beta` privacy anchor and reviewer video URLs stable. Public install buttons go straight to the Play details page. Keep a separate web sign-in link for devices without a visible listing. Verify that the host resolves it on the current Hosting environment and the Pages mirror. [Android work history](references/work-history.md)

## Pull request checks

The required FinBuddy Android job aggregates a debug APK, minified unsigned release bundle, debug and release lint, JVM tests and isolated emulator journeys. CI runs the named sample, permission-denial and offline ledger tests without production services. Keep the selected journey IDs and output paths in [the CI config](../../.github/android-pr.json) synchronized with the tests. Inspect the tested commit and check receipts before reporting passage.

The [default branch ruleset](../../.github/rulesets/default-branch.json) names the five Android check contexts and their verified GitHub Actions producer. Verify the effective rules on GitHub after a checked workflow is merged.
