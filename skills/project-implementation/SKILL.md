---
name: project-implementation
description: Implement features or fixes in the FinBuddy Android app while preserving ledger contracts, existing data and profile access.
---

# FinBuddy Android implementation

Use [service-android](../service-android/SKILL.md) to find the owning code and [the continuation](../service-android/continuation.md) to locate the latest checked work. Inspect the current sources before using a release note or prototype as an implementation reference.

- Route Compose state through the existing model and repository. Reuse the domain's INR money and date handling. Preserve rounding, optional fields and records created by older versions. An editor updates the domain fields it owns and preserves web-managed fields.
- Treat private, sample, Personal and shared profiles as distinct data destinations. Enforce role and destination checks through the ordinary write path, and account for an expired session, revoked membership or profile switch during a request. Preserve stable request keys and revision checks for writes that can retry.
- For a cross-repo change, compare the Android data adapter with the matching API and Firebase contract in the [FinBuddy backend](https://github.com/theharithsa/finbuddy). Keep the existing app package, install and sign-in paths compatible. Route any backend dependency through its own staging and promotion workflow.
- For work on financial alerts, read the [SMS import contract](../service-android/references/sms-import.md). For build or behavior verification, select the checks in [project-testing](../project-testing/SKILL.md).
