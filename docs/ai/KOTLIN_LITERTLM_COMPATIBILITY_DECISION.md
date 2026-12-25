# Kotlin and LiteRT-LM Model Compatibility Decision

**Purpose:** Decide whether InstaTask should keep its original Kotlin 2.2.10 toolchain or retain the Kotlin upgrade required by the selected LiteRT-LM/Qwen setup.

**Scope:** Issue 02, Subissue 1 — LiteRT-LM integration and model/runtime prototype. This note does not assign chat UI, settings UI, model download UX, database, or plan workflow work to the Subissue 1 owner.

**Status:** Decision pending physical-device prototype. The current branch has been upgraded and builds; the alternate Kotlin 2.2 path has not yet been prototyped on a device.

## Executive summary

The Kotlin issue is caused by the LiteRT-LM Android runtime's Kotlin metadata, not by the model's parameter count or model family. Replacing Qwen3 with another model does not by itself fix Kotlin compatibility. Keeping Kotlin 2.2.10 requires selecting an older LiteRT-LM runtime that Kotlin 2.2 can compile against, and then selecting a `.litertlm` artifact documented to run with that older runtime.

The current selection is Qwen3-0.6B with LiteRT-LM 0.19.1. The model card says `Qwen3-0.6B.litertlm` requires LiteRT-LM 0.18.0 or newer. Google documents that the Kotlin 2.2-compatible LiteRT-LM Android release is 0.16.1; versions 0.17.0, 0.17.1, 0.18.0 and 0.18.1 carry Kotlin 2.4.0 metadata and require a Kotlin 2.3-or-newer consumer. Therefore, the documented Qwen3 artifact and a Kotlin-2.2-compatible runtime do not currently overlap.

**Recommended decision:** Keep the Kotlin upgrade for the current Qwen3 path unless Kotlin 2.2.10 is a firm project constraint. If the team chooses to retain Kotlin 2.2.10, prototype LFM2.5-230M with LiteRT-LM 0.16.1 first. Treat successful compilation and actual Android inference as required gates, because LiteRT-LM 0.16.1 has a reported coroutine streaming runtime issue.

## Why Kotlin was upgraded

The project originally used Kotlin 2.2.10. The chosen LiteRT-LM Android artifact is `com.google.ai.edge.litertlm:litertlm-android:0.19.1`. Google's Kotlin API compatibility note says 0.17.0 through 0.18.1 carry Kotlin metadata 2.4.0 and fail with Kotlin 2.2.x compilers; Kotlin 2.3 or newer is required. Kotlin 2.2 is documented to work with LiteRT-LM 0.16.1.

That compatibility finding led to the Kotlin 2.4.21 and KSP 2.3.12 update in the current branch. The project also added `kotlin-metadata-jvm:2.4.21` to the app's KSP processor path to address the Hilt metadata-reader issue noted by Google's Android sample. The integrated `:app:assembleDebug` build has succeeded with these changes.

This build confirms compilation and packaging. It does not establish that existing user flows are behaviorally unchanged, nor that Qwen inference works on a physical device. Those require runtime checks.

## Compatibility facts

| Item | Verified requirement or status |
|---|---|
| Original project Kotlin | 2.2.10 |
| Current branch Kotlin | 2.4.21 |
| Current branch KSP | 2.3.12 |
| Current LiteRT-LM dependency | 0.19.1 |
| Qwen3 standard artifact | `Qwen3-0.6B.litertlm`; model card requires LiteRT-LM 0.18.0 or newer |
| Qwen3 recommended dynamic INT4 artifact | GPU path requires LiteRT-LM 0.19.0 or newer; CPU path 0.18.0 or newer |
| Kotlin 2.2-compatible LiteRT-LM release | 0.16.1, according to Google's Kotlin API guide |
| Current full debug build | Passed with Kotlin 2.4.21 / KSP 2.3.12 |
| Physical-device generation | Not yet verified |

## Option A: Keep Kotlin 2.4.21 and Qwen3-0.6B

Continue with the selected Qwen3 artifact and LiteRT-LM 0.19.1.

### Pros

- Keeps the originally requested Qwen3-0.6B model.
- Uses a LiteRT-LM runtime that satisfies the documented minimum for the Qwen3 artifact.
- The chosen runtime version is already declared, and the current app build passes after the Kotlin/KSP update.
- Preserves the current integration work rather than changing model artifact and runtime together.

### Cons and risks

- Changes the project's Kotlin compiler and KSP versions, which can expose toolchain or source compatibility problems elsewhere.
- A successful build is not a substitute for smoke-testing the app's existing chat, task/plan, feed, and persistence behavior.
- Real model loading, memory use, and generation still need validation on a supported physical Android device.
- Qwen3's current recommended dynamic INT4 artifact has external-weight and backend-specific constraints; use the exact artifact/runtime/backend requirements from its current model card.

### Best fit

Choose this if retaining Qwen3 is the priority and the team accepts updating and validating the Kotlin toolchain.

## Option B: Keep Kotlin 2.2.10 and move to LiteRT-LM 0.16.1

Select a different `.litertlm` artifact whose model card or device validation confirms compatibility with LiteRT-LM 0.16.1. A model change is necessary because the current Qwen3 artifacts require a newer runtime.

### Candidate 1: LFM2.5-230M

Model card: [litert-community/LFM2.5-230M](https://huggingface.co/litert-community/LFM2.5-230M)

The card states that the `.litertlm` bundles are tested with LiteRT-LM 0.16.x. It positions this 230M instruction model for data extraction and lightweight on-device agent pipelines. Listed artifacts include an int4 file around 177 MB and an int8 file around 266 MB. The card reports device measurements on Android hardware with LiteRT-LM 0.16.0.

**Pros**

- Best match among the reviewed candidates for structured extraction and short prompts.
- Smallest model footprint of these candidates, which is helpful for app-private downloads and lower-memory devices.
- Model card explicitly identifies 0.16.x compatibility and includes Android device measurements.
- License is identified as LFM Open License; review its terms for InstaTask's distribution before release.

**Cons and risks**

- Much smaller than Qwen3-0.6B; quality on long, ambiguous brain dumps and strict JSON output may be lower.
- The card's device measurements are not a guarantee for every device or this integrated app.
- The LiteRT-LM 0.16.1 coroutine streaming issue still needs attention. The Kotlin API exposes synchronous `sendMessage()`; calling it on the engine's existing background executor may avoid the reported Flow streaming path, but this must be validated against the exact 0.16.1 Android AAR.
- Need to check the exact artifact filename, model size, Android CPU/GPU support and license before pinning it in the downloader.

### Candidate 2: LFM2.5-1.2B-Instruct

Model card: [litert-community/LFM2.5-1.2B-Instruct](https://huggingface.co/litert-community/LFM2.5-1.2B-Instruct)

The model card says the non-`_v0200` files require LiteRT-LM 0.15 or newer and provides Android CPU measurements using 0.16.0. It is larger than LFM2.5-230M and may provide more capacity for instruction following.

**Pros**

- More model capacity than the 230M option while remaining in a runtime range compatible with Kotlin 2.2 through LiteRT-LM 0.16.1.
- The card includes Android CPU measurements for Pixel 8a and Galaxy S26 on LiteRT-LM 0.16.0.
- Offers int4 and int8 variants, allowing a team to choose a size/performance trade-off after device testing.

**Cons and risks**

- Larger download and memory footprint than the 230M model.
- The card reports a GPU engine-creation failure for one tested device/artifact combination; CPU should be the initial baseline unless device tests prove GPU is safe.
- Uses the LFM Open License, which must be reviewed for distribution.
- Same LiteRT-LM 0.16.1 streaming API concern applies.

### Candidate 3: Granite 4.1-3B

Model card: [litert-community/granite-4.1-3b](https://huggingface.co/litert-community/granite-4.1-3b)

The card states LiteRT-LM 0.16 or newer is required and lists an int4 artifact of about 2.19 GB.

**Pros**

- Explicitly lists compatibility with the 0.16 runtime family.
- Provides a larger instruct model that may handle more involved requests.
- Apache-2.0 is listed on the model card.

**Cons and risks**

- 2.19 GB is a poor fit for a first on-device model download in a lightweight mobile productivity app.
- Greater storage and memory pressure; lower-end Android support is less likely.
- The available device evidence and actual model quality for InstaTask's extraction schema need validation.
- Same LiteRT-LM 0.16.1 streaming API concern applies.

### Best fit for Option B

Prototype LFM2.5-230M first. Consider LFM2.5-1.2B only if the 230M model fails a small, agreed task-extraction quality set and target devices have enough memory and storage. Granite 4.1-3B is not recommended for the initial InstaTask prototype because of its download and memory footprint.

## Models not recommended for the Kotlin 2.2 route

### Qwen3-0.6B

The current model card lists the standard artifact as requiring LiteRT-LM 0.18.0 or newer. The recommended dynamic INT4 artifact requires 0.19.0 or newer on its GPU path (and 0.18.0 or newer on CPU). These versions exceed the documented Kotlin 2.2-compatible LiteRT-LM 0.16.1 release.

### Qwen2.5-0.5B-Instruct

The Hugging Face repository has Android LiteRT models, but its card says it has no `.litertlm` file for LiteRT-LM. It therefore cannot be dropped into the current LiteRT-LM `Engine` integration as-is.

## Known caveat for LiteRT-LM 0.16.1

There is a reported `NoSuchMethodError` affecting the Kotlin coroutine streaming path in LiteRT-LM 0.16.1. The issue report says a one-turn generation worked with a later runtime release, but that later release has Kotlin metadata incompatibility with Kotlin 2.2. For an older-runtime prototype:

1. Verify the exact `litertlm-android:0.16.1` API and transitive `kotlinx-coroutines` requirements.
2. Prefer the synchronous `Conversation.sendMessage()` call on the dedicated background executor for the first smoke test, if that method is present in the exact AAR.
3. Test repeated prompts and cleanup on a physical Android device.
4. Do not treat compilation alone as proof that generation works.

## Decision matrix

| Decision factor | Kotlin 2.4.21 + Qwen3 / LiteRT-LM 0.19.1 | Kotlin 2.2.10 + LFM2.5-230M / LiteRT-LM 0.16.1 |
|---|---|---|
| Preserves original requested model | Yes | No |
| Preserves original Kotlin version | No | Yes |
| Documented model/runtime compatibility | Yes, for selected Qwen3 artifact | Model card states 0.16.x tested |
| Build status in this repository | Full debug build passed | Not yet tested |
| Physical-device app inference | Not yet tested | Not yet tested |
| Download footprint | Qwen3 standard about 586 MB; recommended INT4 about 328 MiB | LFM2.5-230M int4 about 177 MB |
| Main project risk | Kotlin/KSP toolchain regression risk | Older runtime/API and output-quality risk |
| Recommendation | Preferred if Qwen3 is important | Preferred only if Kotlin 2.2 must be retained |

## Proposed verification plan for Subissue 1

Keep Subissue 1 limited to runtime and inference prototype work:

1. Confirm with the model-download subissue owner which artifact and filename they are targeting. Do not independently change the download UI or storage contract.
2. Use a short fixed test prompt and the existing `TaskIntelligenceEngine` abstraction.
3. Keep engine initialization and inference on one managed background executor and reuse the engine across requests.
4. For structured extraction, ask the shared-contract owner to confirm the exact output schema. Parse into the existing `ExtractedDelta`; do not invent a competing result format.
5. Confirm invalid output is recoverable and does not cause the source user message to be discarded. The worker/chat owners remain responsible for their persistence and presentation flow.
6. Build the app and run one real prompt on a supported physical device.
7. Record artifact, runtime, Kotlin/KSP versions, device/Android version, backend, load time, inference latency and any output parsing failure.
8. Only after evidence is collected, choose between keeping Kotlin 2.4.21 + Qwen3 and reverting to Kotlin 2.2.10 + the older-runtime model.

## Sources

- [Google LiteRT-LM Kotlin API guide](https://github.com/google-ai-edge/LiteRT-LM/blob/main/docs/api/kotlin/getting_started.md) — API, background initialization guidance, and Kotlin metadata compatibility notes.
- [Google LiteRT Android integration sample](https://github.com/google-ai-edge/litert-samples/tree/main/skills/android/litert-lm) — dependency setup, Hilt metadata note, private model file, and lifecycle guidance.
- [Qwen3-0.6B model card](https://huggingface.co/litert-community/Qwen3-0.6B) — artifact names, sizes and runtime requirements.
- [LFM2.5-230M model card](https://huggingface.co/litert-community/LFM2.5-230M) — runtime compatibility, intended extraction use and listed artifacts.
- [LFM2.5-1.2B-Instruct model card](https://huggingface.co/litert-community/LFM2.5-1.2B-Instruct) — runtime range and Android measurement notes.
- [Granite 4.1-3B model card](https://huggingface.co/litert-community/granite-4.1-3b) — runtime requirement, license and artifact sizes.
- [Qwen2.5-0.5B-Instruct model card](https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct) — repository note that no `.litertlm` artifact is provided.
- [LiteRT-LM 0.16.1 coroutine issue](https://github.com/google-ai-edge/LiteRT-LM/issues/3334) — reported streaming crash and runtime version notes.
