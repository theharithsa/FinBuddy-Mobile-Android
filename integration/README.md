# Hosted Android source

The [FinBuddy deployment](https://github.com/theharithsa/finbuddy) consumes these files from a pinned revision of this repository. It builds and serves them through the existing Firebase API and Hosting configuration.

- `api/src/android/` owns SMS assignment, automatic import, history import, and the matching API operations.
- `api/tests/android/` covers access, competing devices, retries, and duplicate amounts. Run it through the FinBuddy API's isolated Firebase emulator suite.
- `site/` owns the Android landing page, styles, media, reviewer videos, and the Android section of the privacy policy.

The host supplies shared authentication, profile access, ledger helpers, the privacy page shell, and public navigation. Preserve the API operation IDs, Firestore paths, privacy anchor, and media filenames when preparing an update. Publish changes through an Android PR. Update the host's pinned source through its staged release workflow after the Android PR merges.
