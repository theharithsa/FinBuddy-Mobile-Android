# FinBuddy on-device language model

FinBuddy combines a bundled English model for ledger questions and expense suggestions with an optional local chat model. A separate planner prepares changes for review. The core ledger features work without a network connection or model download.

## Training

[train.py](train.py) contains the complete training material. All 4,008 examples are generated from hand-authored FinBuddy questions, fictional note fragments, synthetic prior category choices and financial summary patterns. There are no user exports or external weights. The 73,351 trainable parameters comprise a 32-dimensional token embedding, a single 80-unit GRU and a next-token projection over 407 tokens. Training uses cross-entropy on the continuation tokens. The export folds the input projection into the token table. The model asset is 605,841 bytes.

To reproduce on a local checkout with Python 3.12, run the following from the repository root. This regenerates the checked-in model asset. Run it in a clean branch if comparing a candidate.

```sh
python3.12 -m venv /tmp/finbuddy-training
/tmp/finbuddy-training/bin/python -m pip install torch==2.7.1 numpy==2.2.6
/tmp/finbuddy-training/bin/python tools/assistant/train.py
shasum -a 256 app/src/main/assets/finbuddy.gru
./gradlew :app:testDebugUnitTest --tests '*MoneyAssistantTest'
```

The reference CPU run on Apple silicon with Python 3.12.16 produced SHA-256 `98c0e391dfd2d90623ec17688f9a7b0e3b5f88e1adc4dcf5f024e9bd33450a6b` twice. Numerical libraries on different hardware may differ. The training script checks teacher-forced token errors before export. Use the independent Android tests for actual decoding, including unseen paraphrases, unsupported requests and changed balances. The training checks do not estimate accuracy on customer questions.

## Runtime and retrieval

1. The app supplies only the active workspace's currently readable collections. The composer accepts up to 360 characters. The bundled question router handles up to 180. The client binds the month and optional search phrase separately. The model predicts one of eight read operations, subject to vocabulary, confidence and permission checks.
2. [MoneyAssistant.kt](../../app/src/main/java/app/myfinbuddy/android/MoneyAssistant.kt) retrieves matching rows in memory. Category word matches take precedence over note word matches. Bill payment links, earlier unpaid occurrences, budget caps, dated income and expenses use the existing ledger conventions. Holdings are the latest recorded balances. Cash flow is income minus spending. The Home balance also deducts unpaid bills. Answers reflect the loaded snapshot. A cloud refresh can change that snapshot.
3. This is structured retrieval-augmented generation. Retrieved evidence is reduced to typed facts such as a spending majority and its leading category, a late bill or a category over its limit. The GRU generates a short sentence token by token. Only an exact approved sequence for those facts is accepted. The app fills the slots once from the evidence, calculates every monetary value in paise and displays the supporting entries. A failed sentence check leaves the verified figures available. The model cannot select an account, submit a request or write data.
4. While editing an expense, the app tokenises the note and looks for matching notes in the current ledger, excluding the edited row. Two or more consistent prior labels supply a retrieved category token. A custom token points to the actual label in memory. Conflicts suppress the hint. A single prior example can veto a conflicting generic suggestion. Manual selection and the normal Save button remain authoritative.

## Conversation and actions

[MoneyConversation.kt](../../app/src/main/java/app/myfinbuddy/android/MoneyConversation.kt) routes user requests. Checked questions retain an operation, search and period. Follow-ups reuse that scope and recheck every source. Comparisons require data in both months and match elapsed days. A what-if purchase subtracts from current income less spending and unpaid bills without writing. No chat model is required for these paths.

[MoneyActions.kt](../../app/src/main/java/app/myfinbuddy/android/MoneyActions.kt) recognises a single explicit English ledger instruction. It parses INR amounts with the ledger parser, identifies supported dates and methods, proposes a category with the bundled model, and can request a missing amount or due date. A correction revalidates the original request. A reference to a category must resolve from checked spending evidence. A tie, duplicate note, multiple matching bills, unknown category or unavailable grant needs clarification or a manual choice. A same-date, same-amount match warns before review.

[AssistantReview.kt](../../app/src/main/java/app/myfinbuddy/android/AssistantReview.kt) opens the native expense, household, planning or payment editor. Only the latest proposal is active. The user must confirm there, including for a change to an existing category, limit or holding. The payment editor offers a link to an existing expense or a new expense for a completed payment. The normal workspace and repository checks govern the write. No free-form response or retrieved record is parsed as an instruction.

## Optional free-form chat

[LocalChat.kt](../../app/src/main/java/app/myfinbuddy/android/LocalChat.kt) uses [LiteRT-LM for Android](https://github.com/google-ai-edge/LiteRT-LM/blob/main/docs/api/kotlin/getting_started.md) 0.20.1 on CPU. The user can install [Qwen3 0.6B INT4](https://huggingface.co/litert-community/Qwen3-0.6B-int4/tree/677c3daa175e7950962460ef052355a7f92e3049), the non-thinking export under Apache 2.0. This general model is separate from the FinBuddy-trained GRU. We do not train either model on user data.

* The fixed HTTPS request carries no ledger or chat parameters. Hugging Face and its delivery infrastructure see the download request and network metadata. It uses the app’s existing Internet permission. The model is optional on ARM64 and x86-64 with at least 3.4 GB of reported memory. Low available memory can prevent generation.
* The file is 347,251,840 bytes with SHA-256 2df6821ec12702dafd33915e7a1a1adc7c4b053f3672fd9555dfaf3a114c4139. Validate byte count and hash before installation and each load. Keep weights outside Android backup. Removal deletes the model and clears its private runtime cache. Preserve [the release rules](../../app/assistant-rules.pro) for native callbacks and Kotlin accessors.
* [ChatRequest.kt](../../app/src/main/java/app/myfinbuddy/android/ChatRequest.kt) can supply up to two recent exchanges and a compact summary from permitted evidence. For example, it can name a leading built-in spending category or indicate an over-budget month. Custom labels, raw ledger rows, payment IDs, SMS bodies, receipt files and contacts stay outside the generative input. A user can still type private text into their own prompt.
* Each turn gets a fresh native session with a 1,280-token context and a 144-token reply limit. No tools are registered. Generated replies are labelled and limited to short complete sentences. The app rejects common claims of completed actions and omits sentences with digits or currency symbols. These checks cannot guarantee factual accuracy. The checked card and source links remain separate.
* The temporary UI keeps at most eight exchanges and one active draft. Leaving, recreation, hiding amounts, clearing the conversation or changing the profile, permissions or loaded financial snapshot drops that state. Keep prompts, notes, generated text, values and retrieved evidence out of diagnostics. The model cache stores weights. There is no saved transcript, remote inference, vector store or personal fine-tuning.

The grammar and small models can miss unusual phrasing or interpret a topic incorrectly. Include fictional examples, adversarial input, no-download mode, grant changes, real native inference and minified builds in [verification](../../TESTING.md#on-device-assistant). The action set covers bookkeeping only. Banking, autonomous transfers and prompt-triggered deletion are outside it.
