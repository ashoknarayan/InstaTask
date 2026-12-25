package com.instatask.core.ai

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

object ExtractionResponseParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val thinkBlock = Regex("""(?is)<think\b[^>]*>.*?</think\s*>""")
    private val codeFence = Regex("""(?is)^\s*```(?:[a-z0-9_-]+)?\s*(.*?)\s*```\s*$""")

    fun parse(rawOutput: String): ExtractionOutcome {
        val unwrapped = rawOutput.replace(thinkBlock, "").trim()
        val content = codeFence.matchEntire(unwrapped)?.groupValues?.get(1)?.trim() ?: unwrapped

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
