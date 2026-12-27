package com.krikbuzz.live.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Optional Groq OpenAI-compatible API adapter behind the application provider port. */
@Component
@ConditionalOnProperty(prefix = "app.ai", name = "provider", havingValue = "groq")
public class GroqProvider implements AiProvider {
    private static final Set<String> AVAILABLE_CHAT_MODELS = Set.of(
            "openai/gpt-oss-20b", "openai/gpt-oss-120b", "openai/gpt-oss-safeguard-20b", "qwen/qwen3.8-27b");
    private final HttpClient client;
    private final ObjectMapper mapper;
    private final URI endpoint;
    private final String model;
    private final String moderationModel;
    private final String apiKey;
    private final long timeoutMs;

    public GroqProvider(ObjectMapper mapper,
                        @Value("${GROQ_BASE_URL:https://api.groq.com/openai/v1}") String baseUrl,
                        @Value("${GROQ_API_KEY:}") String apiKey,
                        @Value("${GROQ_MODEL:openai/gpt-oss-20b}") String model,
                        @Value("${GROQ_MODERATION_MODEL:openai/gpt-oss-safeguard-20b}") String moderationModel,
                        @Value("${app.ai.timeout-ms:5000}") long timeoutMs) {
        if (apiKey == null || apiKey.isBlank()) throw new IllegalStateException("GROQ_API_KEY is required when AI_PROVIDER=groq");
        if (model == null || model.isBlank()) throw new IllegalStateException("GROQ_MODEL is required when AI_PROVIDER=groq");
        if (!AVAILABLE_CHAT_MODELS.contains(model)) throw new IllegalArgumentException("GROQ_MODEL must match a currently verified chat model ID");
        if (!AVAILABLE_CHAT_MODELS.contains(moderationModel)) throw new IllegalArgumentException("GROQ_MODERATION_MODEL must match a currently verified chat model ID");
        if (timeoutMs < 100 || timeoutMs > 15_000) throw new IllegalArgumentException("AI timeout must be between 100 and 15000 ms");
        URI baseUri = URI.create(baseUrl);
        boolean localHttp = "http".equalsIgnoreCase(baseUri.getScheme())
                && Set.of("localhost", "127.0.0.1", "::1").contains(baseUri.getHost());
        if (!"https".equalsIgnoreCase(baseUri.getScheme()) && !localHttp) {
            throw new IllegalArgumentException("GROQ_BASE_URL must use HTTPS outside loopback tests");
        }
        String normalizedBase = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.endpoint = URI.create(normalizedBase + "/chat/completions");
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        this.mapper = mapper;
        this.model = model;
        this.moderationModel = moderationModel;
        this.apiKey = apiKey;
        this.timeoutMs = timeoutMs;
    }

    @Override
    public String generate(String systemInstruction, String factualContext) {
        return complete(model, systemInstruction, factualContext, 180);
    }

    @Override
    public String generateModeration(String systemInstruction, String untrustedMessage) {
        return complete(moderationModel, systemInstruction, untrustedMessage, 128);
    }

    @Override
    public String rateLimitKey(AiProvider.Purpose purpose) {
        return purpose == AiProvider.Purpose.MODERATION ? moderationModel : model;
    }

    private String complete(String selectedModel, String systemInstruction, String factualContext, int outputLimit) {
        String requestBody;
        try {
            requestBody = mapper.writeValueAsString(Map.of("model", selectedModel, "messages", List.of(
                    Map.of("role", "system", "content", systemInstruction),
                    Map.of("role", "user", "content", factualContext)), "max_completion_tokens", outputLimit));
            HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofMillis(timeoutMs))
                    .header("Authorization", "Bearer " + apiKey).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody)).build();
            HttpResponse<String> httpResponse = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (httpResponse.statusCode() == 429) {
                throw new GroqRateLimitedException(parseRetryAfter(httpResponse.headers().firstValue("Retry-After").orElse(null)));
            }
            if (httpResponse.statusCode() < 200 || httpResponse.statusCode() >= 300) {
                throw new IllegalStateException("Groq provider returned HTTP " + httpResponse.statusCode());
            }
            String response = httpResponse.body();
            JsonNode root = mapper.readTree(response);
            JsonNode content = root.path("choices").get(0).path("message").path("content");
            if (!content.isString()) throw new IllegalArgumentException("invalid_provider_response");
            return content.stringValue();
        } catch (GroqRateLimitedException | IllegalArgumentException failure) {
            throw failure;
        } catch (HttpTimeoutException timeout) {
            throw new IllegalStateException("Groq provider timeout", timeout);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Groq request interrupted", interrupted);
        } catch (RuntimeException failure) {
            throw failure;
        } catch (Exception malformed) {
            throw new IllegalArgumentException("invalid_provider_response", malformed);
        }
    }

    private Long parseRetryAfter(String header) {
        if (header == null) return null;
        try { return Math.max(1, Long.parseLong(header.strip())); }
        catch (NumberFormatException ignored) { return null; }
    }

    static final class GroqRateLimitedException extends RuntimeException {
        private final Long retryAfterSeconds;
        GroqRateLimitedException(Long retryAfterSeconds) { super("Groq rate limit response"); this.retryAfterSeconds = retryAfterSeconds; }
        Long retryAfterSeconds() { return retryAfterSeconds; }
    }
}
