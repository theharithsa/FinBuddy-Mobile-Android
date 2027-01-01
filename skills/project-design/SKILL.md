---
name: project-design
description: Design FinBuddy Android journeys, Compose screens, loading states, motion and accessibility before implementing a visible change.
---

# FinBuddy Android design

Lead with sample Home, Calendar and Shopping captures over the native landscape. Keep the Day and Night controls legible against both skies. Verify that each report can be brought to the front at 320 px with motion disabled.

Use the [approved design review](../../design/Review.md), [walkthrough](../../design/FinBuddy-Android.mp4) and current Compose implementation as the starting point. The [web app](https://myfinbuddy.app/) establishes product behavior and profile semantics. Check what the Android app currently supports before promising parity.

- Plan entry, loading, empty, error, permission-denied and success states for each affected journey. Keep Google sign-in, private offline and the sample workspace in one app. Show the destination profile before a financial action and clear stale screens and drafts during account or profile transitions.
- Follow the native Material 3 components in [Components.kt](../../app/src/main/java/app/myfinbuddy/android/Components.kt). Preserve system animation settings, readable layouts at enlarged font sizes, TalkBack labels, and contrast across themes and accents. [Launch.kt](../../app/src/main/java/app/myfinbuddy/android/Launch.kt) owns the launch and workspace placeholders.
- Reuse the category icons and the same theme and font choices across screens. For changes to launcher artwork, use the [icon sources](../../design/icons/README.md) and check the apply, cancel and accent-matching paths.
- When the task calls for design approval first, show the complete affected journey in a video with fictional records. Include the requested transitions and distinguish simulated behavior from the native implementation. Use [design verification](../../design/Verification.md) for the existing prototype commands.

## Spending calendar and money reports

- In Expenses, use the calendar icon to open a full-screen, swipeable month. The calendar includes all entries for that month. Back restores the list’s search, filters and position. Keep the search surface compact with a 48 dp touch target and show only applied filter chips.
- Use rounded square date tiles. Take both dimensions from the width of one of seven equal columns, with equal insets. Keep any extra vertical space for the selected day’s purchases. Centre dates without spending and replace an amount with a dot if the amount cannot fit.
- Scale the date shading to the highest spend in the displayed month. Give TalkBack the full date and amount even when the grid uses dots or abbreviated values. A selected date shows the exact total and links to expense details. Count only elapsed dates in the no-spend streak.
- Open **Money reports** from Home or More. Give each story the full screen, with controls inside the system bars. Offer swipe and button navigation and an accessible frequency menu when the monthly, quarterly and yearly tabs do not fit. Keep the chart and caption scrollable at large text sizes.
- Compare in-progress periods over matched days. Label the current limits used in historical reports and distinguish holding balances from recorded cash flow. Chart bars, categories and peak days open the transactions behind those figures. Spending scenarios recalculate locally and never write to the ledger.
- Use the active workspace’s read grants and respect the Home amount-visibility setting throughout the reader. Verify private, Personal and shared profiles with fictional records.

## Ask FinBuddy

Show the active workspace, month and amount visibility control on the [assistant screen](../../app/src/main/java/app/myfinbuddy/android/MoneyAssistantScreen.kt). Use the readable operations for examples. Keep the answer topic, period, source and breakdown together. Clear the full draft and answer on masking or workspace changes. Show suggestions in the ordinary expense editor and leave the save decision with the user.

Keep the composer reachable above the keyboard. Place follow-ups directly below the answer, allowing the buttons to wrap. Use the compact clear-chat icon when the action row cannot fit the labels. Verify the conversation at 320 dp with enlarged text, including an active reply and draft. Show the model download size, source and removal control. Distinguish generated suggestions from ledger totals and identify the destination, existing value, possible duplicate and payment effect in [draft review](../../app/src/main/java/app/myfinbuddy/android/AssistantReview.kt).

The [welcome screen](../../app/src/main/java/app/myfinbuddy/android/AssistantExamples.kt) leads with four questions. Collapse the grid to a single column when text needs room. Keep the [FinBuddy squirrel](../../app/src/main/java/app/myfinbuddy/android/AssistantMark.kt) identifiable when motion is off. After the first reply, keep the prompt library behind the grid button. Display each category’s share only when the nonnegative breakdown adds up to the displayed total. Keep the generated text label separate from calculated amounts and show the active profile on each unsaved proposal.

Use the same squirrel as the splash and Home wordmark for the agent entry, greeting, optional chat prompts, waiting state and replies. Its [poses](../../app/src/main/java/app/myfinbuddy/android/AssistantMark.kt) follow the outline of the 208 px buddy asset. If that asset changes, recheck the ear, neck and tail joins. Animate on the draw pass and stop the loop with the pending request. Keep **Stop reply** and the accessible status independent of the motion. Fast ledger replies should appear immediately.
