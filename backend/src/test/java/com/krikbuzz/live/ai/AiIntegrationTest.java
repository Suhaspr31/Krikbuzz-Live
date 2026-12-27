package com.krikbuzz.live.ai;

import com.krikbuzz.live.domain.*;
import com.krikbuzz.live.match.DeliveryPersistenceService;
import com.krikbuzz.live.persistence.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.ai.provider=none", "spring.ai.model.chat=none", "app.ai.commentary-enabled=true",
                "demo.simulator.enabled=false", "app.realtime.dispatcher.enabled=false"})
@AutoConfigureMockMvc
class AiIntegrationTest {
    private static final String TEST_SECRET = com.krikbuzz.live.support.TestJwtSecret.base64();
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("krikbuzz_ai_test").withUsername("test").withPassword("test");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("security.jwt.secret-base64", () -> TEST_SECRET);
    }
    @Autowired MockMvc mvc;
    @Autowired JwtEncoder jwtEncoder;
    @Autowired TransactionTemplate transactions;
    @Autowired TeamRepository teams;
    @Autowired CricketMatchRepository matches;
    @Autowired MatchCycleRepository cycles;
    @Autowired InningsStateRepository innings;
    @Autowired AppUserRepository users;
    @Autowired DeliveryPersistenceService persistence;
    @Autowired AiCommentaryStore commentary;
    @Autowired AiCommentaryCoordinator coordinator;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationContext context;
    @Autowired MatchContextBuilder contexts;

    @Test void recurringRecoverySchedulerIsDisabledForTestcontainerContext() {
        assertThat(context.getBeansOfType(AiCommentaryRecoveryScheduler.class)).isEmpty();
    }

    @Test void committedDeliveryGetsOneDeterministicPersistedFallbackAndAskUsesDatabaseFacts() throws Exception {
        Fixture fixture = fixture();
        persistFour(fixture);
        await().atMost(8, TimeUnit.SECONDS).untilAsserted(() ->
                assertThat(commentary.page(fixture.match().getId(), null, 10).commentary())
                        .anySatisfy(row -> assertThat(row.status()).isEqualTo("READY")));
        var page = commentary.page(fixture.match().getId(), null, 10);
        CommentaryResponse row = page.commentary().getFirst();
        assertThat(row.source()).isEqualTo("FALLBACK");
        assertThat(row.commentary()).contains("Four!");
        coordinator.committed(new DeliveryCommittedEvent(row.deliveryId()));
        assertThat(jdbc.queryForObject("select count(*) from ai_commentary where delivery_id=?", Integer.class, row.deliveryId())).isEqualTo(1);

        mvc.perform(post("/api/matches/" + fixture.match().getId() + "/ask")
                        .header("Authorization", bearer(fixture.fan().getId())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is the current score?\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("River Club are 4 for 0 after 0.1 overs."))
                .andExpect(jsonPath("$.source").value("DETERMINISTIC")).andExpect(jsonPath("$.snapshotSeq").value(1));
        mvc.perform(post("/api/matches/" + fixture.match().getId() + "/ask")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"What is the score?\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test void askReadsHistoricalOversFromTheCurrentInningsAndDoesNotInventMissingOvers() throws Exception {
        Fixture fixture = fixture("River History Club", "Hill History Club");
        transactions.executeWithoutResult(status -> {
            for (int index = 0; index < 60; index++) {
                int over = index / 6;
                int ball = index % 6 + 1;
                jdbc.update("insert into delivery_record(id,match_id,cycle_id,innings_id,seq,over_number,delivery_in_over," +
                                "batter_runs,total_runs,legal_delivery,wicket) values (?,?,?,?,?,?,?,?,?,true,false)",
                        UUID.randomUUID(), fixture.match().getId(), fixture.cycle().getId(), fixture.innings().getId(),
                        (long) index + 1, over, (short) ball, (short) 1, (short) 1);
            }
            jdbc.update("update innings_state set runs=60,legal_balls=60,status='LIVE' where id=?", fixture.innings().getId());
        });

        assertThat(contexts.snapshot(fixture.match().getId()).recentDeliveries()).hasSize(60);
        mvc.perform(post("/api/matches/" + fixture.match().getId() + "/ask")
                        .header("Authorization", bearer(fixture.fan().getId())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"How many runs were scored in over 5?\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("Over 5 has 6 total team runs recorded."))
                .andExpect(jsonPath("$.source").value("DETERMINISTIC"));
        mvc.perform(post("/api/matches/" + fixture.match().getId() + "/ask")
                        .header("Authorization", bearer(fixture.fan().getId())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What happened in the 10th over?\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("Over 10: 6 runs, 0 wickets, 0 batter boundaries across 6 deliveries (1, 1, 1, 1, 1, 1)."));
        mvc.perform(post("/api/matches/" + fixture.match().getId() + "/ask")
                        .header("Authorization", bearer(fixture.fan().getId())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What was the score after over 10?\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("River History Club were 60 for 0 after over 10."));
        mvc.perform(post("/api/matches/" + fixture.match().getId() + "/ask")
                        .header("Authorization", bearer(fixture.fan().getId())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What happened in the 11th over?\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("No deliveries are recorded for over 11 in the current innings."));
    }

    private Fixture fixture() {
        return fixture("River Club", "Hill Club");
    }

    private Fixture fixture(String homeName, String awayName) {
        String id = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return transactions.execute(status -> {
            Team home = teams.saveAndFlush(new Team(homeName, "RV" + id));
            Team away = teams.saveAndFlush(new Team(awayName, "HL" + id));
            CricketMatch match = matches.saveAndFlush(new CricketMatch("ai-" + id, home, away));
            MatchCycle cycle = cycles.saveAndFlush(new MatchCycle(match, 1));
            InningsState inningsState = innings.saveAndFlush(new InningsState(cycle, (short) 1, home, away));
            AppUser fan = users.saveAndFlush(new AppUser("ai-" + id + "@example.com", "test-hash", "AI Test Fan", UserRole.FAN));
            return new Fixture(match, cycle, inningsState, fan);
        });
    }

    private void persistFour(Fixture fixture) {
        persistence.persist(fixture.match().getId(), "ball",
                seq -> new DeliveryRecord(fixture.match(), fixture.cycle(), fixture.innings(), seq, 0, (short) 1,
                        (short) 4, (short) 0, (short) 0, (short) 0, (short) 0, (short) 0,
                        (short) 4, true, false, null, null),
                delivery -> Map.of("type", "ball", "seq", delivery.sequence()));
    }
    private String bearer(UUID userId) {
        Instant now = Instant.now();
        return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().issuer("krikbuzz-live").audience(List.of("krikbuzz-live-client"))
                        .subject(userId.toString()).issuedAt(now).expiresAt(now.plusSeconds(600)).claim("role", "FAN").build())).getTokenValue();
    }
    private record Fixture(CricketMatch match, MatchCycle cycle, InningsState innings, AppUser fan) { }
}
