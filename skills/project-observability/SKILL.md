---
name: project-observability
description: Maintain and verify FinBuddy Android Dynatrace actions, diagnostics opt-in, and telemetry privacy for native app changes.
---

# FinBuddy Android observability

Start with [FinBuddyDiagnostics.kt](../../app/src/main/java/app/myfinbuddy/android/FinBuddyDiagnostics.kt) and [DiagnosticsSettings.kt](../../app/src/main/java/app/myfinbuddy/android/DiagnosticsSettings.kt). The app initializes the SDK only with usage diagnostics enabled. The default is off. Automatic user-action detection and screen recording are disabled, and the event modifier filters UI interaction data. The same choice applies in private and connected use, independently of SMS permissions and Google sign-in.

- Add app actions through the fixed-name interface. Record outcomes at the actual state transition. For example, the signed-in SMS sync action follows a successful expense sync. Keep amounts, message text, sender and reference details, profile names, contact data and receipt contents outside telemetry. Preserve ledger operation if SDK startup or export fails.
- To verify a changed path, use a dedicated test install and synthetic records. Exercise the action with diagnostics enabled and confirm the named event in the intended Dynatrace frontend over the test time window. Also exercise opt-out and confirm the app suppresses the corresponding action. Use the [SMS verification evidence](../../TESTING.md#import-earlier-sms) for prior examples.
- For changes crossing into Firebase, use the [backend repository](https://github.com/theharithsa/finbuddy) and the [pinned dt-obs reference](../README.md) for API and expense audit traces. A named mobile action confirms the client observation. Use the backend's committed result and trace evidence for claims about writes or client-to-server correlation.

Ask FinBuddy keeps prompts, retrieved records, predictions and summaries local. Do not log them or include them in Dynatrace actions, crash descriptions or analytics. The [assistant](../../app/src/main/java/app/myfinbuddy/android/MoneyAssistantScreen.kt) uses transient state and does not start a telemetry session.

The [chat model download](../../app/src/main/java/app/myfinbuddy/android/LocalChat.kt) is a static file request. Keep credentials, conversation context and ledger information out of the request, logs and diagnostics. Use only synthetic inputs for native and release testing. Confirmed changes follow the ordinary editor path. A generated sentence or an opened draft must never count as a saved record.
