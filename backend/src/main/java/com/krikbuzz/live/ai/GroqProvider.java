package com.krikbuzz.live.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Optional Groq OpenAI-compatible API adapter behind the application provider port. */
@Component
@ConditionalOnProperty(prefix = "app.ai", name = "provider", havingValue = "groq")
public class GroqProvider implements AiProvider {
    private static final Logger log = LoggerFactory.getLogger(GroqProvider.class);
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
        return complete(model, systemInstruction, factualContext, 384, false);
    }

    @Override
    public String generateModeration(String systemInstruction, String untrustedMessage) {
        return complete(moderationModel, systemInstruction, untrustedMessage, 128, true);
    }

    @Override
    public String rateLimitKey(AiProvider.Purpose purpose) {
        return purpose == AiProvider.Purpose.MODERATION ? moderationModel : model;
    }

    private String complete(String selectedModel, String systemInstruction, String factualContext, int outputLimit,
                            boolean requireJsonObject) {
        String requestBody;
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("model", selectedModel);
            payload.put("messages", List.of(Map.of("role", "system", "content", systemInstruction),
                    Map.of("role", "user", "content", factualContext)));
            payload.put("max_completion_tokens", outputLimit);
            if (requireJsonObject) {
                payload.put("response_format", Map.of("type", "json_object"));
            } else if ("openai/gpt-oss-20b".equals(selectedModel)) {
                payload.put("reasoning_effort", "low");
                payload.put("include_reasoning", false);
            }
            requestBody = mapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofMillis(timeoutMs))
                    .header("Authorization", "Bearer " + apiKey).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody)).build();
            HttpResponse<String> httpResponse = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (httpResponse.statusCode() == 429) {
                Long retryAfter = parseRetryAfter(httpResponse.headers().firstValue("Retry-After").orElse(null));
                Long boundedRetryAfter = retryAfter == null ? null : Math.max(1, Math.min(3600, retryAfter));
                log.warn("ai_provider provider=groq model={} status=429 category=quota retryAfterSeconds={} requestLimitRpd={} requestRemainingRpd={} requestReset={} tokenLimitTpm={} tokenRemainingTpm={} tokenReset={}",
                        selectedModel, boundedRetryAfter,
                        rateHeader(httpResponse, "x-ratelimit-limit-requests"), rateHeader(httpResponse, "x-ratelimit-remaining-requests"),
                        rateHeader(httpResponse, "x-ratelimit-reset-requests"), rateHeader(httpResponse, "x-ratelimit-limit-tokens"),
                        rateHeader(httpResponse, "x-ratelimit-remaining-tokens"), rateHeader(httpResponse, "x-ratelimit-reset-tokens"));
                throw new GroqRateLimitedException(retryAfter);
            }
            if (httpResponse.statusCode() < 200 || httpResponse.statusCode() >= 300) {
                int status = httpResponse.statusCode();
                String category = status == 401 || status == 403 ? "authentication" : "provider_http";
                ProviderErrorMetadata metadata = providerErrorMetadata(httpResponse.body());
                log.warn("ai_provider provider=groq model={} status={} category={} providerType={} providerCode={} providerParam={} requestRemainingRpd={} tokenRemainingTpm={}",
                        selectedModel, status, category, metadata.type(), metadata.code(), metadata.param(),
                        rateHeader(httpResponse, "x-ratelimit-remaining-requests"),
                        rateHeader(httpResponse, "x-ratelimit-remaining-tokens"));
                throw new GroqHttpException(status, metadata.type(), metadata.code(), metadata.param());
            }
            log.debug("ai_provider provider=groq model={} status=success requestLimitRpd={} requestRemainingRpd={} requestReset={} tokenLimitTpm={} tokenRemainingTpm={} tokenReset={}",
                    selectedModel, rateHeader(httpResponse, "x-ratelimit-limit-requests"),
                    rateHeader(httpResponse, "x-ratelimit-remaining-requests"), rateHeader(httpResponse, "x-ratelimit-reset-requests"),
                    rateHeader(httpResponse, "x-ratelimit-limit-tokens"), rateHeader(httpResponse, "x-ratelimit-remaining-tokens"),
                    rateHeader(httpResponse, "x-ratelimit-reset-tokens"));
            return parseCompletionContent(selectedModel, httpResponse.body());
        } catch (GroqRateLimitedException | GroqHttpException | GroqResponseException failure) {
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

    private String parseCompletionContent(String selectedModel, String responseBody) {
        JsonNode root;
        try {
            if (responseBody == null || responseBody.isBlank()) throw invalidResponse(selectedModel, "empty_body", "MISSING", "MISSING", false, 0);
            root = mapper.readTree(responseBody);
        } catch (GroqResponseException failure) {
            throw failure;
        } catch (Exception malformedJson) {
            throw invalidResponse(selectedModel, "outer_json", "INVALID_JSON", "MISSING", false,
                    responseBody == null ? 0 : responseBody.length());
        }
        if (root == null || !root.isObject()) {
            throw invalidResponse(selectedModel, "root", typeOf(root), "MISSING", false, responseBody.length());
        }
        JsonNode choices = root.get("choices");
        if (choices == null || !choices.isArray() || choices.isEmpty()) {
            throw invalidResponse(selectedModel, "choices", typeOf(choices), "MISSING", false, responseBody.length());
        }
        JsonNode choice = choices.get(0);
        if (choice == null || !choice.isObject()) {
            throw invalidResponse(selectedModel, "choice", typeOf(choice), "MISSING", false, responseBody.length());
        }
        JsonNode finishReasonNode = choice.get("finish_reason");
        String finishReason = finishReasonNode != null && finishReasonNode.isString()
                ? finishReasonNode.stringValue() : "unknown";
        if ("length".equals(finishReason)) {
            throw invalidResponse(selectedModel, "truncated", "UNKNOWN", finishReason, false, responseBody.length());
        }
        JsonNode message = choice.get("message");
        if (message == null || !message.isObject()) {
            throw invalidResponse(selectedModel, "message", typeOf(message), finishReason, false, responseBody.length());
        }
        JsonNode content = message.get("content");
        boolean reasoningPresent = message.hasNonNull("reasoning");
        if (content == null) {
            throw invalidResponse(selectedModel, "content_missing", "MISSING", finishReason, reasoningPresent, responseBody.length());
        }
        try {
            String text = content.isString() ? content.stringValue()
                    : content.isObject() ? mapper.writeValueAsString(content) : null;
            if (text == null) {
                throw invalidResponse(selectedModel, "content_type", typeOf(content), finishReason, reasoningPresent, responseBody.length());
            }
            if (text.isBlank()) {
                throw invalidResponse(selectedModel, "content_empty", typeOf(content), finishReason, reasoningPresent, responseBody.length());
            }
            return text;
        } catch (GroqResponseException failure) {
            throw failure;
        } catch (Exception serializationFailure) {
            throw invalidResponse(selectedModel, "content_serialize", typeOf(content), finishReason, reasoningPresent, responseBody.length());
        }
    }

    private GroqResponseException invalidResponse(String modelId, String stage, String contentType,
                                                   String finishReason, boolean reasoningPresent, int bodyLength) {
        String safeFinishReason = finishReason.matches("[A-Za-z_]{1,32}") ? finishReason : "unknown";
        log.warn("ai_provider provider=groq model={} status=success category=invalid_response stage={} contentType={} finishReason={} reasoningPresent={} responseLength={}",
                modelId, stage, contentType, safeFinishReason, reasoningPresent, bodyLength);
        return new GroqResponseException(stage);
    }

    private String typeOf(JsonNode node) {
        return node == null ? "MISSING" : node.getNodeType().name();
    }

    private Long parseRetryAfter(String header) {
        if (header == null) return null;
        try { return Math.max(1, Long.parseLong(header.strip())); }
        catch (NumberFormatException ignored) { return null; }
    }

    private ProviderErrorMetadata providerErrorMetadata(String body) {
        try {
            JsonNode error = mapper.readTree(body).path("error");
            return new ProviderErrorMetadata(safeErrorField(error.get("type")), safeErrorField(error.get("code")),
                    safeErrorField(error.get("param")));
        } catch (Exception ignored) {
            return new ProviderErrorMetadata("unknown", "unknown", "unknown");
        }
    }

    private String safeErrorField(JsonNode value) {
        if (value == null || !value.isString()) return "unknown";
        String text = value.stringValue();
        return text.matches("[A-Za-z0-9_.-]{1,64}") ? text : "unknown";
    }

    private String rateHeader(HttpResponse<?> response, String headerName) {
        String value = response.headers().firstValue(headerName).orElse("unknown");
        if (value.matches("[0-9]{1,10}")) return value;
        if (headerName.contains("reset") && value.matches("[0-9]{1,5}(?:\\.[0-9]{1,3})?(?:ms|s|m|h)(?:[0-9]{1,5}(?:\\.[0-9]{1,3})?(?:ms|s|m|h))*")) return value;
        return "unknown";
    }

    record ProviderErrorMetadata(String type, String code, String param) { }

    static final class GroqHttpException extends RuntimeException {
        private final int status;
        private final String providerType;
        private final String providerCode;
        private final String providerParam;
        GroqHttpException(int status, String providerType, String providerCode, String providerParam) {
            super("Groq provider returned HTTP " + status);
            this.status = status;
            this.providerType = providerType;
            this.providerCode = providerCode;
            this.providerParam = providerParam;
        }
        int status() { return status; }
        String providerType() { return providerType; }
        String providerCode() { return providerCode; }
        String providerParam() { return providerParam; }
    }

    static final class GroqResponseException extends RuntimeException {
        private final String stage;
        GroqResponseException(String stage) { super("Invalid Groq response at " + stage); this.stage = stage; }
        String stage() { return stage; }
    }

    static final class GroqRateLimitedException extends RuntimeException {
        private final Long retryAfterSeconds;
        GroqRateLimitedException(Long retryAfterSeconds) { super("Groq rate limit response"); this.retryAfterSeconds = retryAfterSeconds; }
        Long retryAfterSeconds() { return retryAfterSeconds; }
    }
}
