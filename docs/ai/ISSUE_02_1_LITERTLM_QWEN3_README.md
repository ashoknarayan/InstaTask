# Issue 2.1: LiteRT-LM and Qwen3-0.6B

## Purpose

Integrate Google's LiteRT-LM Kotlin runtime behind the existing `TaskIntelligenceEngine` interface so InstaTask can extract task and goal data and generate short reel text locally on Android.

## Selected model and runtime

- **Model:** Qwen3-0.6B
- **Artifact:** `Qwen3-0.6B.litertlm`
- **Source:** [litert-community/Qwen3-0.6B on Hugging Face](https://huggingface.co/litert-community/Qwen3-0.6B)
- **Runtime:** `com.google.ai.edge.litertlm:litertlm-android:0.19.1`
- **Backend:** CPU
- **Storage:** app-private `filesDir/models/Qwen3-0.6B.litertlm`; weights are downloaded at runtime and are not bundled in the APK.

The model card requires LiteRT-LM 0.18.0 or newer for the standard artifact. Runtime 0.19.1 satisfies that requirement. The dynamic INT4 GPU artifact has a separate GPU runtime requirement; this implementation downloads the standard artifact and uses CPU.

## Implementation

- `LiteRtTaskIntelligenceEngine` implements the existing `TaskIntelligenceEngine` abstraction.
- A singleton engine is initialized lazily and reused. A conversation is created for each request and closed after the response to avoid carrying prompt history between requests.
- Engine initialization and inference run on a dedicated single-thread coroutine dispatcher.
- Extraction output is decoded into the existing `ExtractedDelta` contract. The prompt asks the model to preserve distinct user priorities and provide actionable goal steps.
- `FallbackIntelligenceEngine` uses `FakeIntelligenceEngine` when the model is missing or on-device inference fails, preserving the existing app flow.
- `ModelArtifactManager` downloads into app-private storage and installs the completed file after checking the HTTP payload length.

## Build and device verification

Build the debug app from the repository root:

```powershell
.\gradlew.bat :app:assembleDebug
```

Install the debug app on a supported Android device, download the model from the app's Model screen, and submit a short prompt through the existing Talk flow. Confirm that a result appears, then send another prompt to confirm the managed engine can serve repeated requests.

The build has been reported successful, and feed generation has been exercised on a physical phone. Keep the following device measurements with the issue or PR; they are device-specific and should not be guessed:

| Measurement | Result |
| --- | --- |
| Phone model | Not recorded |
| Android version | Not recorded |
| Backend | CPU |
| First model load time | Not recorded |
| Warm inference latency | Not recorded |
| Output/parsing failures | Not recorded |

## Relevant source files

- `core/ai/src/main/java/com/instatask/core/ai/LiteRtTaskIntelligenceEngine.kt`
- `core/ai/src/main/java/com/instatask/core/ai/ModelArtifactManager.kt`
- `core/ai/src/main/java/com/instatask/core/ai/FallbackIntelligenceEngine.kt`
- `core/ai/src/main/java/com/instatask/core/ai/di/AiModule.kt`
- `gradle/libs.versions.toml`

## References

- [LiteRT-LM Kotlin API guide](https://developers.google.com/edge/litert-lm)
- [Qwen3-0.6B model card and artifact requirements](https://huggingface.co/litert-community/Qwen3-0.6B)
- [Kotlin/LiteRT-LM compatibility decision](KOTLIN_LITERTLM_COMPATIBILITY_DECISION.md)
