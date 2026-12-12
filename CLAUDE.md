# Voice Panel: notes for agents

Read README.md "Adding a handler" and its rules before changing anything.

- One feature per folder under `app/src/main/java/app/voicepanel/features/<name>/`. Work only in
  your folder and its tests; shared code (`core/`, `accessibility/`, manifest, `FeatureRegistry.kt`)
  changes only when unavoidable, small and additive, because other feature branches run in parallel.
- No paid/cloud AI. Command understanding is templates + rules, on device.
- minSdk 29, must stay light on low-end phones: no Compose/AppCompat, no background work.
- Intents/deep links first; accessibility taps by label/id with OCR fallback; never by coordinates.
- CI (`.github/workflows/build.yml`) runs `testDebugUnitTest`, `assembleDebug`, `assembleRelease`.
