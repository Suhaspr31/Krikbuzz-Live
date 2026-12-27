package com.krikbuzz.live.chat;

import com.krikbuzz.live.ai.AiProvider;
import com.krikbuzz.live.domain.AppUser;
import com.krikbuzz.live.domain.CricketMatch;
import com.krikbuzz.live.domain.MatchCycle;
import com.krikbuzz.live.domain.Team;
import com.krikbuzz.live.domain.UserRole;
import com.krikbuzz.live.persistence.AppUserRepository;
import com.krikbuzz.live.persistence.CricketMatchRepository;
import com.krikbuzz.live.persistence.MatchCycleRepository;
import com.krikbuzz.live.persistence.TeamRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"demo.simulator.enabled=false", "app.realtime.dispatcher.enabled=false",
                "app.chat.ai-moderation-enabled=true", "app.ai.timeout-ms=100", "app.ai.max-calls-per-hour=1000"})
@org.springframework.context.annotation.Import(ChatAiModerationIntegrationTest.MockProviderConfiguration.class)
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ChatAiModerationIntegrationTest {
    private static final String TEST_SECRET = com.krikbuzz.live.support.TestJwtSecret.base64();
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("krikbuzz_chat_ai_test").withUsername("test").withPassword("test");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("security.jwt.secret-base64", () -> TEST_SECRET);
    }

    @Autowired MockMvc mvc;
    @Autowired JwtEncoder jwtEncoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transactions;
    @Autowired TeamRepository teams;
    @Autowired CricketMatchRepository matches;
    @Autowired MatchCycleRepository cycles;
    @Autowired AppUserRepository users;
    @Autowired TestAiProvider provider;

    @BeforeEach void resetProvider() { provider.reset(); }

    @Test @Order(1) void modelAllowPersistsMessage() throws Exception {
        Fixture fixture = fixture();
        postChat(fixture, "great innings").andExpect(status().isCreated());
        assertThat(provider.calls()).isEqualTo(1);
        assertThat(countMessages(fixture.matchId())).isEqualTo(1);
    }

    @Test @Order(2) void modelRejectReturns422WithoutPersistence() throws Exception {
        Fixture fixture = fixture();
        provider.setResponse("{\"violation\":1,\"category\":\"targeted harassment\",\"rationale\":\"direct personal abuse\"}");
        postChat(fixture, "targeted abusive message").andExpect(status().isUnprocessableEntity());
        assertThat(countMessages(fixture.matchId())).isZero();
    }

    @Test @Order(4) void provider429FailsClosedAndDoesNotRetryImmediately() throws Exception {
        Fixture fixture = fixture();
        provider.setFailure("HTTP 429 quota exceeded");
        postChat(fixture, "good cricket").andExpect(status().isServiceUnavailable());
        assertThat(provider.calls()).isEqualTo(1);
        assertThat(countMessages(fixture.matchId())).isZero();
    }

    @Test @Order(6) void providerTimeoutFailsClosed() throws Exception {
        Fixture fixture = fixture();
        provider.setDelayMillis(500);
        postChat(fixture, "good cricket").andExpect(status().isServiceUnavailable());
        assertThat(countMessages(fixture.matchId())).isZero();
    }

    @Test @Order(7) void malformedModelDecisionFailsClosed() throws Exception {
        Fixture fixture = fixture();
        provider.setResponse("ALLOW because it seems fine");
        postChat(fixture, "good cricket").andExpect(status().isServiceUnavailable());
        assertThat(countMessages(fixture.matchId())).isZero();
    }

    @Test @Order(3) void consecutiveExplicitSafeDecisionsPersistExactlyOnceEach() throws Exception {
        Fixture fixture = fixture();
        postChat(fixture, "What a cover drive").andExpect(status().isCreated());
        postChat(fixture, "The bowler should try yorkers").andExpect(status().isCreated());
        postChat(fixture, "Good partnership so far").andExpect(status().isCreated());
        assertThat(provider.calls()).isEqualTo(3);
        assertThat(countMessages(fixture.matchId())).isEqualTo(3);
    }

    @Test @Order(5) void unsupportedBooleanViolationShapeFailsClosedWithoutPersistence() throws Exception {
        Fixture fixture = fixture();
        provider.setResponse("{\"violation\":false,\"category\":null,\"rationale\":\"safe\"}");
        postChat(fixture, "ordinary cricket chat").andExpect(status().isServiceUnavailable());
        assertThat(countMessages(fixture.matchId())).isZero();
    }

    private org.springframework.test.web.servlet.ResultActions postChat(Fixture fixture, String text) throws Exception {
        return mvc.perform(post("/api/matches/" + fixture.matchId() + "/chat")
                .header("Authorization", bearer(fixture.userId()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + text + "\"}"));
    }

    private Fixture fixture() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return transactions.execute(status -> {
            Team home = teams.saveAndFlush(new Team("AI Home " + suffix, "AH" + suffix));
            Team away = teams.saveAndFlush(new Team("AI Away " + suffix, "AA" + suffix));
            CricketMatch match = matches.saveAndFlush(new CricketMatch("chat-ai-" + suffix, home, away));
            cycles.saveAndFlush(new MatchCycle(match, 1));
            AppUser fan = users.saveAndFlush(new AppUser("chat-ai-" + suffix + "@example.com", "test-hash", "AI Fan", UserRole.FAN));
            return new Fixture(match.getId(), fan.getId());
        });
    }

    private String bearer(UUID userId) {
        Instant now = Instant.now();
        return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().issuer("krikbuzz-live").audience(List.of("krikbuzz-live-client"))
                        .subject(userId.toString()).issuedAt(now).expiresAt(now.plusSeconds(600))
                        .claim("role", "FAN").build())).getTokenValue();
    }

    private int countMessages(String matchId) {
        return jdbc.queryForObject("select count(*) from chat_message where match_id=?", Integer.class, matchId);
    }

    private record Fixture(String matchId, UUID userId) { }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class MockProviderConfiguration {
        @Bean TestAiProvider testAiProvider() { return new TestAiProvider(); }
    }

    static class TestAiProvider implements AiProvider {
        private volatile String response = "{\"violation\":0,\"category\":null,\"rationale\":\"ordinary cricket message\"}";
        private volatile String failure;
        private volatile long delayMillis;
        private final AtomicInteger calls = new AtomicInteger();
        @Override public String generate(String systemInstruction, String factualContext) {
            calls.incrementAndGet();
            if (delayMillis > 0) try { Thread.sleep(delayMillis); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new IllegalStateException("simulated timeout", interrupted); }
            if (failure != null) throw new IllegalStateException(failure);
            return response;
        }
        void reset() { response = "{\"violation\":0,\"category\":null,\"rationale\":\"ordinary cricket message\"}"; failure = null; delayMillis = 0; calls.set(0); }
        void setResponse(String response) { this.response = response; }
        void setFailure(String failure) { this.failure = failure; }
        void setDelayMillis(long delayMillis) { this.delayMillis = delayMillis; }
        int calls() { return calls.get(); }
    }
}
