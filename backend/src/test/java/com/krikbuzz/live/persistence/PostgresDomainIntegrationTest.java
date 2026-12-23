package com.krikbuzz.live.persistence;

import com.krikbuzz.live.domain.*;
import com.krikbuzz.live.match.DeliveryPersistenceService;
import com.krikbuzz.live.match.MatchSequenceAllocator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class PostgresDomainIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("krikbuzz_test").withUsername("test").withPassword("test");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("security.jwt.secret-base64", com.krikbuzz.live.support.TestJwtSecret::base64);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transactions;
    @Autowired AppUserRepository users;
    @Autowired TeamRepository teams;
    @Autowired CricketMatchRepository matches;
    @Autowired MatchCycleRepository cycles;
    @Autowired InningsStateRepository innings;
    @Autowired DeliveryRecordRepository deliveries;
    @Autowired MatchEventOutboxRepository outbox;
    @Autowired PredictionRepository predictions;
    @Autowired MatchSequenceAllocator sequenceAllocator;
    @Autowired DeliveryPersistenceService deliveryPersistence;

    @Test
    void flywayMigratesAndHibernateValidatesSchema() {
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where success", Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from information_schema.tables where table_schema='public' and table_name='delivery_record'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from information_schema.columns where table_schema='public' and table_name='prediction' and column_name='state'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from information_schema.columns where table_schema='public' and table_name='chat_message' and column_name='chat_seq'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from information_schema.tables where table_schema='public' and table_name='chat_match_cursor'", Integer.class)).isEqualTo(1);
    }

    @Test
    void normalizedDuplicateEmailIsRejected() {
        assertThrows(DataIntegrityViolationException.class, () -> transactions.executeWithoutResult(status -> {
            users.saveAndFlush(new AppUser("Fan@Example.com", "hash", "Fan", UserRole.FAN));
            users.saveAndFlush(new AppUser("fan@example.com", "hash", "Second Fan", UserRole.FAN));
        }));
    }

    @Test
    void duplicatePredictionForSameCycleInningsAndOverIsRejected() {
        Fixture f = fixture();
        assertThrows(DataIntegrityViolationException.class, () -> transactions.executeWithoutResult(status -> {
            predictions.saveAndFlush(new Prediction(f.user, f.match, f.cycle, f.innings, 0, PredictionBucket.RUNS_0_5));
            predictions.saveAndFlush(new Prediction(f.user, f.match, f.cycle, f.innings, 0, PredictionBucket.RUNS_6_10));
        }));
    }

    @Test
    void concurrentSequenceAllocationIsUniqueAndContiguous() throws Exception {
        Fixture f = fixture();
        var pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Long>> calls = IntStream.range(0, 32).<Callable<Long>>mapToObj(i -> () -> sequenceAllocator.allocateNext(f.match.getId())).toList();
            var futures = pool.invokeAll(calls);
            List<Long> values = futures.stream().map(future -> {
                try { return future.get(); } catch (Exception e) { throw new RuntimeException(e); }
            }).sorted().toList();
            assertThat(new HashSet<>(values)).hasSize(32);
            assertThat(values).containsExactlyElementsOf(IntStream.rangeClosed(1, 32).mapToObj(i -> (long) i).toList());
        } finally { pool.shutdownNow(); }
    }

    @Test
    void deliveryAndOutboxRollbackTogetherAndSuccessfulWriteUpdatesInnings() {
        Fixture f = fixture();
        assertThrows(DataIntegrityViolationException.class, () -> deliveryPersistence.persist(f.match.getId(), "x".repeat(41),
                seq -> new DeliveryRecord(f.match, f.cycle, f.innings, seq, 0, (short) 1,
                        (short) 1, (short) 0, (short) 0, (short) 0, (short) 0, (short) 0,
                        (short) 1, true, false, null, null), delivery -> java.util.Map.of("seq", delivery.sequence())));
        assertThat(deliveries.countByMatchId(f.match.getId())).isZero();
        assertThat(outbox.countByMatchId(f.match.getId())).isZero();
        assertThat(matches.findById(f.match.getId()).orElseThrow().getLastSeq()).isZero();

        long seq = deliveryPersistence.persist(f.match.getId(), "ball",
                allocated -> new DeliveryRecord(f.match, f.cycle, f.innings, allocated, 0, (short) 1,
                        (short) 4, (short) 0, (short) 0, (short) 0, (short) 0, (short) 0,
                        (short) 4, true, false, null, null), delivery -> java.util.Map.of("type", "ball", "seq", delivery.sequence()));
        assertThat(seq).isEqualTo(1);
        assertThat(deliveries.countByMatchId(f.match.getId())).isEqualTo(1);
        assertThat(outbox.countByMatchId(f.match.getId())).isEqualTo(1);
        assertThat(innings.findById(f.innings.getId()).orElseThrow().getRuns()).isEqualTo(4);
    }

    @Test
    void cyclesDoNotResetMatchSequence() {
        Fixture f = fixture();
        assertThat(sequenceAllocator.allocateNext(f.match.getId())).isEqualTo(1);
        transactions.executeWithoutResult(status -> cycles.saveAndFlush(new MatchCycle(f.match, 2)));
        assertThat(sequenceAllocator.allocateNext(f.match.getId())).isEqualTo(2);
    }

    private Fixture fixture() {
        return transactions.execute(status -> {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            Team home = teams.saveAndFlush(new Team("Home " + suffix, "H" + suffix));
            Team away = teams.saveAndFlush(new Team("Away " + suffix, "A" + suffix));
            CricketMatch match = matches.saveAndFlush(new CricketMatch("match-" + suffix, home, away));
            MatchCycle cycle = cycles.saveAndFlush(new MatchCycle(match, 1));
            InningsState inningsState = innings.saveAndFlush(new InningsState(cycle, (short) 1, home, away));
            AppUser user = users.saveAndFlush(new AppUser("fan-" + suffix + "@example.com", "hash", "Fan", UserRole.FAN));
            return new Fixture(match, cycle, inningsState, user);
        });
    }
    private record Fixture(CricketMatch match, MatchCycle cycle, InningsState innings, AppUser user) { }
}
