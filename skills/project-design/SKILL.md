---
name: project-design
description: Design FinBuddy Android journeys, Compose screens, loading states, motion and accessibility before implementing a visible change.
---

# FinBuddy Android design

Use the [approved design review](../../design/Review.md), [walkthrough](../../design/FinBuddy-Android.mp4) and current Compose implementation as the starting point. The [web app](https://myfinbuddy.app/) establishes product behavior and profile semantics. Check what the Android app currently supports before promising parity.

- Plan entry, loading, empty, error, permission-denied and success states for each affected journey. Keep Google sign-in, private offline and the sample workspace in one app. Show the destination profile before a financial action and clear stale screens and drafts during account or profile transitions.
- Follow the native Material 3 components in [Components.kt](../../app/src/main/java/app/myfinbuddy/android/Components.kt). Preserve system animation settings, readable layouts at enlarged font sizes, TalkBack labels, and contrast across themes and accents. [Launch.kt](../../app/src/main/java/app/myfinbuddy/android/Launch.kt) owns the launch and workspace placeholders.
- Reuse the category icons and the same theme and font choices across screens. For changes to launcher artwork, use the [icon sources](../../design/icons/README.md) and check the apply, cancel and accent-matching paths.
- When the task calls for design approval first, show the complete affected journey in a video with fictional records. Include the requested transitions and distinguish simulated behavior from the native implementation. Use [design verification](../../design/Verification.md) for the existing prototype commands.

## Spending calendar and money reports

- In **Expenses → Calendar**, show the whole selected month for the open profile. Keep the list's filters and search when returning to **List**. A selected date shows the exact total and opens the existing expense details. Count only elapsed dates in the no-spend streak.
- Open **Money reports** from Home or More. Show monthly, calendar quarterly and calendar yearly reviews with swipe and button navigation. Compare an in-progress period with the corresponding portion of the previous period. Show when current monthly limits are used for a historical report. Distinguish recorded holding balances from cash left after recorded expenses.
- Use the active workspace's read grants and respect the Home amount-visibility setting in the report cards. Keep report calculations on the device. Use fictional records to verify the views in private, Personal and shared profiles.
