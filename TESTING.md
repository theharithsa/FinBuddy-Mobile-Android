# FinBuddy Android verification

## Local checks

Use the checked-in Gradle wrapper with Android platform 37. Run `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` from a local checkout. The included `tools/build-local.sh` runs these checks from a temporary local copy if your project is on a network share.

The 1.1.1 baseline had 21 JVM tests for decimal parsing, month-end bill dates, duplicate payment prevention, receipt recognition, planning maths, device-hour greetings, allowed Google photo URLs, restoring icon preferences, fixed colours and all 30 launcher names.

## On-device assistant

Run the Android JVM suite from the project root. [MoneyAssistantTest](app/src/test/java/app/myfinbuddy/android/MoneyAssistantTest.kt) decodes the packaged weights. It checks all eight examples, independent paraphrases, period and category retrieval, absent grants, linked payments, overdue bills, cash-flow arithmetic, custom category history, refusals and evidence-dependent sentences.

On a dedicated emulator with the debug app and test APK installed, run the following command in airplane mode. Repeat in dark mode at 320 dp, 1.4 font scale and zero motion. [MoneyAssistantDeviceTest](app/src/androidTest/java/app/myfinbuddy/android/MoneyAssistantDeviceTest.kt) checks the Android decoder, hidden amounts, leaving the assistant, unsupported commands, category review and explicit saving. Android and desktop regex parsers differ, so keep the packaged decoder check. Wait for the Saved snackbar to clear before tapping controls near the bottom of a compact screen.

```sh
adb shell am instrument -w -e class app.myfinbuddy.android.MoneyAssistantDeviceTest app.myfinbuddy.android.test/androidx.test.runner.AndroidJUnitRunner
```

Use the isolated Firebase procedure below for [MoneyInsightsDeviceTest](app/src/androidTest/java/app/myfinbuddy/android/MoneyInsightsDeviceTest.kt) and [ProfileSwitchTest](app/src/androidTest/java/app/myfinbuddy/android/ProfileSwitchTest.kt). Verify the different private and Personal totals, a shared viewer’s permitted expenses and refused income query, and removal of the previous result when access is revoked. See [the training guide](tools/assistant/README.md) for model reproduction.

On 1 January 2027 the development build passed 47 JVM tests and four assistant instrumentation cases offline on an API 37 emulator at 320 dp with dark mode, 1.4 font scale and animations disabled. Both lint variants reported zero errors and the existing Gradle wrapper update warning. The debug APK and minified unsigned bundle contained identical model bytes. Repeating training produced the same model digest. The local debug APK uses the sample and private workspaces. The separate demo-finbuddy emulator build passed all 25 device tests using fictional accounts against the isolated web backend from `ddb55d1`. The suite included private, Personal and shared grant transitions and the assistant. The temporary backend ran on Node 24 with Firebase CLI 15.37.0. Live Google authentication and physical-device performance were outside this verification.

### Agent screen and test-track upgrade

For 1.6.0 build 10, open **Ask FinBuddy** in the sample household. Choose the first spending card. Check that category bars match the amounts, scroll back through a follow-up, then use the grid in the empty input. Choose a budget starter. Confirm that the message can be edited, that sending shows **Draft · Not saved**, and that discarding leaves the prior limit. Repeat the picker check in a read-only profile. The [Android CI flows](.github/android-pr.json) include the starter, discard and merged permission checks without an optional model.

Use universal APKs from the 1.5.0 and 1.6.0 bundles signed with the same local certificate. In airplane mode, store a fictional private expense in the old installation. Upgrade in place, confirm the amount in the ledger and in a reply, then revise a draft and check the native editor. Compare sorted permission sets and the embedded mapping, verify 16 KB alignment on the 64-bit libraries, and make sure no optional weights are packaged. Install the optional model through the release UI, disable connectivity, ask a general question and follow up. Remove the model and check a ledger question again.

### Conversation and reviewed actions

[MoneyConversationTest](app/src/test/java/app/myfinbuddy/android/MoneyConversationTest.kt) covers follow-up scope, equal-day comparisons, what-if purchases, denied access, corrections, exact paise, duplicate warnings, untrusted responses and model integrity. [ConversationDeviceTest](app/src/androidTest/java/app/myfinbuddy/android/ConversationDeviceTest.kt) opens native editors for seven types of proposals. Verify the ledger is unchanged before Save, a closed sheet can be discarded and a confirmed change refreshes totals. Two offline journeys in the PR flow list run without optional weights or network access.

For the optional model, use a dedicated 64-bit emulator with 5 GB RAM and spare storage. Install both emulator APKs using the instructions below. Run the first command online only on the disposable test installation. It removes any previous test model and downloads 347 MB from the pinned source. For manual verification, choose **Ask FinBuddy → Free-form chat**, cancel an initial download, retry and confirm **Chat ready**. Check **Remove model** separately.

~~~sh
adb shell am instrument -w -e testDownload true -e class app.myfinbuddy.android.LocalChatDeviceTest app.myfinbuddy.android.emulator.test/androidx.test.runner.AndroidJUnitRunner
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell am instrument -w -e class app.myfinbuddy.android.ConversationDeviceTest,app.myfinbuddy.android.LocalChatDeviceTest,app.myfinbuddy.android.MoneyAssistantDeviceTest app.myfinbuddy.android.emulator.test/androidx.test.runner.AndroidJUnitRunner
~~~

[LocalChatDeviceTest](app/src/androidTest/java/app/myfinbuddy/android/LocalChatDeviceTest.kt) runs real CPU inference. Both optional inference checks skip without installed weights. Inspect the run for skipped cases. Test a minified package separately on a disposable device. Ask “What is an emergency fund?” then “Give me an example of when to use it.” Verify the AI label, a follow-up and an editable draft. An early minified build lost a sampler getter required by the native runtime. Keep [the R8 rules](app/assistant-rules.pro) with the runtime and repeat this check on library upgrades.

For profile isolation run the full suite with connectivity to the local backend. The private and Personal checks now record initial purchases through Ask FinBuddy. A shared viewer must see a denial when asking to add an expense. After the grant changes to editor, revoke access while a review sheet is open. Check that the editor, draft and prior answers disappear. On narrow screens scroll to the sheet’s Close button. Prefer the keyboard Send action if the keyboard moves a control during test input.

On 1 January 2027 the development build passed 56 JVM tests, debug and release lint with only the existing Gradle wrapper version warning, a debug APK build and a minified release APK and bundle build. The optional model downloaded on the isolated ARM64 API 37 emulator and passed an integrity check. All eight assistant tests ran in airplane mode at 320 dp with 1.4 font scale, dark mode and motion disabled. The full isolated suite passed all 29 tests against the demo Firebase project built from the reviewed web revision ddb55d1. That suite includes private and Personal saves, viewer denial and revocation during draft review. The temporary backend used Node 24.

The minified APK ran under a disposable local QA signature. The offline walkthrough uses the sample household. It demonstrates open-ended chat, a follow-up, retrieval of the highest spending category, a proposed limit, a correction from ₹9,000 to ₹9,500, native confirmation and a refreshed budget of ₹7,010 remaining. The release bundle is unsigned. Physical devices, live Google sign-in and Play distribution were outside these tests.

## Isolated Android and Firebase tests

Use a dedicated Android emulator with no active accounts in the test installation. The Android test build has a separate package, `app.myfinbuddy.android.emulator`. Its Firebase client targets `demo-finbuddy` on the local machine. The emulator build ignores any production `google-services.json` in the app directory. These tests create temporary example accounts and financial records.

Start the backend from an isolated copy of the FinBuddy web checkout with the API source, lockfile, `firebase.api.json`, Firestore rules and indexes and Storage rules. The reviewed web revision is listed in the README. Install Node, the JDK required by the Firebase CLI, and Firebase CLI. Do not copy production secrets or user records into the test directory.

```sh
npm --prefix api ci
npm --prefix api run build
TMPDIR="$(mktemp -d)" firebase emulators:start --only auth,firestore,functions,storage --config firebase.api.json --project demo-finbuddy
```

In a separate terminal in the Android checkout, target that Android emulator. The example below assumes a single connected test emulator. If there are multiple devices, set `ANDROID_SERIAL` to the intended emulator first.

```sh
for port in 9099 8080 9199 5001; do
    adb reverse "tcp:$port" "tcp:$port"
done
./gradlew -PfinbuddyEmulators=true :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w app.myfinbuddy.android.emulator.test/androidx.test.runner.AndroidJUnitRunner
```

The 1.1.1 baseline covered the following fourteen instrumented scenarios. The 1.2.0 section records the added SMS cases.

| Suite | Cases | Coverage |
| --- | ---: | --- |
| IconManifestTest | 1 | Resolve all 30 adaptive icons, switch between them and verify one enabled launch intent for each choice. |
| AppIconTest | 1 | Cancel a preview, apply Porcelain, match the Jade accent, pin Origami in Rose, recreate the activity and reset appearance. |
| AccountPhotoTest | 1 | Decode a synthetic image at a bounded size, check for absent credentials and reject malformed, oversized and untrusted input. |
| ProfileSwitchTest | 1 | An owner invites another account into a household. Accept, switch ledgers, sign back in, change view to edit and revoke access with an open draft. Verify that the launcher follows the Ocean household palette and returns to Personal on revocation. |
| WorkspaceTest | 4 | Select each of the nine fonts, reopen preferences, recreate the activity, add an expense, mask the balance and read back encrypted entries and attachments. Cancel a sign-in and verify the private files survive a cloud session and sign-out. |
| DataTest | 3 | Create synthetic accounts, retry saves, upload and retrieve a receipt, record a payment twice, isolate a shared ledger, preserve web metadata, reject stale and public changes and deny an archived profile write. |
| LedgerDeviceTest | 1 | Recognise the discounted total in a generated PDF on Android. |
| PlanDeviceTest | 2 | Update a forecast while preserving holdings and open expenses filtered to a budget category. |

Stop the backend emulators after testing and remove the four port reversals. Rebuild without `-PfinbuddyEmulators=true` for a normal installation. The two builds use the same Gradle output path.

## Full-screen calendar and reports

On 29 December 2026 the post-build-8 redesign passed 38 unit tests and all 21 instrumented tests on an Android 17 emulator with isolated Firebase services. The tested emulator APK SHA-256 was `622d734b3d43432f9963853594a3934f7ecb8bdce14fd5609d85b0fa5de99b3e`. A separate build using the standard Firebase configuration produced the debug APK and minified release bundle. Debug and release lint each reported zero errors and the existing Gradle version advisory.

Repeat `MoneyInsightsDeviceTest` on a 320 dp wide phone in dark mode with font scale 1.3 and animator duration scale zero. Both journeys passed under those settings. The sample journey checks the list search after leaving the calendar, switches months, masks and reveals the report, opens purchases and changes a simulated category reduction. The private and Personal journey verifies period totals and separation across sign-in and sign-out. `ProfileSwitchTest` verifies that a shared member with expense-only access sees only that profile’s spending insights.

## Version 1.2.0 verification

On 15 December 2026, 28 JVM tests and 17 instrumented tests passed. The instrumented suite used Android 17 and isolated Firebase Auth, Firestore, Storage and Functions emulators. The SMS cases cover category mapping, classification, concurrent private writes, encrypted attachments, permission recovery and Personal sync. The sync test confirmed that a retry preserves an edited expense and that message text and sender details stay on the phone.

On the Android emulator, the actual SMS receiver imported synthetic bank, card and UPI alerts. Two confirmations with the same UPI reference produced one expense. OTPs, declined payments, refunds and an alert from an unsupported sender left the ledger untouched. A subsequent message after turning import off also left the ledger untouched. Editing the category kept its SMS attachment available. The local expense capture is `artifacts/play-review/1.2.0/Sms-expense.png`.

All nine category icons rendered in light and dark mode. The category picker showed the matching artwork while changing the category of an imported expense. The local category preview is `artifacts/play-review/1.2.0/Category-icons.png`.

A developer-signed upgrade from 1.1.1 kept the synthetic ₹147 private expense. Declining or revoking Android SMS permission paused imports and preserved the selected ledger. On the final signed build, reopening FinBuddy showed the recovery prompt. After restoring access, two background confirmations for a synthetic ₹316.27 UPI payment produced one Transportation expense with its original text attached. Bundletool, APK signature verification, ZIP alignment and release lint passed. The bundle matched the existing upload certificate. The manifest targets API 37, treats telephony as optional and requests `RECEIVE_SMS` for incoming texts.

On the FinBuddy Android frontend in Dynatrace, Grail returned the named SMS settings, permission request, denial, recovery, grant, device expense import and attachment view actions from emulator runs. The signed build produced the grant, background import and attachment view actions. A separate run against isolated Firebase produced `finbuddy.android.sms.expense.synced.personal` after a successful sync. The custom action records carried no event properties or UI element names. Usage diagnostics starts off and can be enabled independently in **More → Settings → Privacy**.

The R8-optimised build 6 passed the 28 JVM tests and 17 Android tests again. The signed upgrade retained the private ledger, resumed background import after restoring SMS access and attached the text to one Entertainment expense despite two confirmations. Grail returned the grant, import and attachment view actions from build 6. The same signed APK recognised ₹1,250 and the expected date and merchant from a synthetic PDF receipt. The embedded R8 mapping matched the build output, and the DataStore native symbol archive matched the signed bundle for all four architectures.

To repeat the SMS check on an isolated emulator, open the private ledger, enable **SMS expense import** and grant the Android permission. Send two synthetic confirmations with the same reference, then open **Expenses** and check that one ₹285.25 Food & Dining expense appears. Select it, open **View SMS**, edit the category and verify that the attachment is still available.

```sh
adb emu sms send VM-HDFCBK-S 'Rs.285.25 debited from A/c XX6214 to SWIGGY via UPI. UPI Ref no 643210912350.'
adb emu sms send JD-PHONPE-T 'INR 285.25 paid to SWIGGY via UPI. Ref no 643210912350.'
```

Google Play permission approval and physical-device testing remain pending. The server checks used isolated synthetic accounts.

## Version 1.1.1 verification

On 13 December 2026 the complete suite passed on an isolated Android 17 emulator with the Firebase emulators. Release lint, AAB signature and Bundletool validation, APK signature and ZIP alignment checks passed. The merged release manifest has 30 launcher aliases with only the legacy MainActivity entry enabled initially. The signing and Firebase checks used the same Android package as the current Play test.

The release checks below use a developer-signed QA installation. Use a clean test phone with synthetic data. Do not uninstall a Play installation containing private records.

1. In 1.0.1, choose **Use on this device**, save an expense and choose Ocean. Stay in airplane mode. Install the 1.1.1 QA APK as an update and start from the old launcher entry. Verify the expense, check that the app stays foregrounded and look for Classic in Ocean. The local upgrade capture is `artifacts/play-review/icons/Upgrade.png`.
2. Reset appearance and restart from Classic in Lavender. Change the accent to Rose and stay on Settings for several seconds. The stable FinBuddyActivity must own the Android task while the original launcher entry is disabled. Check the launcher for exactly one FinBuddy entry for this package. Return to the same settings from that entry.
3. Choose Porcelain, keep **Match accent** enabled and switch from Lavender to Jade. In dark mode, pin Origami in Rose. Restart through its icon and change the app colour to Ocean. The local captures in `artifacts/play-review/icons/Restart.png` and `artifacts/play-review/icons/Launcher.png` show the pin and the Rose launcher icon.
4. Confirm that the local walkthrough `artifacts/FinBuddy-1.1.1-Icons.mp4` and gallery `artifacts/FinBuddy-App-Icons.png` match the actual launcher previews. The gallery and 512 px exports use Android’s native drawable renderer on a circular launcher.

Only the emulator’s launcher was exercised. Physical launchers, themed colours and the separate Android 8–12 component-switching path still need device coverage. The QA checks do not exercise a Play-installed update.

## Version 1.1.0 verification

The 13 December 2026 run used Android 17 on an isolated virtual phone. All 18 unit tests and all 12 instrumented tests passed. For this run the four emulator ports on the phone mapped to host ports 19099, 18080, 19199 and 15001 to avoid interfering with other emulators. Give each Firebase suite a separate temporary directory so another suite’s shutdown cannot remove its Storage files.

* The synthetic member could see the invitation, open a shared household and read only the tools granted to the viewer. The editor grant enabled expense entry. Revocation discarded the open draft and returned the member to Personal. Neither profile showed the other profile’s expenses.
* The video shows the Android app with fictional data and a 1.35-second delay on the local profiles endpoint. This delay is confined to the recording environment. Dark mode and the switcher were checked at 320 dp. The photo test supplied image bytes in memory. An actual Google account photo and production sign-in remain unverified.
* A developer-signed 1.0.1 installation saved a ₹735 private expense. After an in-place update to 1.1.0 in airplane mode the same amount survived and More still offered Google sign-in. This exercised one package with both modes.
* The release APK passed signature and ZIP alignment verification. The AAB passed signature and Bundletool validation, including package, version code, Firebase project and OAuth configuration. Lint reported zero errors and a Gradle wrapper version advisory.

## Version 1.0.1 release checks

On Android 17, a test installation upgraded from 1.0.0 kept a ₹735 private expense after restart. Choosing **Stay offline** dismissed the Home prompt while **More → Continue with Google** remained available. The separately signed release opened Google’s sign-in UI and cancellation returned to FinBuddy. The Firebase emulator tests used synthetic accounts. No production Google credentials or customer records were used.

The APK signature and ZIP alignment passed verification. Bundletool validated the signed bundle. Its package, version code, Firebase Android app ID and web OAuth client matched the intended configuration.

Check both modes in one installation of `app.myfinbuddy.android`. On a clean test device, verify that the welcome screen offers **Continue with Google** and **Use on this device** together. Disconnect the network, choose **Use on this device**, add a fictional expense and reopen the app. Check the saved expense, reconnect and open **More → Continue with Google**. Cancelling should leave the private ledger open.

For a final check on a Play-installed update, use a dedicated Google test account. Confirm a synthetic expense appears on the web after saving on Android and refresh the Android workspace after a web edit. Sign out, reopen private mode and confirm the expense remains confined to the test account. Production OAuth, Play delivery on a physical phone and camera capture still need this device check.

## Earlier 1.0.0 device-only checks

The recording uses the sample workspace in the installable debug APK. The test run used Android 17 API 37 with a 1080 × 2400 display. A compact 840 × 1800 display at 420 dpi was used to check the Home bill row and expense keypad in Source Code Pro. A separate local test saved a ₹57 expense, force-stopped the process and reopened the ledger. It retained the expense, balance, Lora and dark appearance.

## Motion and packaging checks

The debug build was sampled with Android’s `dumpsys gfxinfo` on the API 37 emulator. A repeat navigation pass on the host GPU opened Expenses, Savings, More and Home, opened and closed the expense sheet, then switched to Savings and Home. The timer excluded screen recording during this pass.

| Measurement | Host GPU, warm navigation | Software rendering, warm navigation |
| --- | ---: | ---: |
| Frames | 437 | 374 |
| Median frame time | 16 ms | 27 ms |
| 90th percentile | 17 ms | 48 ms |
| Frames reported as janky | 16 (3.66%) | 87 (23.26%) |

The software and hardware emulators had different loads. During a first walkthrough with recording on the host GPU, Android reported 125 late frames out of 743 (16.82%). These samples describe emulator behaviour. Profile a release build on physical phones before drawing conclusions about device performance.

The clean build passed lint with one version advisory for the Gradle wrapper. The APK passed `apksigner verify`. ZIP entry order differed between the incremental and clean builds. The decompressed contents of every entry matched byte for byte. A separate compile-only check used synthetic client metadata to verify the optional Google Services Gradle path. That configuration was discarded and was never installed.

## SMS import by profile

On 17 December 2026, the Android candidate passed 28 JVM tests, 18 instrumentation tests and the R8 release bundle build. Release lint reported zero errors and the existing Gradle version notice. The Firebase API passed 18 unit tests and 13 emulator tests.

Two Android emulators signed into the same synthetic account. One phone enabled Personal and the other enabled Business. Personal’s phone was refused when it tried to enable Business, and it kept its Personal assignment. With the other profile selected, each phone received two copies of a synthetic bank alert in the background. Exactly one correctly categorised expense appeared in each assigned ledger. The original text and sender details stayed on the phone that received them.

The API regression exercises simultaneous claims, read-only access, revoked access, and retries after an expense is edited or deleted. The Android suite covers an opt-in migrated from 1.2.0, SMS permission recovery, private offline imports, and viewing an imported attachment on the assigned phone. Dynatrace received `finbuddy.android.sms.expense.synced.profile` during a synthetic sync with diagnostics enabled.

## Import earlier SMS

On 17 December 2026, the Android candidate passed 28 JVM tests and 19 instrumentation tests. Release lint reported zero errors and the existing Gradle version notice. The R8 release bundle built and passed its ZIP integrity check. The Firebase API passed 18 unit tests and 14 emulator tests.

With synthetic bank alerts already in the Android inbox, the Private offline and signed-in Business smoke tests opened **Import earlier SMS**. Both tests denied the Android SMS prompt, retried and granted access. The review found the payment alerts and left out a bank OTP. An alert with the same amount as an expense from another date appeared under **Skipped** with its reason. A distinct expense appeared in the selected ledger with its original message available as an encrypted attachment. The one-time import left the automatic setting off in both tests.

The backend regression also checks amounts in separate ledgers, a difference of one paisa, repeated alerts in a single batch, concurrent imports, the assigned phone, and viewer access. Dynatrace received the history scan and import-finished actions from the synthetic Business run.
