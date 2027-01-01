---
name: project-testing
description: Verify FinBuddy Android changes with JVM, lint, device or isolated Firebase tests and report the evidence tied to the tested build.
---

# FinBuddy Android testing

[TESTING.md](../../TESTING.md) is the runnable test guide. Match the checks to the code or contract that changed.

The [PR workflow](../../.github/workflows/android-ci.yml) compares the PR's merge candidate with the target branch. Make a content change to the relevant registered skill or its Markdown guidance in the PR. The skills check validates the catalog, metadata and local links, and ignores whitespace-only changes. To reproduce the PR skills check locally from a merge candidate, install [the validator requirements](../../.github/skill-check-requirements.txt) and run `python tools/check-skills.py --base HEAD^1`.

The Android check uses JDK 25 and the Android 17 platform provided by the hosted runner. It runs JVM tests, debug and release lint, the debug APK build and the release bundle build without local Firebase or signing files.

| Change | Verify |
| --- | --- |
| Domain, parser, UI state or app code | Run `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` from local storage. Use [tools/build-local.sh](../../tools/build-local.sh) when the mounted volume cannot provide Gradle locks. |
| Sign-in, roles, shared writes or receipts | Use the [isolated Android and Firebase suite](../../TESTING.md#isolated-android-and-firebase-tests) with fictional accounts and `-PfinbuddyEmulators=true`. Verify owner, denied and revoked access where applicable. |
| SMS or app updates | Exercise permission denial and recovery, the correct ledger, retries and duplicates. For a signed upgrade, verify persistence with a prior synthetic ledger on an isolated device. See the [SMS import contract](../service-android/references/sms-import.md). |
| UI, accessibility or launcher changes | Exercise the normal native route at relevant sizes, themes, font scales and motion settings. Launcher, camera and performance claims need evidence from the applicable device. |
| Spending calendar or money reports | Run the [report maths tests](../../app/src/test/java/app/myfinbuddy/android/MoneyInsightsTest.kt), [private and cloud journeys](../../app/src/androidTest/java/app/myfinbuddy/android/MoneyInsightsDeviceTest.kt) and [restricted profile test](../../app/src/androidTest/java/app/myfinbuddy/android/ProfileSwitchTest.kt). Verify Back restores search after a month change, reports hide the dock, masking hides financial values, purchase details match the selected slice and simulated reductions leave saved totals intact. Repeat the report journeys at 320 dp with enlarged text and motion disabled. |
| A release candidate | Use [project-deployment](../project-deployment/SKILL.md) for release lint, the signed bundle and the packaged-app smoke test. |

The offline calendar test measures each selectable tile in the displayed month and after switching to the previous month. The date, selection background and Today outline must share the same square. Check a tall phone and a narrow phone with enlarged text. Confirm a dot still leads to the full amount in the selected day summary.

Select the intended device with `ANDROID_SERIAL` when more than one is connected. The emulator variant app ID is `app.myfinbuddy.android.emulator` and its Firebase project is `demo-finbuddy`. Keep this build and its synthetic records isolated, then rebuild without the emulator flag for normal distribution. Both variants use the same Gradle output path.

Record the version or source, command, environment and result. For a failing check, record the failure and any successful retry. Keep emulator behavior, Play-installed behavior and provider-side verification separately attributable to their evidence.

Use the [on-device assistant checks](../../TESTING.md#on-device-assistant) for model, retrieval or editor changes. Exercise the checked-in model on both the JVM and Android. Include unseen questions, unknown prompts, filtered totals, absent tool grants and membership revocation. Rebuild and compare the [synthetic training output](../../tools/assistant/README.md) on model changes.

For conversation changes run [MoneyConversationTest](../../app/src/test/java/app/myfinbuddy/android/MoneyConversationTest.kt) and [ConversationDeviceTest](../../app/src/androidTest/java/app/myfinbuddy/android/ConversationDeviceTest.kt). Include cancellation, corrections, profile revocation and checks before and after the editor commits. Model installation is opt-in. Run [the optional chat test](../../app/src/androidTest/java/app/myfinbuddy/android/LocalChatDeviceTest.kt) online with the download argument on a dedicated emulator, then again offline without it. Verify that the test actually ran. Smoke-test the minified APK with a generated reply and a follow-up. Preserving LiteRT-LM’s native accessors is necessary even when debug passes.

Exercise the prompt library in [the conversation device suite](../../app/src/androidTest/java/app/myfinbuddy/android/ConversationDeviceTest.kt). Verify that a starter fills the input, clearing it causes no write, sending a revision shows an unsaved draft, and discarding leaves the previous balance. Use [ProfileSwitchTest](../../app/src/androidTest/java/app/myfinbuddy/android/ProfileSwitchTest.kt) to check the same library as a restricted viewer. Include the prompt picker test in [CI](../../.github/android-pr.json) with the model absent.

With the optional model present, interrupt an answer while the squirrel is visible. Check that the question returns to the input and no stale reply appears. Repeat in dark mode at 320 dp, 1.4 font scale and zero animation scale. Test the ordinary chat and a follow-up after cancellation.
