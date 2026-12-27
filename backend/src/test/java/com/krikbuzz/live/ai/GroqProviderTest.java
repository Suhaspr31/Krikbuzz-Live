package com.krikbuzz.live.ai;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GroqProviderTest {
    private HttpServer server;
    private String baseUrl;
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicReference<String> requestBody = new AtomicReference<>();

    @BeforeEach void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/openai/v1/chat/completions", exchange -> requests.incrementAndGet());
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/openai/v1";
    }

    @AfterEach void stopServer() { if (server != null) server.stop(0); }

    @Test void parsesSuccessfulGroundedProviderResponse() throws Exception {
        setResponse(200, "{\"choices\":[{\"message\":{\"content\":\"A clean strike.\"}}]}", null, 0);
        assertThat(provider(1000).generate("system", "facts")).isEqualTo("A clean strike.");
        assertThat(requests).hasValue(1);
    }

    @Test void moderationUsesTheVerifiedSafetyModel() throws Exception {
        String policyDecision = "{\"violation\":0,\"category\":null,\"rationale\":\"ordinary cricket discussion\"}";
        setResponse(200, "{\"choices\":[{\"message\":{\"content\":" + new ObjectMapper().writeValueAsString(policyDecision) + "}}]}", null, 0);
        assertThat(provider(1000).generateModeration("classifier", "fan text")).isEqualTo(policyDecision);
        assertThat(requestBody.get()).contains("openai/gpt-oss-safeguard-20b");
        assertThat(requestBody.get()).contains("response_format", "json_object");
        var payload = new ObjectMapper().readTree(requestBody.get());
        assertThat(payload.path("max_completion_tokens").intValue()).isEqualTo(128);
        assertThat(payload.has("reasoning_format")).isFalse();
        assertThat(payload.path("messages").get(0).path("role").stringValue()).isEqualTo("system");
        assertThat(payload.path("messages").get(1).path("role").stringValue()).isEqualTo("user");
    }

    @Test void commentaryUsesLowReasoningAndEnoughCompletionBudget() throws Exception {
        setResponse(200, "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"A crisp drive pierces the field as the batters scamper through.\"}}]}", null, 0);
        assertThat(provider(1000).generate("one short sentence", "committed delivery facts")).contains("crisp drive");
        var payload = new ObjectMapper().readTree(requestBody.get());
        assertThat(payload.path("max_completion_tokens").intValue()).isEqualTo(384);
        assertThat(payload.path("reasoning_effort").stringValue()).isEqualTo("low");
        assertThat(payload.path("include_reasoning").booleanValue()).isFalse();
        assertThat(payload.has("response_format")).isFalse();
    }

    @Test void badRequestMetadataExposesOnlySafeTypeCodeAndParameter() {
        setResponse(400, "{\"error\":{\"message\":\"private response body must not escape\",\"type\":\"invalid_request_error\",\"code\":\"unsupported_value\",\"param\":\"response_format\"}}", null, 0);
        assertThatThrownBy(() -> provider(1000).generateModeration("classifier", "private fan message"))
                .isInstanceOf(GroqProvider.GroqHttpException.class)
                .satisfies(error -> {
                    var failure = (GroqProvider.GroqHttpException) error;
                    assertThat(failure.status()).isEqualTo(400);
                    assertThat(failure.providerType()).isEqualTo("invalid_request_error");
                    assertThat(failure.providerCode()).isEqualTo("unsupported_value");
                    assertThat(failure.providerParam()).isEqualTo("response_format");
                    assertThat(failure.getMessage()).doesNotContain("private");
                });
        assertThat(requests).hasValue(1);
    }

    @Test void acceptsParsedJsonObjectContentWithoutExposingItToLogs() throws Exception {
        setResponse(200, "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":{\"violation\":0,\"category\":null,\"rationale\":\"safe\"}}}]}", null, 0);
        assertThat(provider(1000).generateModeration("classifier", "fan text"))
                .isEqualTo("{\"violation\":0,\"category\":null,\"rationale\":\"safe\"}");
    }

    @Test void exposesRetryAfterFor429WithoutRetryingTheRequest() {
        setResponse(429, "{}", "17", 0);
        AiProviderRunner runner = new AiProviderRunner(1000);
        try {
            assertThatThrownBy(() -> runner.call(provider(1000), "system", "facts"))
                    .isInstanceOf(AiProviderRunner.ProviderFailure.class)
                    .satisfies(error -> {
                        var failure = (AiProviderRunner.ProviderFailure) error;
                        assertThat(failure.code()).isEqualTo("quota");
                        assertThat(failure.retryAfterSeconds()).isEqualTo(17L);
                    });
            assertThat(requests).hasValue(1);
        } finally { runner.stop(); }
    }

    @Test void reportsUnauthorizedProviderCredentialsAsAuthenticationFailure() {
        setResponse(401, "{\"error\":{\"message\":\"sensitive provider detail omitted\"}}", null, 0);
        AiProviderRunner runner = new AiProviderRunner(1000);
        try {
            assertThatThrownBy(() -> runner.call(AiProvider.Purpose.ASK, provider(1000), "system", "facts"))
                    .isInstanceOf(AiProviderRunner.ProviderFailure.class)
                    .satisfies(error -> assertThat(((AiProviderRunner.ProviderFailure) error).code()).isEqualTo("authentication"));
            assertThat(requests).hasValue(1);
        } finally { runner.stop(); }
    }

    @Test void malformedProviderPayloadIsRejected() {
        setResponse(200, "{\"choices\":[]}", null, 0);
        AiProviderRunner runner = new AiProviderRunner(1000);
        try {
            assertThatThrownBy(() -> runner.call(provider(1000), "system", "facts"))
                    .isInstanceOf(AiProviderRunner.ProviderFailure.class)
                    .satisfies(error -> assertThat(((AiProviderRunner.ProviderFailure) error).code()).isEqualTo("invalid_response"));
        } finally { runner.stop(); }
    }

    @Test void missingAndEmptyMessageContentAreRejectedAsInvalidResponse() {
        assertInvalidResponse("{\"choices\":[{\"message\":{}}]}");
        assertInvalidResponse("{\"choices\":[{\"message\":{\"content\":\"  \"}}]}");
    }

    @Test void truncatedReasoningResponseIsRejectedInsteadOfReadingReasoningAsAnswer() {
        setResponse(200, "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"{\\\"violation\\\":0\",\"reasoning\":\"hidden reasoning\"}}]}", null, 0);
        AiProviderRunner runner = new AiProviderRunner(1000);
        try {
            assertThatThrownBy(() -> runner.call(AiProvider.Purpose.MODERATION, provider(1000), "system", "facts"))
                    .isInstanceOf(AiProviderRunner.ProviderFailure.class)
                    .satisfies(error -> assertThat(((AiProviderRunner.ProviderFailure) error).code()).isEqualTo("invalid_response"));
        } finally { runner.stop(); }
    }

    @Test void truncatedCommentaryResponseIsRejectedForDeterministicFallback() {
        setResponse(200, "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"A short but unfinished\"}}]}", null, 0);
        AiProviderRunner runner = new AiProviderRunner(1000);
        try {
            assertThatThrownBy(() -> runner.call(AiProvider.Purpose.COMMENTARY, provider(1000), "system", "facts"))
                    .isInstanceOf(AiProviderRunner.ProviderFailure.class)
                    .satisfies(error -> assertThat(((AiProviderRunner.ProviderFailure) error).code()).isEqualTo("invalid_response"));
        } finally { runner.stop(); }
    }

    @Test void serverFailureIsCategorizedWithoutReturningProviderBody() {
        setResponse(500, "{\"error\":{\"message\":\"private provider detail\"}}", null, 0);
        AiProviderRunner runner = new AiProviderRunner(1000);
        try {
            assertThatThrownBy(() -> runner.call(AiProvider.Purpose.ASK, provider(1000), "system", "facts"))
                    .isInstanceOf(AiProviderRunner.ProviderFailure.class)
                    .satisfies(error -> assertThat(((AiProviderRunner.ProviderFailure) error).code()).isEqualTo("provider_unavailable"));
            assertThat(requests).hasValue(1);
        } finally { runner.stop(); }
    }

    @Test void requestTimeoutIsBounded() {
        setResponse(200, "{\"choices\":[{\"message\":{\"content\":\"late\"}}]}", null, 500);
        AiProviderRunner runner = new AiProviderRunner(100);
        try {
            assertThatThrownBy(() -> runner.call(provider(100), "system", "facts"))
                    .isInstanceOf(AiProviderRunner.ProviderFailure.class)
                    .satisfies(error -> assertThat(((AiProviderRunner.ProviderFailure) error).code()).isEqualTo("timeout"));
        } finally { runner.stop(); }
    }

    @Test void rejectsModelIdsOutsideTheCurrentOrganizationVerifiedChatSet() {
        assertThatThrownBy(() -> new GroqProvider(new ObjectMapper(), baseUrl, "test-key", "unlisted-model",
                "openai/gpt-oss-safeguard-20b", 1000))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("GROQ_MODEL must match a currently verified chat model ID");
    }

    @Test void selectedGroqProviderRequiresServerSideCredential() {
        assertThatThrownBy(() -> new GroqProvider(new ObjectMapper(), baseUrl, "", "openai/gpt-oss-20b",
                "openai/gpt-oss-safeguard-20b", 1000))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("GROQ_API_KEY is required when AI_PROVIDER=groq");
    }

    private GroqProvider provider(long timeoutMs) {
        return new GroqProvider(new ObjectMapper(), baseUrl, "test-key", "openai/gpt-oss-20b",
                "openai/gpt-oss-safeguard-20b", timeoutMs);
    }

    private void setResponse(int status, String body, String retryAfter, long delayMs) {
        server.removeContext("/openai/v1/chat/completions");
        server.createContext("/openai/v1/chat/completions", exchange -> {
            requests.incrementAndGet();
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (retryAfter != null) exchange.getResponseHeaders().add("Retry-After", retryAfter);
            if (delayMs > 0) try { Thread.sleep(delayMs); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            respond(exchange, status, body);
        });
    }

    private void assertInvalidResponse(String body) {
        setResponse(200, body, null, 0);
        AiProviderRunner runner = new AiProviderRunner(1000);
        try {
            assertThatThrownBy(() -> runner.call(AiProvider.Purpose.MODERATION, provider(1000), "system", "facts"))
                    .isInstanceOf(AiProviderRunner.ProviderFailure.class)
                    .satisfies(error -> assertThat(((AiProviderRunner.ProviderFailure) error).code()).isEqualTo("invalid_response"));
        } finally { runner.stop(); }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) { output.write(bytes); }
    }
}
