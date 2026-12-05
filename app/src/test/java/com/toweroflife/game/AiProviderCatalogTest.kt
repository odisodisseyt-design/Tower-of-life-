package com.toweroflife.game

import org.junit.Assert.*
import org.junit.Test

class AiProviderCatalogTest {
    @Test fun extractsNarrativeIncrementallyFromStructuredJson() {
        assertEquals(null, extractNarrativePrefix("""{"outcome":"success"}"""))
        assertEquals("Первые", extractNarrativePrefix("""{"narrative":"Первые"""))
        assertEquals("Первые\nстроки", extractNarrativePrefix("""{"narrative":"Первые\\nстроки","outcome":"success"}"""))
        assertEquals("Он сказал: \"да\"", extractNarrativePrefix("""{"narrative":"Он сказал: \\"да\\""}"""))
        assertEquals("Привет", extractNarrativePrefix("""{"narrative":"Привет","outcome":"success"}"""))
    }

    @Test fun detectsProvidersOnlyFromDistinctivePrefixes() {
        assertEquals("openrouter", AiProviderCatalog.detect("sk-or-v1-example")?.id)
        assertEquals("groq", AiProviderCatalog.detect("gsk_example")?.id)
        assertEquals("cerebras", AiProviderCatalog.detect("csk-example")?.id)
        assertEquals("xai", AiProviderCatalog.detect("xai-example")?.id)
        assertEquals("openai", AiProviderCatalog.detect("sk-proj-example")?.id)
    }

    @Test fun ambiguousAndUnknownKeysAreNotGuessed() {
        assertNull(AiProviderCatalog.detect("sk-example"))
        assertNull(AiProviderCatalog.detect("random-token"))
        assertNull(AiProviderCatalog.detect(""))
    }

    @Test fun everyPresetHasAStableIdAndCompatibleEndpointExceptCustom() {
        assertEquals(AiProviderCatalog.presets.size, AiProviderCatalog.presets.map { it.id }.toSet().size)
        AiProviderCatalog.presets.filter { it.id != "custom" }.forEach {
            assertTrue(it.endpoint.startsWith("https://"))
            assertTrue(it.suggestedModel.isNotBlank())
        }
        assertEquals("custom", AiProviderCatalog.byId("missing").id)
    }

    @Test fun openRouter402ExplainsCreditAndKeyLimits() {
        val noCredits = """{"error":{"code":402,"message":"Insufficient credits","metadata":{"limit_source":"openrouter_credits"}}}"""
        val keyLimit = """{"error":{"code":402,"message":"Key limit exceeded","metadata":{"limit_source":"openrouter_key_limit"}}}"""
        val inFlight = """{"error":{"code":402,"message":"Budget exhausted","metadata":{"limit_source":"openrouter_in_flight_budget"}}}"""
        assertTrue(formatProviderHttpError(402, noCredits).contains("кредиты"))
        assertTrue(formatProviderHttpError(402, keyLimit).contains("лимит расходов этого API-ключа"))
        assertTrue(formatProviderHttpError(402, inFlight, "30").contains("30 сек."))
    }

    @Test fun providerAuthAndModelErrorsAreActionable() {
        assertTrue(formatProviderHttpError(401, """{"error":{"message":"bad key"}}""").contains("HTTP 401"))
        assertTrue(formatProviderHttpError(404, """{"error":{"message":"model not found"}}""").contains("имя модели"))
    }

    @Test fun keyDetectionDoesNotOverwriteManuallySelectedModel() {
        assertEquals("openai/gpt-4.1", AiProviderCatalog.modelAfterKeyDetection("openai", "openai/gpt-4.1", "openrouter"))
        assertEquals("openai/gpt-4.1-mini", AiProviderCatalog.modelAfterKeyDetection("openai", "gpt-4.1-mini", "openrouter"))
        assertEquals("openai/gpt-4.1-mini", AiProviderCatalog.modelAfterKeyDetection("openai", "", "openrouter"))
    }

    @Test fun modelFallbackAlwaysMatchesSelectedProvider() {
        assertEquals("deepseek-chat", AiProviderCatalog.modelFor("deepseek", null))
        assertEquals("meta-llama/Llama-3.3-70B-Instruct-Turbo", AiProviderCatalog.modelFor("together", ""))
        assertEquals("openai/gpt-4.1-mini", AiProviderCatalog.modelFor("openrouter", null))
        assertEquals("my-custom-model", AiProviderCatalog.modelFor("custom", "my-custom-model"))
        assertEquals("", AiProviderCatalog.modelFor("custom", null))
    }

}
