---
name: project-deployment
description: Prepare, submit or verify a FinBuddy Android release on the authorized Google Play track and record its packaging and rollout evidence.
---

# FinBuddy Android release

Check the [build configuration](../../app/build.gradle), the [latest recorded handoff](../service-android/continuation.md), and Play Console for the intended track and highest uploaded version code. The existing package is `app.myfinbuddy.android`. Closed beta work uses the existing Closed testing – Alpha track.

The default branch requires a pull request, an up-to-date candidate, both GitHub Actions checks and the GitGuardian check. Check the live ruleset and the PR's exact revision when changing release tooling or merge requirements. [Ruleset configuration](../../.github/rulesets/default-branch.json)

For a release to both test tracks, upload the signed bundle once to Internal testing. Use FinBuddy’s own approved internal email list. Promote that version or select it from the bundle library for Closed testing – Alpha, retaining the existing closed tester group and countries. Verify the two statuses separately. An internal rollout can be available while the closed update awaits review.

1. Use the existing Firebase configuration for `finbuddy-2025`. Build without `-PfinbuddyEmulators=true` and run `./gradlew :app:testDebugUnitTest :app:lintRelease :app:bundleRelease` on local storage. See [Firebase and release builds](../../README.md#firebase-and-release-builds). Apply the approved upload signing configuration and verify the actual signed output.
2. Validate the AAB, package, version and upload certificate. Check the matching R8 mapping and native symbols, record the bundle checksum, and smoke-test an APK generated from the release bundle on an isolated test device. For updates, confirm that an in-place upgrade preserves private records. Keep keystore passwords and credentials out of commands, notes and artifacts.
3. If the app depends on a backend change, verify the compatible API and public policy updates before rollout. For changed SMS permissions or data uses, check the merged manifest against the privacy notice, disclosure and Play declaration. Include a reproducible review path with sample messages. Use the owner's authorization for any new required attestations. [Google Play SMS permission policy](https://support.google.com/googleplay/android-developer/answer/10208820?hl=en)
4. Upload or reuse the verified bundle on the authorized track, read back the version, mapping and symbols, and resolve validation errors. Review the intended changes in Publishing overview and submit them. Verify Submission activity and the track status before telling testers a build is available. [Google Play release guide](https://support.google.com/googleplay/android-developer/answer/9859348?hl=en)
5. Record the artifact, version, track, regions, submission and observed status. If recovery is needed, check Play's available rollout controls, the installed version and backend compatibility. An update distributed to existing installations needs a higher version code and the established Play app signing identity. Preserve private records through recovery.
