package com.tanzu.demo.planrecommender.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Iterator;
import java.util.Map;
import java.util.Optional;

/**
 * Resolves GenAI credentials from whatever service gets bound via `cf bind-service`
 * (VCAP_SERVICES), so the app never hardcodes a specific marketplace offering name.
 * Falls back to local application properties for running outside Cloud Foundry.
 */
@Configuration
public class GenAiConfig {

    private static final Logger log = LoggerFactory.getLogger(GenAiConfig.class);

    @Value("${genai.api-base:}")
    private String localApiBase;

    @Value("${genai.api-key:}")
    private String localApiKey;

    @Value("${genai.model:gpt-4o-mini}")
    private String localModel;

    @Bean
    public OpenAiChatModel openAiChatModel() {
        GenAiCredentials creds = resolveFromVcapServices().orElseGet(this::resolveFromLocalProperties);
        log.info("GenAI service resolved: baseUrl={}, model={}", creds.baseUrl(), creds.model());

        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl(creds.baseUrl())
                .apiKey(creds.apiKey())
                .build();

        return OpenAiChatModel.builder()
                .openAiApi(openAiApi)
                .defaultOptions(OpenAiChatOptions.builder().model(creds.model()).build())
                .build();
    }

    @Bean
    public ChatClient chatClient(OpenAiChatModel chatModel) {
        return ChatClient.builder(chatModel).build();
    }

    private Optional<GenAiCredentials> resolveFromVcapServices() {
        String vcapServices = System.getenv("VCAP_SERVICES");
        if (vcapServices == null || vcapServices.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode root = new ObjectMapper().readTree(vcapServices);
            Iterator<Map.Entry<String, JsonNode>> fields = root.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String label = entry.getKey();
                JsonNode instances = entry.getValue();
                boolean looksLikeGenAi = label.toLowerCase().contains("genai")
                        || label.toLowerCase().contains("gen-ai")
                        || tagsContainGenAi(instances);
                if (!looksLikeGenAi || !instances.isArray() || instances.isEmpty()) {
                    continue;
                }
                JsonNode credentials = instances.get(0).path("credentials");
                if (credentials.isMissingNode()) {
                    continue;
                }
                log.info("Found GenAI service binding under label '{}'", label);
                return Optional.of(extractCredentials(credentials));
            }
        } catch (Exception e) {
            log.warn("Failed to parse VCAP_SERVICES, falling back to local config", e);
        }
        return Optional.empty();
    }

    private boolean tagsContainGenAi(JsonNode instances) {
        for (JsonNode instance : instances) {
            for (JsonNode tag : instance.path("tags")) {
                if (tag.asText("").toLowerCase().contains("genai")) {
                    return true;
                }
            }
        }
        return false;
    }

    private GenAiCredentials extractCredentials(JsonNode credentials) {
        String baseUrl = normalizeBaseUrl(firstNonBlank(
                credentials.path("api_base").asText(null),
                credentials.path("url").asText(null),
                credentials.path("baseUrl").asText(null),
                credentials.path("endpoint").path("api_base").asText(null),
                credentials.path("endpoint").path("url").asText(null)
        ));
        String apiKey = firstNonBlank(
                credentials.path("api_key").asText(null),
                credentials.path("apiKey").asText(null),
                credentials.path("token").asText(null)
        );
        String model = firstNonBlank(
                credentials.path("model_name").asText(null),
                credentials.path("model").asText(null),
                firstArrayValue(credentials.path("models"))
        );
        if (baseUrl == null || apiKey == null) {
            throw new IllegalStateException(
                    "GenAI service binding found but credentials are missing api_base/api_key. " +
                    "Run 'cf env <app>' to inspect the actual credential keys and adjust GenAiConfig.extractCredentials accordingly.");
        }
        return new GenAiCredentials(baseUrl, apiKey, model != null ? model : localModel);
    }

    /**
     * Spring AI's OpenAiApi appends "/v1/chat/completions" itself, but many OpenAI-compatible
     * services (including OpenAI's own api_base) return a base URL that already ends in "/v1" —
     * strip it here so the request path doesn't end up doubled.
     */
    private String normalizeBaseUrl(String baseUrl) {
        if (baseUrl == null) {
            return null;
        }
        String trimmed = baseUrl.replaceAll("/+$", "");
        if (trimmed.endsWith("/v1")) {
            trimmed = trimmed.substring(0, trimmed.length() - "/v1".length());
        }
        return trimmed;
    }

    private String firstArrayValue(JsonNode arrayNode) {
        if (arrayNode.isArray() && !arrayNode.isEmpty()) {
            return arrayNode.get(0).asText(null);
        }
        return null;
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    private GenAiCredentials resolveFromLocalProperties() {
        if (localApiBase.isBlank() || localApiKey.isBlank()) {
            throw new IllegalStateException(
                    "No GenAI service bound (VCAP_SERVICES not found) and no local genai.api-base/genai.api-key set. " +
                    "For local dev, export GENAI_API_BASE/GENAI_API_KEY; on Cloud Foundry, run 'cf bind-service' and restage.");
        }
        return new GenAiCredentials(normalizeBaseUrl(localApiBase), localApiKey, localModel);
    }

    private record GenAiCredentials(String baseUrl, String apiKey, String model) {}
}
