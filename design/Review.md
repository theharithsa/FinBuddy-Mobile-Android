# FinBuddy Android design review

The first question on Home is how much is left after bills. The next bill sits directly below the calculation. The most recent expense appears in the same view, so someone who just saved a receipt can check the result without opening a report.

## Product evidence

On 13 December 2026 I checked the [public site](https://myfinbuddy.app/), [mobile demo](https://myfinbuddy.app/app?demo=1), [FinVision sample](https://myfinbuddy.app/finvision?demo=1), [sign-in page](https://myfinbuddy.app/signin) and [Help Center](https://myfinbuddy.app/docs/). The demo identified itself as FinBuddy 3.8.0. The account-only flows below come from the local web source. No private account was used.

The sample month and plan follow the web checkout at `20556241e9b849cd2b9c769d687c911ba042b781`. The sources include `src/features/workspace/DemoWorkspace.tsx`, `WorkspaceShell.tsx`, `AccountApp.tsx`, `src/features/profiles/SharedWorkspace.tsx`, `src/features/finvision/sample.ts`, `api/shared/planning-forecast.ts` and `docs/design.md`. The scanned receipt and shared profile identities are original fictional examples.

## What to review

| Video | Screen | Review question |
| --- | --- | --- |
| 0:00 | Monthly balance | Does the balance stand out? Is the eye control easy to find? |
| 0:05 | Add and scan | Is it clear which total will be saved after the discount? |
| 0:16 | Bills & EMIs | Does the choice between recording and linking a payment make sense? |
| 0:30 | Expenses, Overview, Budgets | Can you trace the monthly figure to a category and then a purchase? |
| 0:38 | Savings | Are dated holdings easy to distinguish from forecasts? |
| 0:45 | FinVision | Is the effect of changing a deposit clear? |
| 0:53 | Profiles | Is it apparent who can change which records? |
| 1:04 | Settings | Are the amounts readable at night? |

The prototype includes account creation and recovery, income, scan uncertainty, payment apps, receipts, recurring templates, paid bills and schedules, limits, people and categories, a shared label library, planning, access controls, privacy and Developer Options. Empty, loading, offline, denied, viewer and planning-unavailable states can be inspected directly. KautilyaAI and Metrics Explorer stay marked as coming soon, consistent with the [product roadmap summary](https://myfinbuddy.app/).

## Proposed Android direction

- Keep FinBuddy’s squirrel, Google Sans, filled Material Symbols and lavender identity. An original daylight or nighttime scene frames the monthly figure. A raised plus button opens a bottom sheet. The eye masks amounts on Home.
- Use a 20 dp horizontal inset at the reference phone width. The main balance uses 47 sp, page titles 27–31 sp, section titles 21 sp, transaction labels 16 sp and supporting text 13 sp. Use ink `#232134` on white, lavender `#6245C6` for primary actions and `#191723` for the night surface. Retain words alongside status colours.
- The main destinations are Home, Expenses, Savings and More. Add is an action. Keep income, bills and the calculation one tap from Home. Keep actual holdings separate from estimates.
- Use short transitions for changes of destination, a rising sheet for entry, a line drawing for forecasts and a gentle crossfade for night mode. The browser preview respects reduced motion. Before release, verify 48 dp touch areas, TalkBack, font scaling, keyboard insets and back gestures in a native build.
- Proposed implementation after design review is Kotlin and Jetpack Compose with the existing Firebase project `finbuddy-2025`. Keep account IDs, isolated environment roots, profile permissions, integer paise and local calendar boundaries. Reuse the existing ledger and payment contracts. Access to a local preview grants no account permissions.

## Scope of this review

The primary sample interactions update memory in the open tab. The forecast uses ten beginning-of-month deposits, a fictional 7% annual assumption compounded quarterly, and ₹25,000 in linked savings. There is no bank connectivity or automatic money movement. The review does not perform OCR, send messages, issue tokens, store credentials or contact Firebase.

Secondary editors and preference choices illustrate layout and navigation. Only selected interactions are simulated. Review frames can be reached directly, so a frame may show a proposed signed-in capability alongside public demo figures. Production permissions and signed-out demo limits must follow the web contracts.

## App Launchpad handoff

Used the local App Launchpad 1.18.0 discovery and project-design checklists. The template working tree had local edits. Its base commit was `bad1c398767d43630b45617cdf18d984ed3606b1` and the skill file read for this review had SHA-256 `870065768af96d434ad43e5cc4eba8a54d206d90c2154b606d9c5fe9d4cf59c9`. This folder started empty and has no Git remote. Workflow adoption, an issue, PR and release are pending. The review did not modify the template or web project.

The next step after design approval is a native sign-in and Home flow with sample data and an isolated Firebase test environment. Compare the same account, month and profile in both clients. Verify a saved expense survives a reload, retrying a bill payment leaves one expense, a viewer cannot write, and an interrupted upload can be retried safely. Production operation and deployment remain untested.

## Design files

- [Offline review](FinBuddy.html) includes the font, icons and all pages. [Source](source/) contains the design board, drawing, components and timed walkthrough.
- [Checks](checks/) exercise Chromium layouts and example journeys. [Verification notes](Verification.md) describe scope and limits.
- Google Sans, Material Symbols, the squirrel and the sign-in mark came from the existing FinBuddy project. See [the font license](assets/google-sans.txt), [Material Symbols license](assets/material-symbols.txt) and [FinBuddy source license](assets/FinBuddy-LICENSE.txt).
