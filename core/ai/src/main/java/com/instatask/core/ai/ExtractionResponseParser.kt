package com.instatask.core.ai

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

object ExtractionResponseParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val thinkBlock = Regex("""(?is)<think\b[^>]*>.*?</think\s*>""")
    private val thinkStart = Regex("""(?is)<think\b""")
    private val codeFence = Regex("""(?is)```(?:[a-z0-9_-]+)?\s*(.*?)\s*```""")

    fun parse(rawOutput: String): ExtractionOutcome {
        if (rawOutput.isBlank()) {
            return ExtractionOutcome.Failure(
                reason = "Extraction response is blank.",
                rawOutput = rawOutput,
            )
        }
        val unwrapped = rawOutput.replace(thinkBlock, "").trim()
        if (thinkStart.containsMatchIn(unwrapped)) {
            return ExtractionOutcome.Failure(
                reason = "Extraction response contains an unclosed <think> block.",
                rawOutput = rawOutput,
            )
        }
        if (unwrapped.isBlank()) {
            return ExtractionOutcome.Failure(
                reason = "Extraction response is blank.",
                rawOutput = rawOutput,
            )
        }
        val fencedContent = codeFence.find(unwrapped)?.groupValues?.get(1)?.trim()
        val content = fencedContent ?: run {
            val start = unwrapped.indexOf('{')
            val end = unwrapped.lastIndexOf('}')
            if (start >= 0 && end > start) unwrapped.substring(start, end + 1) else unwrapped
        }

        return try {
            ExtractionOutcome.Success(json.decodeFromString<ExtractedDelta>(content))
        } catch (exception: SerializationException) {
            ExtractionOutcome.Failure(
                reason = "Invalid extraction JSON: ${exception.message ?: "unable to decode response"}",
                rawOutput = rawOutput,
            )
        }
    }
}
