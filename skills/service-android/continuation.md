# FinBuddy Android continuation

The browser handoff in #18 pairs with theharithsa/finbuddy#288. Build 7 predates this alias. Publish a higher version code through the normal Play release before advertising support. Test both fresh and upgraded installs, including a changed icon.

Find the Android source in the [FinBuddy Android repository](https://github.com/theharithsa/finbuddy-mobile-android) and its tracked work on the [Android project board](https://github.com/users/theharithsa/projects/7). [app/build.gradle](../../app/build.gradle) contains version 1.3.0, code 7. This repository owns the [hosted Android source](../../integration/README.md). The [FinBuddy web repository](https://github.com/theharithsa/finbuddy) owns the shared deployment and integration. [Transferred issues and original PRs](references/work-history.md)

- **Release** · The maintainer's local `artifacts/Play-1.3.0.md` records the signed bundle, reviewer material and Play submission 5. Play Console showed the build 7 Closed testing – Alpha rollout as published on 19 December 2026. Check the [submission](https://play.google.com/console/u/0/developers/4633649965295382999/app/4973678488802274848/publishing/submission-activity/5/details) for the present status.
- **Backend** · The same release record identifies the staging acceptance, production revisions and synthetic cleanup for the SMS routes. Read [production run 49970136944](https://github.com/theharithsa/finbuddy/actions/runs/49970136944) before relying on a historical deployment result.
- **Android evidence** · The [build 7 checks](../../TESTING.md#import-earlier-sms) include 28 JVM tests, 19 instrumented tests, release lint, private and signed-in history, and named Dynatrace actions in a synthetic Business run. A smoke test using a signed APK generated from the AAB is recorded separately. The recorded tests leave Play-installed physical-device verification open.

The App Launchpad Android verification update adds five checked CI jobs under the existing FinBuddy Android required context. Store signing, production account checks and live observability evidence are recorded through the separate release path.
