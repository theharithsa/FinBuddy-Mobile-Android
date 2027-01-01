# FinBuddy for Android

[Get FinBuddy on Google Play](https://play.google.com/store/apps/details?id=app.myfinbuddy.android) · [FinBuddy for Android](https://myfinbuddy.app/android) · [Original design review](design/Review.md) · [Contributing and project skills](skills/README.md)

FinBuddy is a Kotlin and Jetpack Compose app for Android 8.0 and later. The maintainer's 1.1.0 walkthrough in `artifacts/FinBuddy-1.1.0-Walkthrough.mp4` shows an Android emulator opening a test account, switching from Personal to a shared household and managing profiles. The name and records are fictional. The recording uses a simulated network delay and the initials fallback for an account without a photo.

## Ask FinBuddy · Android 1.6.0

From Home or More, choose **Ask FinBuddy**. Check the profile at the top. Type in English or tap a question. Choose **All prompts** or use the grid beside the empty input to see the questions available in this profile. A question runs immediately. Under **Prepare a record**, choosing an example fills in a message you can edit before sending. The built-in tools work in Private offline, the sample household, Personal and shared profiles with the relevant permissions.

| Try this | Then try |
| --- | --- |
| How much did I spend on groceries? | What about last month? → Compare |
| Where did I spend the most? | Set a budget of ₹9,000 for that category |
| I spent ₹240 on lunch via UPI yesterday | Make it ₹260 → Review expense |
| Add monthly water bill ₹350 | Tomorrow → Review bill |
| Mark rent as paid | Link the expense you already recorded or record one |
| Record ₹5,000 income from tutoring | Review income |
| Add savings ₹10,000 for holiday fund | Review holding |
| Categorise dentist as Healthcare | Review category |
| What if I spend ₹500? | Inspect the calculation without changing your records |

**Review every change.** You can correct the draft, discard it or open the regular editor. Check the destination, amount, date and other fields before tapping Save or confirming a bill entry. An expense defaults to today and Cash when those details are omitted. Use a single positive INR amount, with up to two decimal places. For dates, try today, yesterday, tomorrow for bills, or YYYY-MM-DD. A chat message alone cannot commit an edit. FinBuddy records payments you have made. It cannot pay a bill, transfer money or delete a record by prompt.

**Check the evidence.** Spending uses the selected month by default. A search checks categories first, then expense notes. Compare uses matching days this month and last month. Budgets use current limits. Bills include earlier unpaid occurrences. “What are my savings?” shows the latest holdings. “How much did I save?” subtracts spending from income. “What’s left after bills?” also deducts unpaid bills. Open the source to inspect the originals. Use **More → Refresh workspace** for recent cloud edits.

While the squirrel is thinking, **Stop reply** returns your question to the input for editing.

**Chat on this device.** For open-ended questions such as “What is an emergency fund?” and “When would I use it?”, choose **Free-form chat → Download 347 MB**. On supported 64-bit devices with about 4 GB RAM or more, this downloads an optional model from Hugging Face. Keep the assistant open until it finishes. After that it runs offline. Choose **Chat ready → Remove model** to free storage. Generated suggestions can be wrong. Check the separate figures and sources.

**Review a draft.** A message labelled **Draft · Not saved** shows the profile and proposed change. Check the amount, category and any warnings. Send a corrected amount or choose **Discard draft** to start over. Review opens the regular editor. Only its final confirmation saves the entry. Recording a payment in FinBuddy never sends money.

The [FinBuddy model and chat guide](tools/assistant/README.md) explains the two models. The app keeps a temporary thread of up to eight exchanges. Clear chat, leave the assistant, hide amounts or switch profiles to clear it. A changed ledger snapshot also resets the thread. Chats are excluded from sync and training. Confirmed entries follow the usual storage and sharing rules for that profile. Use **Which expenses need a category?** to review unclassified purchases. The expense editor also offers local suggestions from your note and matching history.

## Category icons and SMS expense import

The category picker, expense history, Home, recurring templates and budgets share the same category icons. The Categories screen shows all nine standard designs and preserves saved custom labels and icon choices.

Open a profile and choose **More → Settings → SMS expense import** to add expenses from supported INR bank, card and UPI alerts. You can enable this in Private offline, Personal, or a Business or Household profile where you can edit expenses. Android asks for SMS access when you turn it on. FinBuddy adds the expense to the enabled profile even while you view a different profile.

Each signed-in profile can import SMS on one phone. You can enable Personal on your personal phone and Business on your business phone. To move a profile, turn off import on the assigned phone and connect it to the internet so the other phone can enable it. Existing expenses stay in the original profile. The original SMS stays encrypted on the phone that received it. Open an expense there to **View SMS** or **Edit expense**.

Choose **Import earlier SMS** from the same settings page to review supported payment alerts already in the inbox. Select a range, including **All messages**, and grant SMS access when Android asks. The review shows the destination, date, category and amount before you import. The results show which expenses were added and which alerts were skipped. A match on the amount anywhere in the selected ledger is skipped. When alerts share an amount, the newest is checked first.

A one-time history scan works independently of automatic import. If a signed-in profile already uses another phone for SMS import, release that assignment before scanning on this phone.

The maintainer's 1.2.0 release record in `artifacts/Play-1.2.0.md` covers the original SMS rollout and its Google Play permission review.

## App icons in 1.1.1

Open **More → Settings → App icon**. Preview Classic, Porcelain or Origami on the landscape and tap **Apply icon**. Closing the sheet discards your preview. The maintainer's recording in `artifacts/FinBuddy-1.1.1-Icons.mp4` shows the picker and launcher.

* **Match accent** is on by default. Your launcher follows your active profile’s palette, including changes to the household or business colour. In private mode the icon uses your personal palette.
* Turn it off to choose one of ten colours independently of the palette. The style and colour preference stay on this phone across profiles, restarts and sign-outs. **Reset appearance** restores Classic, matching enabled, Google Sans, Lavender and the system display mode.
* If your launcher uses Android themed icons, the system can apply wallpaper colours. [Android adaptive icons](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive) also adapt to the launcher’s shape. A home screen can take a moment to refresh.
* The [artwork source](design/icons/README.md) describes all 30 combinations and their launcher assets.

## In 1.1.0

* Home greets you using the device clock and, when signed in, the first part of your Google display name. The photo comes from your linked Google profile when available. FinBuddy uses initials or a user icon if the image is missing. Private mode shows a lock.
* Tap the photo or current profile on Home. Choose **Personal** or a **Household** or **Business** profile, including profiles others share with you. FinBuddy remembers the last selection per account on this phone. Each profile has its own records. Switching clears the previous screen, unsaved drafts and filters.
* **More → Profiles** and **Settings → Profiles** open the directory. Add a profile, review invitations and restore archived profiles. Use the gear to manage members, invitations, roles and tools or leave a profile. Only the owner can manage access.
* While FinBuddy opens a workspace, animated placeholders show where the numbers will appear. The app never needs to show the prior profile’s balances during this transition.

## Try it on a phone

[Install FinBuddy from Google Play](https://play.google.com/store/apps/details?id=app.myfinbuddy.android) on a phone with Android 8.0 or later. If the listing is unavailable for your device, [use FinBuddy in your browser](https://myfinbuddy.app/signin). Choose **Explore sample household** in the Android app to try it with fictional records.

**Upgrading through Google Play** · Update in place through Play to keep your private ledger. Uninstalling FinBuddy or clearing its storage erases that ledger. If you already have a private ledger, Home offers **Continue with Google** and **Stay offline**. You can also open **More → Continue with Google** later. [Android privacy notice](https://myfinbuddy.app/docs/privacy-policy.html#android-closed-beta)

* **Continue with Google** opens the last available profile for that Google account. Choose the same Google account you use at [myfinbuddy.app](https://myfinbuddy.app/). Saving an attached receipt uploads it to the selected profile. Members with Expenses access can see receipts saved in a shared profile. Tap **Clear file** before saving to keep just the extracted details. Use **More → Refresh workspace** to pull in edits from the web. Use **More → Sign out** and **Use on this device** to return to private records.
* **Explore sample household** opens fictional data. Add a ₹1,250 expense to see the balance fall from ₹45,560 to ₹44,310. Under **Savings → FinVision**, change the monthly deposit to ₹9,500. The forecast updates independently of your holdings. Leaving the sample or restarting the process discards sample changes.
* **Use on this device** starts a private ledger. Saved records and receipts use AES-GCM with a key in Android Keystore. They survive app restarts. Clearing app data or uninstalling removes them. There is no automatic transfer from a local ledger to a cloud account.
* **More → Settings → Font** previews Google Sans, Source Code Pro, Source Sans 3, Lato, Open Sans, Ubuntu, Source Serif 4, Lora and Roboto using the fonts themselves. The selection applies across the app and persists on this device. **Reset appearance** restores Google Sans, Lavender and the system display mode. All nine families are bundled for offline use.

**Both modes are in one app.** Switching to Google leaves your private entries and receipts on the phone. Private mode works without a connection. When online, SDKs may send technical diagnostics. See [Android privacy](https://myfinbuddy.app/docs/privacy-policy.html#android-closed-beta) and [account deletion](https://myfinbuddy.app/docs/privacy-policy.html#your-choices).

## Android features

| Screen | What you can do |
| --- | --- |
| Home | Change months, hide amounts, inspect the balance calculation, check the next bill and open recent entries. |
| Expenses | Add, edit, filter and delete entries. Attach a photo or PDF up to 5 MB. Review on-device recognition results before saving. Recognition checks the first three PDF pages. |
| Spending calendar | Tap the calendar icon in Expenses to see the full month. Swipe between months, choose a day, then tap a purchase for details. Back restores your search and filters. |
| Money reports | Open from Home or More. Swipe through monthly, quarterly or yearly insights. Tap a chart bar, category or peak day to review the purchases. Try a smaller category spend to see how your total and cash left would change. |
| Income, bills and EMIs | Record income, schedule bills, record a payment or link an existing expense to avoid counting it twice. |
| Savings and FinVision | Record dated holdings, allocate savings to goals and adjust monthly deposits and growth assumptions. |
| Overview and budgets | Compare months, explore spending by category and set category limits. |
| More | Manage categories, people and recurring templates. Choose a palette and light, dark or system appearance. |
| Connected accounts | Switch profiles, manage permissions and respond to invitations. Developer tokens and community publishing remain on the website. |

The day and night artwork uses separate sky, sun or moon, landscape and bird layers. Compose animates navigation, entry sheets, the number pad, totals, charts, tab selection and colour changes. The app uses Android’s animation duration scale.

## Build

Use a local filesystem with an Android Studio JDK, Android SDK platform 37 and the checked-in Gradle wrapper. This project uses Java 17 language features, AGP 9.1.1 and Gradle 9.3.1. The Android application ID is `app.myfinbuddy.android`.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The APK is in `app/build/outputs/apk/debug/`. If a mounted volume cannot provide Gradle file locks, run `./tools/build-local.sh`. It builds a clean copy on local storage, runs the unit tests and lint, and copies the APK and lint report into `artifacts/`. It respects the same Firebase configuration as Gradle.

## Firebase and release builds

The Play package is already registered in the existing `finbuddy-2025` project with the Google Play app signing certificates and the direct release certificate. The Android build checks the Firebase project, package and web OAuth client. Keep `app/google-services.json` local. If working from the source archive, download the matching configuration for this existing app from Firebase. A local debug signature is separate from the registered release signatures. Use the signed beta to exercise Google sign-in.

Build the Play bundle with the matching Firebase configuration. A checkout without that file can still exercise the private and sample workspaces locally.

```sh
./gradlew :app:bundleRelease :app:testDebugUnitTest :app:lintRelease
```

Before uploading, verify that the signed release shows **Continue with Google** and **Use on this device** together on the welcome screen.

## Verification

The 1.1.1 build passed 21 JVM tests and 14 Android tests. An offline upgrade from the developer-signed 1.0.1 preserved a private expense and applied the saved Ocean palette. The 1.1.0 release passed 18 JVM and 12 Android tests. The signed 1.0.1 → 1.1.0 upgrade preserved a private expense in airplane mode. Profile roles, switching and revocation were tested with synthetic accounts. A Google photo response was simulated. The signed 1.1.1 APK opened Google sign-in, returned to the welcome screen on cancellation and ran offline in airplane mode. A live Google account, an update installed through Play and a physical camera remain unverified. See [test details](TESTING.md).

## Pull requests

Update the relevant project skill or its guidance in each PR. GitHub requires **FinBuddy skills**, the five Android jobs, **FinBuddy Android** and **GitGuardian Security Checks** to pass against the current `main`. The Android jobs run JVM tests, emulator journeys, debug and release lint, and debug APK and release bundle builds. [Project skills](skills/README.md) · [FinBuddy Android project](https://github.com/users/theharithsa/projects/7)

## Design sources

The approved [74-screen prototype](design/FinBuddy.html), [design video](design/FinBuddy-Android.mp4) and [design checks](design/Verification.md) are preserved separately. The App Launchpad review used [myfinbuddy.app](https://myfinbuddy.app/) and the local FinBuddy web checkout at `20556241e9b849cd2b9c769d687c911ba042b781`. The Android recording above shows the implementation. Bundled font and icon notices are in `app/src/main/assets/licenses/`.
