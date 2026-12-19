# SMS expense import

[SmsRecognition.kt](../../../app/src/main/java/app/myfinbuddy/android/SmsRecognition.kt) parses supported INR transaction alerts. [SmsImportUi.kt](../../../app/src/main/java/app/myfinbuddy/android/SmsImportUi.kt) and [SmsHistoryScreen.kt](../../../app/src/main/java/app/myfinbuddy/android/SmsHistoryScreen.kt) own the disclosure, permission and review experiences. Keep the flows distinct.

| Flow | Permission | Behavior |
| --- | --- | --- |
| Automatic import | `RECEIVE_SMS` | [TransactionSmsReceiver.kt](../../../app/src/main/java/app/myfinbuddy/android/TransactionSmsReceiver.kt) processes new bank, card or UPI alerts. [SmsExpenseImport.kt](../../../app/src/main/java/app/myfinbuddy/android/SmsExpenseImport.kt) routes each recognised alert to an enabled ledger and uses retry-safe expense identities. |
| Import earlier SMS | `READ_SMS` | [SmsHistory.kt](../../../app/src/main/java/app/myfinbuddy/android/SmsHistory.kt) reads the chosen date range on request. The user reviews the destination and recognised expenses before saving. The results show imported alerts and clear reasons for skips. |

- Show the relevant disclosure before asking Android for permission. Help the user recover if permission is denied or later revoked. One-time inbox import leaves the automatic setting as the user set it.
- For signed-in ledgers, the server owns the one-phone assignment per profile. Personal and Business can use different phones. Check permissions and assignment again on writes. The destination for an incoming alert comes from the configured ledger, even if a different profile is on screen. Preserve an existing assignment on conflict and explain how to release it.
- Keep original text and sender details in an encrypted attachment on the receiving phone. [Repository.kt](../../../app/src/main/java/app/myfinbuddy/android/Repository.kt) sends the parsed expense fields and a deduplication fingerprint with the destination profile and installation identifiers. Keep message content and transaction details out of telemetry.
- Automatic imports deduplicate repeated transaction alerts. For inbox history, also skip an equal amount in the selected ledger, even on a different day. Compare money at paisa precision and process the newest alerts first. Keep skipped results visible. A matching amount in another profile has no effect.

For a change to this path, exercise a synthetic payment alert and a non-payment message, denied and revoked permissions, repeat delivery or scan, an equal-amount skip, an attachment edit and the two-device conflict where applicable. Use the [profile and history walkthroughs](../../../TESTING.md#sms-import-by-profile) and the [backend implementation](https://github.com/theharithsa/finbuddy/blob/8ca4870d19fcb7054094457e3a685129c65337c7/api/src/android-sms.ts) for the checked API baseline.
