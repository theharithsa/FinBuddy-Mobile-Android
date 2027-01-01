# FinBuddy on-device language model

The Android client includes a small English causal language model for FinBuddy. It learns routing, category names and constrained summaries. It cannot hold an open-ended conversation or perform financial actions. The app needs no inference service, account, model download or native machine-learning runtime.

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

1. The app supplies only the active workspace's currently readable collections. A question is limited to 180 characters. The client binds the month and optional search phrase separately. The model predicts one of eight read operations, subject to vocabulary, confidence and permission checks.
2. [MoneyAssistant.kt](../../app/src/main/java/app/myfinbuddy/android/MoneyAssistant.kt) retrieves matching rows in memory. Category word matches take precedence over note word matches. Bill payment links, earlier unpaid occurrences, budget caps, dated income and expenses use the existing ledger conventions. Holdings are the latest recorded balances. Cash flow is income minus spending. The Home balance also deducts unpaid bills. Answers reflect the loaded snapshot. A cloud refresh can change that snapshot.
3. This is structured retrieval-augmented generation. Retrieved evidence is reduced to typed facts such as a spending majority and its leading category, a late bill or a category over its limit. The GRU generates a short sentence token by token. Only an exact approved sequence for those facts is accepted. The app fills the slots once from the evidence, calculates every monetary value in paise and displays the supporting entries. A failed sentence check leaves the verified figures available. The model cannot select an account, submit a request or write data.
4. While editing an expense, the app tokenises the note and looks for matching notes in the current ledger, excluding the edited row. Two or more consistent prior labels supply a retrieved category token. A custom token points to the actual label in memory. Conflicts suppress the hint. A single prior example can veto a conflicting generic suggestion. Manual selection and the normal Save button remain authoritative.

## Boundaries

There is no persistent question history, vector store or on-device fine-tuning. Inference runs off the UI thread. The only process-wide cache is the immutable model. Raw SMS bodies, receipt files, contact lists and credentials are outside these inputs. Keep prompts, notes, responses and amounts out of logs and diagnostics. The existing cloud sync and private storage paths remain unchanged.

A small synthetic vocabulary can miss unfamiliar wording, regional names, misspellings or multiple questions. A high score can still select a wrong topic. Always display the interpreted topic, period and evidence. Expand coverage with fictional examples and held-out tests. A future write operation would need its own typed proposal, current access check and explicit user confirmation through the existing editor.
