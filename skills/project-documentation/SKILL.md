---
name: project-documentation
description: Update FinBuddy Android user instructions, test evidence, release notes, reviewer instructions or supporting privacy documentation.
---

# FinBuddy Android documentation

Keep the Android website focused on what the app shows. Put setup answers below the install action. Preserve the two sign-in labels, limits, optional SMS choice, support and update warning.

Review each Android tour chapter against reachable Compose screens. Check the SMS history amount rule, in-place upgrade warning, sample arithmetic and Play and browser links in both publication targets. Label illustrative amounts explicitly.

Choose the surface that owns the information.

| Surface | Include |
| --- | --- |
| [README](../../README.md) | Current user routes and supported behavior, build prerequisites and the public Google Play install link |
| [TESTING.md](../../TESTING.md) | Reproduction steps and observed checks tied to a build and environment |
| Local release records in `artifacts/` | Signed artifact, checksum, test evidence, Play status, reviewer walkthrough and backend revision when relevant |
| [Design reviews](../../design/Review.md) | Approved journeys, scenarios, motion and limitations of the prototype |
| [Public Android privacy notice](https://myfinbuddy.app/docs/privacy-policy.html#android-closed-beta) | Disclosures for local storage, uploads, SDKs and permissions, maintained in the [Android integration](../../integration/site/android-privacy.json) and published by the [FinBuddy web repository](https://github.com/theharithsa/finbuddy) |

Check menu names and visible states against the current app. For SMS or receipt changes, describe what stays on the device, what the selected cloud profile receives, and exactly when permission is requested. Stage reviewer videos and screenshots with synthetic data. For release status, report the current Play state and link to the submission when available.

For Ask FinBuddy, document English INR examples, the temporary conversation, the optional Hugging Face download and the steps to remove its weights. Explain the separate evidence and AI labels, which prompt corrections are supported, and when existing cloud sharing applies. Check the Android privacy paragraph in the [hosted source](../../integration/site/android-privacy.json) before changing the website pin. Keep development examples distinct from Play availability.
