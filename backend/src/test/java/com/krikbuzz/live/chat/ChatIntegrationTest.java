package com.krikbuzz.live.chat;

import com.krikbuzz.live.domain.*;
import com.krikbuzz.live.persistence.*;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"demo.simulator.enabled=false", "app.realtime.dispatcher.enabled=false", "app.chat.blocked-terms=matchfixing"})
@AutoConfigureMockMvc
class ChatIntegrationTest {
    private static final String TEST_SECRET = com.krikbuzz.live.support.TestJwtSecret.base64();
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("krikbuzz_chat_test").withUsername("test").withPassword("test");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("security.jwt.secret-base64", () -> TEST_SECRET);
    }

    @Value("${local.server.port}") int port;
    @Autowired MockMvc mvc;
    @Autowired JwtEncoder jwtEncoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transactions;
    @Autowired TeamRepository teams;
    @Autowired CricketMatchRepository matches;
    @Autowired MatchCycleRepository cycles;
    @Autowired AppUserRepository users;
    @Autowired ChatMessageRepository messages;
    @Autowired ChatService chat;
    @Autowired ChatSessionRegistry sessions;
    @Autowired ObjectMapper mapper;

    @Test void fanSendsNormalizedTextAndServerUsesJwtIdentity() throws Exception {
        Fixture f = fixture();
        String body = "{\"text\":\"  great\\ninnings 🙂  \",\"userId\":\"" + f.other() + "\",\"sender\":\"Admin\"}";
        String response = mvc.perform(post(path(f, "")).header("Authorization", bearer(f.fan()))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.type").value("chat"))
                .andExpect(jsonPath("$.matchId").value(f.match().getId())).andExpect(jsonPath("$.chatSeq").value(1))
                .andExpect(jsonPath("$.sender").value("Fan One")).andExpect(jsonPath("$.text").value("great innings 🙂"))
                .andExpect(jsonPath("$.userId").doesNotExist()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(com.jayway.jsonpath.JsonPath.read(response, "$.id"));
        ChatMessage stored = messages.findById(id).orElseThrow();
        assertThat(jdbc.queryForObject("select user_id from chat_message where id=?", UUID.class, id)).isEqualTo(f.fan());
        assertThat(stored.getText()).isEqualTo("great innings 🙂");
        assertThat(stored.getModerationStatus()).isEqualTo(ModerationStatus.APPROVED);
        assertThat(stored.getChatSeq()).isEqualTo(1);
    }

    @Test void anonymousCannotPostAdminCanPostAndUnknownMatchReturnsNotFound() throws Exception {
        Fixture f = fixture();
        mvc.perform(post(path(f, "")).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"hello\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/matches/missing/chat").header("Authorization", bearer(f.fan()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"hello\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post(path(f, "")).header("Authorization", bearer(f.admin()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"Admin update\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.sender").value("Match Admin"));
    }

    @Test void emptyOversizedAndMalformedMessagesAreRejectedAsBadRequest() throws Exception {
        Fixture f = fixture();
        for (String content : List.of("{\"text\":\"  \\n \\t \"}", "{\"text\":\"" + "x".repeat(501) + "\"}", "{\"text\":null}")) {
            mvc.perform(post(path(f, "")).header("Authorization", bearer(f.fan()))
                            .contentType(MediaType.APPLICATION_JSON).content(content))
                    .andExpect(status().isBadRequest());
        }
        assertThat(jdbc.queryForObject("select count(*) from chat_message where match_id=?", Integer.class, f.match().getId())).isZero();
    }

    @Test void deterministicModerationAllowsCricketChatAndRejectsBlockedRepeatedAndLinkSpam() throws Exception {
        Fixture f = fixture();
        Collector collector = connect(f.match().getId(), 0);
        mvc.perform(post(path(f, "")).header("Authorization", bearer(f.fan())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"matchfixing is not welcome\"}"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post(path(f, "")).header("Authorization", bearer(f.fan())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"https://one.example https://two.example https://three.example\"}"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post(path(f, "")).header("Authorization", bearer(f.fan())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"great innings\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post(path(f, "")).header("Authorization", bearer(f.fan())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"great innings\"}"))
                .andExpect(status().isUnprocessableEntity());
        assertThat(collector.next().text()).isEqualTo("great innings");
        assertThat(collector.poll(250)).isNull();
        collector.close();
        assertThat(jdbc.queryForObject("select count(*) from chat_message where match_id=?", Integer.class, f.match().getId())).isEqualTo(1);
    }

    @Test void rateLimitReturns429AndRetryAfterAfterFiveAttemptsInTenSeconds() throws Exception {
        Fixture f = fixture();
        for (int i = 0; i < 5; i++) {
            mvc.perform(post(path(f, "")).header("Authorization", bearer(f.fan())).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"text\":\"message " + i + "\"}"))
                    .andExpect(status().isCreated());
        }
        mvc.perform(post(path(f, "")).header("Authorization", bearer(f.fan())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"sixth message\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
    }

    @Test void historyUsesExclusiveCursorAndDoesNotLeakAcrossMatches() throws Exception {
        Fixture f = fixture();
        for (int i = 1; i <= 4; i++) {
            mvc.perform(post(path(f, "")).header("Authorization", bearer(f.fan())).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"text\":\"message " + i + "\"}"))
                    .andExpect(status().isCreated());
        }
        var first = mvc.perform(get(path(f, "")).param("limit", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2)).andReturn().getResponse().getContentAsString();
        long cursor = ((Number) com.jayway.jsonpath.JsonPath.read(first, "$.nextCursor")).longValue();
        assertThat(sequenceValues(first)).containsExactly(4L, 3L);
        var second = mvc.perform(get(path(f, "")).param("limit", "2").param("before", Long.toString(cursor)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(com.jayway.jsonpath.JsonPath.<Object>read(second, "$.nextCursor")).isNull();
        assertThat(sequenceValues(second)).containsExactly(2L, 1L);
        Fixture otherMatch = fixture();
        mvc.perform(get(path(otherMatch, "")).param("limit", "10")).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(0));
        mvc.perform(get(path(f, "")).param("limit", "101")).andExpect(status().isBadRequest());
    }

    @Test void committedMessagesReachMultipleClientsAndReconnectReplaysMissedChat() throws Exception {
        Fixture f = fixture();
        Collector one = connect(f.match().getId(), 0);
        Collector two = connect(f.match().getId(), 0);
        var first = mvc.perform(post(path(f, "")).header("Authorization", bearer(f.fan())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"first message\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long seq1 = ((Number) com.jayway.jsonpath.JsonPath.read(first, "$.chatSeq")).longValue();
        assertThat(one.next().chatSeq()).isEqualTo(seq1);
        assertThat(two.next().chatSeq()).isEqualTo(seq1);
        one.close(); two.close();
        var second = mvc.perform(post(path(f, "")).header("Authorization", bearer(f.other())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"missed while disconnected\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long seq2 = ((Number) com.jayway.jsonpath.JsonPath.read(second, "$.chatSeq")).longValue();
        Collector reconnected = connect(f.match().getId(), seq1);
        assertThat(reconnected.next().chatSeq()).isEqualTo(seq2);
        assertThat(reconnected.poll(250)).isNull();
        reconnected.close();
    }

    @Test void rollbackDoesNotPersistOrPublishAndPublicationCursorAdvancesAfterCommit() throws Exception {
        Fixture f = fixture();
        Collector observer = connect(f.match().getId(), 0);
        ChatMessageDto[] rolledBack = new ChatMessageDto[1];
        transactions.executeWithoutResult(status -> {
            rolledBack[0] = chat.send(f.match().getId(), f.fan(), new ChatRequest("rolled back"));
            status.setRollbackOnly();
        });
        assertThat(messages.findById(rolledBack[0].id())).isEmpty();
        assertThat(observer.poll(250)).isNull();
        mvc.perform(post(path(f, "")).header("Authorization", bearer(f.fan())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"committed\"}"))
                .andExpect(status().isCreated());
        assertThat(observer.next().chatSeq()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select last_published_seq from chat_match_cursor where match_id=?", Long.class, f.match().getId())).isEqualTo(1);
        observer.close();
    }

    @Test void concurrentSendersGetContiguousMatchScopedChatSequences() throws Exception {
        Fixture f = fixture();
        UUID third = user(UserRole.FAN);
        UUID fourth = user(UserRole.FAN);
        List<UUID> senders = List.of(f.fan(), f.other(), third, fourth);
        CyclicBarrier start = new CyclicBarrier(senders.size());
        var pool = Executors.newFixedThreadPool(senders.size());
        try {
            var futures = senders.stream().map(sender -> pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return chat.send(f.match().getId(), sender, new ChatRequest("hello " + sender));
            })).toList();
            for (var future : futures) future.get(10, TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        assertThat(jdbc.queryForList("select chat_seq from chat_message where match_id=? order by chat_seq", Long.class, f.match().getId()))
                .containsExactly(1L, 2L, 3L, 4L);
    }

    @Test void chatHandshakeValidatesCursorAndOriginAndUsesIndependentCursor() throws Exception {
        Fixture f = fixture();
        assertThatThrownBy(() -> connectRaw(f.match().getId(), "-1")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> connectRaw(f.match().getId(), "0&token=secret")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> connectRaw("missing", null)).isInstanceOf(Exception.class);
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin("https://not-allowed.example");
        assertThatThrownBy(() -> new StandardWebSocketClient().execute(new Collector(mapper), headers,
                URI.create("ws://localhost:" + port + "/ws/chat?matchId=" + f.match().getId())).get(5, TimeUnit.SECONDS))
                .isInstanceOf(Exception.class);
    }

    private Fixture fixture() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return transactions.execute(status -> {
            Team home = teams.saveAndFlush(new Team("Chat Home " + suffix, "CH" + suffix));
            Team away = teams.saveAndFlush(new Team("Chat Away " + suffix, "CA" + suffix));
            CricketMatch match = matches.saveAndFlush(new CricketMatch("chat-" + suffix, home, away));
            MatchCycle cycle = cycles.saveAndFlush(new MatchCycle(match, 1));
            AppUser fan = users.saveAndFlush(new AppUser("chat-a-" + suffix + "@example.com", "test-hash", "Fan One", UserRole.FAN));
            AppUser other = users.saveAndFlush(new AppUser("chat-b-" + suffix + "@example.com", "test-hash", "Fan Two", UserRole.FAN));
            AppUser admin = users.saveAndFlush(new AppUser("chat-admin-" + suffix + "@example.com", "test-hash", "Match Admin", UserRole.ADMIN));
            return new Fixture(match, fan.getId(), other.getId(), admin.getId());
        });
    }

    private UUID user(UserRole role) {
        return users.saveAndFlush(new AppUser("chat-" + UUID.randomUUID() + "@example.com", "test-hash", "Concurrent Fan", role)).getId();
    }

    private String bearer(UUID userId) {
        Instant now = Instant.now();
        return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().issuer("krikbuzz-live").audience(List.of("krikbuzz-live-client"))
                        .subject(userId.toString()).issuedAt(now).expiresAt(now.plusSeconds(600)).claim("role", "FAN").build())).getTokenValue();
    }

    private String path(Fixture f, String suffix) { return "/api/matches/" + f.match().getId() + "/chat" + suffix; }
    private static List<Long> sequenceValues(String json) {
        List<Number> values = com.jayway.jsonpath.JsonPath.read(json, "$.messages[*].chatSeq");
        return values.stream().map(Number::longValue).toList();
    }

    private Collector connect(String matchId, long since) throws Exception { return connectRaw(matchId, Long.toString(since)); }
    private Collector connectRaw(String matchId, String since) throws Exception {
        Collector collector = new Collector(mapper);
        String cursor = since == null ? "" : "&since=" + since;
        collector.session = new StandardWebSocketClient().execute(collector, new WebSocketHttpHeaders(),
                URI.create("ws://localhost:" + port + "/ws/chat?matchId=" + matchId + cursor)).get(5, TimeUnit.SECONDS);
        return collector;
    }

    private record Fixture(CricketMatch match, UUID fan, UUID other, UUID admin) { }
    private static final class Collector extends TextWebSocketHandler {
        private final ObjectMapper mapper;
        private final BlockingQueue<ChatMessageDto> events = new LinkedBlockingQueue<>();
        private WebSocketSession session;
        private Collector(ObjectMapper mapper) { this.mapper = mapper; }
        @Override protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
            events.add(mapper.readValue(message.getPayload(), ChatMessageDto.class));
        }
        private ChatMessageDto next() throws InterruptedException { return events.poll(5, TimeUnit.SECONDS); }
        private ChatMessageDto poll(long millis) throws InterruptedException { return events.poll(millis, TimeUnit.MILLISECONDS); }
        private void close() throws Exception { if (session != null && session.isOpen()) session.close(CloseStatus.NORMAL); }
    }
}
