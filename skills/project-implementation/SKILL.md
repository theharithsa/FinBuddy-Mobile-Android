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

## On-device assistant

Train only from the fictional corpus in the [training source](../../tools/assistant/train.py). Keep the model format, operation tokens, evidence vocabulary and [Kotlin decoder](../../app/src/main/java/app/myfinbuddy/android/FinBuddyLanguageModel.kt) aligned. When adding an operation, declare its complete read grants in [MoneyQuestion](../../app/src/main/java/app/myfinbuddy/android/MoneyAssistant.kt). Reuse ledger arithmetic and payment links, project reviewed evidence into bounded model inputs and interpolate verified values only. Keep prompts separate from editor writes. Identical prior notes must belong to the active profile, agree on the category and exclude the current edit.

[MoneyConversation](../../app/src/main/java/app/myfinbuddy/android/MoneyConversation.kt) binds a follow-up to its checked evidence. Keep [action proposals](../../app/src/main/java/app/myfinbuddy/android/MoneyActions.kt) separate from [free-form generation](../../app/src/main/java/app/myfinbuddy/android/LocalChat.kt). Only explicit user text may initiate a proposal. Validate each correction against the current writable kinds. Use a typed category reference for a unique match. Never substitute an expense note, account name or generated reply into a command. Reuse the normal editor and its final Save or payment confirmation. Reset pending work and editor state when grants, profile, visibility or the readable snapshot change. Keep the optional model’s fixed URL, size, SHA-256 and failure cases in sync with the [model guide](../../tools/assistant/README.md).

Pass only readable questions and writable actions to both the welcome area and the [prompt library](../../app/src/main/java/app/myfinbuddy/android/AssistantExamples.kt). A question runs through the conversation engine. An action example only fills the editable field. Host the library and its callbacks under the same snapshot key as the thread and editor. Preserve the fixed review and save sequence even when a message names a record exactly.
