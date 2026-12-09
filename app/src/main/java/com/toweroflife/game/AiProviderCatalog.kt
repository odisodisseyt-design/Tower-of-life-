package com.toweroflife.game

/**
 * Curated directory of providers exposing the OpenAI Chat Completions-compatible API.
 * Key-prefix detection is deliberately conservative: ambiguous keys are never sent
 * to guessed endpoints. Users can always choose a provider or enter a custom URL.
 */
data class AiProviderPreset(
    val id: String,
    val name: String,
    val endpoint: String,
    val suggestedModel: String,
    val keyHints: List<String> = emptyList(),
    val note: String = ""
)

object AiProviderCatalog {
    val presets = listOf(
        AiProviderPreset("openai", "OpenAI", "https://api.openai.com/v1/chat/completions", "gpt-4.1-mini", listOf("sk-proj-", "sk-live-"), "Официальный API OpenAI."),
        AiProviderPreset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1/chat/completions", "openai/gpt-4.1-mini", listOf("sk-or-v1-"), "Единый доступ к моделям разных разработчиков."),
        AiProviderPreset("deepseek", "DeepSeek", "https://api.deepseek.com/chat/completions", "deepseek-chat", note = "Ключ обычно не имеет уникального префикса — выбирается вручную."),
        AiProviderPreset("groq", "Groq", "https://api.groq.com/openai/v1/chat/completions", "llama-3.3-70b-versatile", listOf("gsk_"), "Быстрый inference; ключи Groq обычно начинаются с gsk_."),
        AiProviderPreset("together", "Together AI", "https://api.together.xyz/v1/chat/completions", "meta-llama/Llama-3.3-70B-Instruct-Turbo"),
        AiProviderPreset("fireworks", "Fireworks AI", "https://api.fireworks.ai/inference/v1/chat/completions", "accounts/fireworks/models/llama-v3p3-70b-instruct"),
        AiProviderPreset("mistral", "Mistral AI", "https://api.mistral.ai/v1/chat/completions", "mistral-small-latest"),
        AiProviderPreset("cerebras", "Cerebras", "https://api.cerebras.ai/v1/chat/completions", "llama-3.3-70b", listOf("csk-")),
        AiProviderPreset("xai", "xAI", "https://api.x.ai/v1/chat/completions", "grok-3-mini", listOf("xai-")),
        AiProviderPreset("siliconflow", "SiliconFlow", "https://api.siliconflow.com/v1/chat/completions", "Qwen/Qwen2.5-72B-Instruct"),
        AiProviderPreset("novita", "Novita AI", "https://api.novita.ai/v3/openai/chat/completions", "meta-llama/llama-3.3-70b-instruct"),
        AiProviderPreset("nvidia", "NVIDIA NIM", "https://integrate.api.nvidia.com/v1/chat/completions", "meta/llama-3.3-70b-instruct"),
        AiProviderPreset("custom", "Свой OpenAI-compatible провайдер", "", "", note = "Укажи полный URL Chat Completions endpoint.")
    )

    fun byId(id: String): AiProviderPreset = presets.firstOrNull { it.id == id } ?: presets.last()

    /** Resolve an absent/blank saved model from the selected provider, not from a global default. */
    fun modelFor(providerId: String, savedModel: String?): String =
        savedModel?.takeIf { it.isNotBlank() } ?: byId(providerId).suggestedModel

    /** Keep an explicitly edited model when key-prefix detection changes the provider. */
    fun modelAfterKeyDetection(previousProviderId: String, selectedModel: String, detectedProviderId: String): String =
        if (selectedModel.isBlank() || selectedModel == byId(previousProviderId).suggestedModel) {
            byId(detectedProviderId).suggestedModel
        } else {
            selectedModel
        }

    /** Returns null when the key format does not uniquely identify a provider. */
    fun detect(key: String): AiProviderPreset? {
        val normalized = key.trim()
        if (normalized.isEmpty()) return null
        val matches = presets.filter { preset ->
            preset.id != "custom" && preset.keyHints.any { hint -> normalized.startsWith(hint, ignoreCase = true) }
        }
        return matches.singleOrNull()
    }
}
