---
name: project-handoff
description: Resume or hand off FinBuddy Android work using the actual checkout, release artifact and current provider evidence.
---

# FinBuddy Android handoff

Read the [service continuation](../service-android/continuation.md), then confirm the checkout, app version in [app/build.gradle](../../app/build.gradle), and the issue, build or deployment that owns the work. Use GitHub or Play Console when their current state matters. The app and the [FinBuddy web and Firebase repo](https://github.com/theharithsa/finbuddy) have separate source and release evidence.

For a handoff, record the task, changed files, source revision or artifact checksum, actual check results, and remaining dependencies. For a store release, distinguish signed, uploaded, submitted, approved, published and installed. For telemetry, distinguish a local action from a searchable record in Dynatrace. Link the owning evidence and date the observation.

Update the continuation with facts that help resume the current change. Keep detailed historical logs in the test or release record. If Git metadata is unavailable, identify the inspected workspace and artifact instead of assigning a revision from the backend.

For an assistant handoff record the model source, whether the optional download actually ran, both offline and minified chat checks, the tested workspace permissions and the current publication state. Reference the [on-device verification](../../TESTING.md#on-device-assistant). Preserve only synthetic example media. Exclude temporary model files, credentials and signing material from the repository.
