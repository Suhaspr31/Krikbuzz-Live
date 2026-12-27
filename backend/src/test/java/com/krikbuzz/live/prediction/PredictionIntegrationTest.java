package com.krikbuzz.live.prediction;

import com.krikbuzz.live.domain.*;
import com.krikbuzz.live.match.DeliveryPersistenceService;
import com.krikbuzz.live.match.MatchScoringService;
import com.krikbuzz.live.persistence.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"demo.simulator.enabled=false", "app.realtime.dispatcher.enabled=false"})
@AutoConfigureMockMvc
class PredictionIntegrationTest {
    private static final String TEST_SECRET = com.krikbuzz.live.support.TestJwtSecret.base64();
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("krikbuzz_prediction_test").withUsername("test").withPassword("test");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("security.jwt.secret-base64", () -> TEST_SECRET);
    }

    @Autowired MockMvc mvc;
    @Autowired JwtEncoder jwtEncoder;
    @Autowired PredictionService predictionService;
    @Autowired PredictionWindowService predictionWindows;
    @Autowired PredictionSettlementService settlement;
    @Autowired LeaderboardQueryService leaderboards;
    @Autowired AppUserRepository users;
    @Autowired TeamRepository teams;
    @Autowired CricketMatchRepository matches;
    @Autowired MatchCycleRepository cycles;
    @Autowired InningsStateRepository innings;
    @Autowired PredictionRepository predictions;
    @Autowired PredictionAwardRepository awards;
    @Autowired DeliveryRecordRepository deliveries;
    @Autowired DeliveryPersistenceService deliveryPersistence;
    @Autowired MatchScoringService scoring;
    @Autowired TransactionTemplate transactions;
    @Autowired JdbcTemplate jdbc;

    @Test void fanCanSubmitImmutableFuturePredictionAndServerUsesJwtIdentity() throws Exception {
        Fixture f = fixture();
        String body = requestJson(f.cycleNumber(), 1, 0, "6-10")
                .replace("}", ",\"userId\":\"" + f.otherUserId() + "\"}");
        String response = mvc.perform(post(path(f, "/predictions")).header("Authorization", bearer(f.userId()))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.matchId").value(f.matchId()))
                .andExpect(jsonPath("$.cycle").value(f.cycleNumber())).andExpect(jsonPath("$.innings").value(1))
                .andExpect(jsonPath("$.over").value(0)).andExpect(jsonPath("$.bucket").value("6-10"))
                .andExpect(jsonPath("$.state").value("OPEN")).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(com.jayway.jsonpath.JsonPath.read(response, "$.id"));
        assertThat(jdbc.queryForObject("select user_id from prediction where id=?", UUID.class, id)).isEqualTo(f.userId());
    }

    @Test void anonymousAndAdminCannotSubmitFanPredictions() throws Exception {
        Fixture f = fixture();
        mvc.perform(post(path(f, "/predictions")).contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson(f.cycleNumber(), 1, 0, "0-5")))
                .andExpect(status().isUnauthorized());
        UUID admin = user(UserRole.ADMIN);
        mvc.perform(post(path(f, "/predictions")).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(requestJson(f.cycleNumber(), 1, 0, "0-5")))
                .andExpect(status().isForbidden());
    }

    @Test void predictionWindowMovesToTheNextOverWithoutPausingTheCurrentOver() throws Exception {
        Fixture f = fixture();
        PredictionWindow open = predictionWindows.current(f.matchId());
        assertThat(open.open()).isTrue();
        assertThat(open.over()).isZero();
        assertThat(open.closesAt()).isNull();
        mvc.perform(get(path(f, "/prediction-window")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.open").value(true))
                .andExpect(jsonPath("$.over").value(0)).andExpect(jsonPath("$.status").value("OPEN"));

        appendDelivery(f, 0, 1, true, (short)1, (short)0, (short)0, false);
        PredictionWindow upcoming = predictionWindows.current(f.matchId());
        assertThat(upcoming.open()).isTrue();
        assertThat(upcoming.over()).isEqualTo(1);
        assertThatThrownBy(() -> submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5))
                .isInstanceOf(PredictionConflictException.class).hasMessageContaining("unstarted over");
        mvc.perform(post(path(f, "/predictions")).header("Authorization", bearer(f.userId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"innings\":1,\"over\":1,\"bucket\":\"0-5\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.over").value(1));
    }

    @Test void predictionForUpcomingOverIsOpenThroughoutTheCurrentOver() {
        Fixture f = fixture();
        for (int ball = 1; ball <= 5; ball++) {
            appendDelivery(f, 0, ball, true, (short)1, (short)0, (short)0, false);
            assertThat(predictionWindows.current(f.matchId()).open()).isTrue();
            assertThat(predictionWindows.current(f.matchId()).over()).isEqualTo(1);
        }
        appendDelivery(f, 0, 6, true, (short)1, (short)0, (short)0, false);
        PredictionWindow nextOver = predictionWindows.current(f.matchId());
        assertThat(nextOver.open()).isTrue();
        assertThat(nextOver.over()).isEqualTo(1);
        assertThat(nextOver.cycle()).isEqualTo(f.cycleNumber());
        assertThat(nextOver.innings()).isEqualTo(1);
    }

    @Test void predictionsDoNotExpireWhileTheTargetOverHasNotStarted() {
        Fixture f = fixture();
        jdbc.update("update innings_state set created_at=now() - interval '2 hours' where id=?", f.inningsId());
        assertThat(predictionWindows.current(f.matchId()).open()).isTrue();
        assertThat(submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5).over()).isZero();
    }

    @Test void leaderboardReturnsStableEmptyAndZeroPointUserStateBeforeAnyPrediction() {
        Fixture f = fixture();
        LeaderboardResponse publicBoard = leaderboards.page(f.matchId(), 0, 10);
        assertThat(publicBoard.totalEntries()).isZero();
        assertThat(publicBoard.entries()).isEmpty();
        LeaderboardMeResponse mine = leaderboards.me(f.matchId(), f.userId());
        assertThat(mine.userId()).isEqualTo(f.userId());
        assertThat(mine.rank()).isNull();
        assertThat(mine.points()).isZero();
        assertThat(mine.predictionCount()).isZero();
        assertThat(mine.settledCount()).isZero();
    }

    @Test void leaderboardIncludesMultipleUnsettledPredictorsWithZeroAwardsAndOmitsNonPredictors() {
        Fixture f = fixture();
        submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5);
        submit(f, f.otherUserId(), 1, PredictionBucket.RUNS_6_10);
        UUID noPredictionUser = user(UserRole.FAN);
        LeaderboardResponse board = leaderboards.page(f.matchId(), 0, 10);
        assertThat(board.totalEntries()).isEqualTo(2);
        assertThat(board.entries()).extracting(LeaderboardEntry::points).containsOnly(0);
        List<UUID> rankOrder = board.entries().stream().map(LeaderboardEntry::userId).toList();
        assertThat(rankOrder).containsExactlyInAnyOrder(f.userId(), f.otherUserId());
        assertThat(leaderboards.page(f.matchId(), 0, 10).entries()).extracting(LeaderboardEntry::userId)
                .containsExactlyElementsOf(rankOrder);
        LeaderboardMeResponse absent = leaderboards.me(f.matchId(), noPredictionUser);
        assertThat(absent.rank()).isNull();
        assertThat(absent.points()).isZero();
        assertThat(absent.predictionCount()).isZero();
    }

    @Test void invalidBucketAndOverAreRejectedAsBadRequest() throws Exception {
        Fixture f = fixture();
        mvc.perform(post(path(f, "/predictions")).header("Authorization", bearer(f.userId()))
                        .contentType(MediaType.APPLICATION_JSON).content(requestJson(f.cycleNumber(), 1, 0, "5-10")))
                .andExpect(status().isBadRequest());
        mvc.perform(post(path(f, "/predictions")).header("Authorization", bearer(f.userId()))
                        .contentType(MediaType.APPLICATION_JSON).content(requestJson(f.cycleNumber(), 1, 20, "0-5")))
                .andExpect(status().isBadRequest());
    }

    @Test void unknownMatchIsNotFoundAndDuplicateSubmissionConflicts() throws Exception {
        Fixture f = fixture();
        mvc.perform(post("/api/matches/not-a-match/predictions").header("Authorization", bearer(f.userId()))
                        .contentType(MediaType.APPLICATION_JSON).content(requestJson(f.cycleNumber(), 1, 0, "0-5")))
                .andExpect(status().isNotFound());
        submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5);
        mvc.perform(post(path(f, "/predictions")).header("Authorization", bearer(f.userId()))
                        .contentType(MediaType.APPLICATION_JSON).content(requestJson(f.cycleNumber(), 1, 0, "6-10")))
                .andExpect(status().isConflict());
    }

    @Test void wrongInningsAndStaleCycleAreRejected() {
        Fixture f = fixture();
        assertThatThrownBy(() -> submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5, f.cycleNumber() + 1, 2))
                .isInstanceOf(PredictionConflictException.class);
        assertThatThrownBy(() -> submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5, f.cycleNumber(), 2))
                .isInstanceOf(PredictionConflictException.class);
    }

    @Test void staleCycleCannotAcceptPredictionAfterRolloverAndOldPredictionsStayIsolated() {
        Fixture f = fixture();
        PredictionResponse old = submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5);
        transactions.executeWithoutResult(status -> {
            CricketMatch match = matches.findById(f.matchId()).orElseThrow();
            MatchCycle next = cycles.saveAndFlush(new MatchCycle(match, f.cycleNumber() + 1));
            innings.saveAndFlush(new InningsState(next, (short)1, match.getHomeTeam(), match.getAwayTeam()));
        });
        assertThatThrownBy(() -> submit(f, f.otherUserId(), 1, PredictionBucket.RUNS_6_10, f.cycleNumber(), 1))
                .isInstanceOf(PredictionConflictException.class);
        assertThat(jdbc.queryForObject("select cycle_id from prediction where id=?", UUID.class, old.id()))
                .isEqualTo(f.cycleId());
    }

    @Test void startedTargetOverIsRejectedUsingPersistedDeliveryFacts() {
        Fixture f = fixture();
        submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5);
        appendDelivery(f, 0, 1, true, (short)1, (short)0, (short)0, false);
        assertThatThrownBy(() -> submit(f, f.otherUserId(), 0, PredictionBucket.RUNS_6_10))
                .isInstanceOf(PredictionConflictException.class);
    }

    @Test void twoConcurrentSubmissionsSerializeAndDatabaseUniquenessKeepsOnePrediction() throws Exception {
        Fixture f = fixture();
        CyclicBarrier start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Boolean>> calls = List.of(
                    () -> submitAfterBarrier(start, f, PredictionBucket.RUNS_0_5),
                    () -> submitAfterBarrier(start, f, PredictionBucket.RUNS_6_10));
            var futures = pool.invokeAll(calls);
            int accepted = 0;
            for (var future : futures) if (future.get()) accepted++;
            assertThat(accepted).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from prediction where match_id=?", Integer.class, f.matchId())).isEqualTo(1);
        } finally { pool.shutdownNow(); }
    }

    @Test void submissionRacingFirstDeliveryIsEitherCommittedBeforeItOrRejectedAfterIt() throws Exception {
        UUID fan = user(UserRole.FAN);
        Target target = prepareDemoUnstartedOver();
        CyclicBarrier start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var submitFuture = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                try { return submitDemo(fan, target, PredictionBucket.RUNS_0_5); }
                catch (PredictionConflictException tooLate) { return null; }
            });
            var scoringFuture = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return scoring.simulate("demo", false).orElseThrow();
            });
            PredictionResponse accepted = submitFuture.get(10, TimeUnit.SECONDS);
            var delivery = scoringFuture.get(10, TimeUnit.SECONDS);
            assertThat(delivery.matchId()).isEqualTo("demo");
            if (accepted != null) {
                assertThat(accepted.over()).isEqualTo(delivery.over());
                assertThat(jdbc.queryForObject("select created_at <= (select created_at from delivery_record where match_id='demo' and seq=?) from prediction where id=?", Boolean.class, delivery.seq(), accepted.id())).isTrue();
            } else {
                assertThat(predictions.existsByUser_IdAndCycle_IdAndInnings_IdAndTargetOver(fan,
                        target.cycleId(), target.inningsId(), target.over())).isFalse();
            }
        } finally { pool.shutdownNow(); }
    }

    @Test void exactAdjacentAndWrongBucketsUseTotalLedgerRunsIncludingExtras() {
        Fixture f = fixture();
        PredictionResponse exact = submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5);
        PredictionResponse adjacent = submit(f, f.otherUserId(), 0, PredictionBucket.RUNS_6_10);
        UUID third = user(UserRole.FAN);
        PredictionResponse wrong = submit(f, third, 0, PredictionBucket.RUNS_11_PLUS);
        transactions.executeWithoutResult(status -> {
            CricketMatch match = matches.findByIdForUpdate(f.matchId()).orElseThrow();
            MatchCycle cycle = cycles.findById(f.cycleId()).orElseThrow();
            InningsState inning = innings.findById(f.inningsId()).orElseThrow();
            appendDelivery(match, cycle, inning, 0, (short)1, false, (short)0, (short)1, (short)0, false);
            appendDelivery(match, cycle, inning, 0, (short)2, false, (short)1, (short)0, (short)1, false);
            for (short ball = 1; ball <= 6; ball++) appendDelivery(match, cycle, inning, 0, (short)(ball + 2), true, (short)0, (short)0, (short)0, false);
            settlement.afterDelivery(inning.getId(), 0, true, false);
        });
        assertThat(award(exact.id()).getPoints()).isEqualTo((short)10);
        assertThat(award(adjacent.id()).getPoints()).isEqualTo((short)3);
        assertThat(award(wrong.id()).getPoints()).isZero();
        assertThat(award(exact.id()).getActualBucket()).isEqualTo(PredictionBucket.RUNS_0_5);
        assertThat(jdbc.queryForObject("select sum(total_runs) from delivery_record where innings_id=? and over_number=0", Integer.class, f.inningsId())).isEqualTo(3);
    }

    @Test void illegalDeliveriesDoNotCompleteAnOverButExtrasCountInItsRuns() {
        Fixture f = fixture();
        PredictionResponse prediction = submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5);
        transactions.executeWithoutResult(status -> {
            CricketMatch match = matches.findByIdForUpdate(f.matchId()).orElseThrow();
            MatchCycle cycle = cycles.findById(f.cycleId()).orElseThrow();
            InningsState inning = innings.findById(f.inningsId()).orElseThrow();
            for (short ball = 1; ball <= 5; ball++) appendDelivery(match, cycle, inning, 0, ball, true, (short)0, (short)0, (short)0, false);
            appendDelivery(match, cycle, inning, 0, (short)6, false, (short)0, (short)1, (short)0, false);
            appendDelivery(match, cycle, inning, 0, (short)7, false, (short)1, (short)0, (short)1, false);
            settlement.afterDelivery(inning.getId(), 0, false, false);
            assertThat(predictions.findById(prediction.id()).orElseThrow().getState()).isEqualTo(PredictionState.OPEN);
            appendDelivery(match, cycle, inning, 0, (short)8, true, (short)2, (short)0, (short)0, false);
            settlement.afterDelivery(inning.getId(), 0, true, false);
        });
        assertThat(award(prediction.id()).getActualBucket()).isEqualTo(PredictionBucket.RUNS_0_5);
        assertThat(jdbc.queryForObject("select count(*) filter(where legal_delivery) from delivery_record where innings_id=? and over_number=0", Integer.class, f.inningsId())).isEqualTo(6);
    }

    @Test void earlyInningsEndSettlesStartedPartialOverAndVoidsOversThatNeverStarted() {
        Fixture f = fixture();
        PredictionResponse started = submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5);
        PredictionResponse neverStarted = submit(f, f.otherUserId(), 1, PredictionBucket.RUNS_6_10);
        transactions.executeWithoutResult(status -> {
            CricketMatch match = matches.findByIdForUpdate(f.matchId()).orElseThrow();
            MatchCycle cycle = cycles.findById(f.cycleId()).orElseThrow();
            InningsState inning = innings.findById(f.inningsId()).orElseThrow();
            appendDelivery(match, cycle, inning, 0, (short)1, true, (short)2, (short)0, (short)0, false);
            appendDelivery(match, cycle, inning, 0, (short)2, true, (short)3, (short)0, (short)0, false);
            inning.complete();
            settlement.afterDelivery(inning.getId(), 0, false, true);
        });
        assertThat(award(started.id()).getPoints()).isEqualTo((short)10);
        assertThat(predictions.findById(neverStarted.id()).orElseThrow().getState()).isEqualTo(PredictionState.VOID);
        assertThat(awards.existsByPredictionId(neverStarted.id())).isFalse();
    }

    @Test void settlementRetryIsIdempotentAndConcurrentWorkersCreateOneAward() throws Exception {
        Fixture f = fixture();
        PredictionResponse prediction = submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5);
        createCompletedOver(f, 0, 6, 1);
        CyclicBarrier start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var one = pool.submit(() -> { start.await(5, TimeUnit.SECONDS); settlement.afterDelivery(f.inningsId(), 0, true, false); return true; });
            var two = pool.submit(() -> { start.await(5, TimeUnit.SECONDS); settlement.afterDelivery(f.inningsId(), 0, true, false); return true; });
            one.get(10, TimeUnit.SECONDS); two.get(10, TimeUnit.SECONDS);
            settlement.afterDelivery(f.inningsId(), 0, true, false);
        } finally { pool.shutdownNow(); }
        assertThat(jdbc.queryForObject("select count(*) from prediction_award where prediction_id=?", Integer.class, prediction.id())).isEqualTo(1);
        assertThat(predictions.findById(prediction.id()).orElseThrow().getState()).isEqualTo(PredictionState.SETTLED);
    }

    @Test void startupReconciliationSettlesCompletedLedgerRowsWithoutAnInMemoryFlag() {
        Fixture f = fixture();
        PredictionResponse exact = submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5);
        PredictionResponse adjacent = submit(f, f.otherUserId(), 0, PredictionBucket.RUNS_6_10);
        UUID wrongUser = user(UserRole.FAN);
        PredictionResponse wrong = submit(f, wrongUser, 0, PredictionBucket.RUNS_11_PLUS);
        createCompletedOverWithRunSequence(f, 0, (short)1, (short)1, (short)1, (short)0, (short)0, (short)0);
        assertThat(jdbc.queryForObject("select sum(total_runs) from delivery_record where innings_id=? and over_number=0",
                Integer.class, f.inningsId())).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) filter (where legal_delivery) from delivery_record where innings_id=? and over_number=0",
                Integer.class, f.inningsId())).isEqualTo(6);
        assertThat(awards.existsByPredictionId(adjacent.id())).isFalse();
        assertThat(settlement.reconcileUnfinished()).isEqualTo(3);
        assertThat(award(adjacent.id()).getActualBucket()).isEqualTo(PredictionBucket.RUNS_0_5);
        assertThat(award(adjacent.id()).getPoints()).isEqualTo((short)3);
        assertThat(award(exact.id()).getActualBucket()).isEqualTo(PredictionBucket.RUNS_0_5);
        assertThat(award(exact.id()).getPoints()).isEqualTo((short)10);
        assertThat(award(wrong.id()).getActualBucket()).isEqualTo(PredictionBucket.RUNS_0_5);
        assertThat(award(wrong.id()).getPoints()).isZero();
        LeaderboardResponse reconciled = leaderboards.page(f.matchId(), 0, 10);
        assertThat(reconciled.totalEntries()).isEqualTo(3);
        assertThat(reconciled.entries().stream().mapToInt(LeaderboardEntry::points).sum()).isEqualTo(13);
        assertThat(reconciled.entries().stream().mapToLong(LeaderboardEntry::settledCount).sum()).isEqualTo(3);
        assertThat(settlement.reconcileUnfinished()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from prediction_award where prediction_id in (?,?,?)",
                Integer.class, adjacent.id(), exact.id(), wrong.id())).isEqualTo(3);
    }

    @Test void rollbackCannotPersistDeliveryAndPredictionPointsPartially() {
        Fixture f = fixture();
        PredictionResponse prediction = submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5);
        transactions.executeWithoutResult(status -> {
            CricketMatch match = matches.findByIdForUpdate(f.matchId()).orElseThrow();
            MatchCycle cycle = cycles.findById(f.cycleId()).orElseThrow();
            InningsState inning = innings.findById(f.inningsId()).orElseThrow();
            for (short ball = 1; ball <= 6; ball++) appendDelivery(match, cycle, inning, 0, ball, true, (short)1, (short)0, (short)0, false);
            settlement.afterDelivery(inning.getId(), 0, true, false);
            status.setRollbackOnly();
        });
        assertThat(deliveries.countByInningsIdAndOverNumber(f.inningsId(), 0)).isZero();
        assertThat(predictions.findById(prediction.id()).orElseThrow().getState()).isEqualTo(PredictionState.OPEN);
        assertThat(awards.existsByPredictionId(prediction.id())).isFalse();
    }

    @Test void leaderboardIsPaginatedAccurateAndPrivatePredictionEndpointIsUserScoped() throws Exception {
        Fixture f = fixture();
        PredictionResponse exact = submit(f, f.userId(), 0, PredictionBucket.RUNS_0_5);
        PredictionResponse adjacent = submit(f, f.userId(), 1, PredictionBucket.RUNS_0_5);
        PredictionResponse secondUser = submit(f, f.otherUserId(), 0, PredictionBucket.RUNS_6_10);
        PredictionResponse pending = submit(f, f.otherUserId(), 3, PredictionBucket.RUNS_0_5);
        UUID tieUserOne = user(UserRole.FAN);
        UUID tieUserTwo = user(UserRole.FAN);
        PredictionResponse tieOne = submit(f, tieUserOne, 1, PredictionBucket.RUNS_0_5);
        PredictionResponse tieTwo = submit(f, tieUserTwo, 2, PredictionBucket.RUNS_0_5);
        addAward(exact.id(), PredictionBucket.RUNS_0_5, (short)10);
        addAward(adjacent.id(), PredictionBucket.RUNS_6_10, (short)3);
        addAward(secondUser.id(), PredictionBucket.RUNS_6_10, (short)10);
        addAward(tieOne.id(), PredictionBucket.RUNS_0_5, (short)10);
        addAward(tieTwo.id(), PredictionBucket.RUNS_0_5, (short)10);
        Timestamp sameAchievement = Timestamp.from(Instant.parse("2026-01-01T00:00:00Z"));
        jdbc.update("update prediction_award set settled_at=? where prediction_id in (?,?,?)", sameAchievement,
                secondUser.id(), tieOne.id(), tieTwo.id());

        mvc.perform(get(path(f, "/leaderboard")).header("Authorization", bearer(f.userId())).param("page", "0").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalEntries").value(4))
                .andExpect(jsonPath("$.entries.length()").value(1)).andExpect(jsonPath("$.entries[0].points").value(13))
                .andExpect(jsonPath("$.entries[0].predictionCount").value(2)).andExpect(jsonPath("$.entries[0].accuracyPercent").value(50.00));
        mvc.perform(get(path(f, "/leaderboard/me")).header("Authorization", bearer(f.userId())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rank").value(1)).andExpect(jsonPath("$.userId").value(f.userId().toString()));
        List<LeaderboardEntry> ordered = leaderboards.page(f.matchId(), 0, 10).entries();
        assertThat(ordered.get(0).userId()).isEqualTo(f.userId());
        assertThat(ordered.subList(1, 4).stream().map(entry -> entry.userId().toString()).toList())
                .containsExactlyElementsOf(List.of(f.otherUserId(), tieUserOne, tieUserTwo).stream().map(UUID::toString).sorted().toList());
        mvc.perform(get(path(f, "/predictions/me")).header("Authorization", bearer(f.otherUserId())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(secondUser.id().toString()))
                .andExpect(jsonPath("$[0].points").value(10))
                .andExpect(jsonPath("$[1].id").value(pending.id().toString()))
                .andExpect(jsonPath("$.length()").value(2));
        List<PredictionResponse> myPredictions = predictionService.mine(f.matchId(), f.otherUserId());
        assertThat(myPredictions).extracting(PredictionResponse::points).containsExactly((short)10, null);
        mvc.perform(get(path(f, "/leaderboard"))).andExpect(status().isUnauthorized());
        mvc.perform(get(path(f, "/leaderboard")).header("Authorization", bearer(f.userId())).param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    private boolean submitAfterBarrier(CyclicBarrier barrier, Fixture f, PredictionBucket bucket) throws Exception {
        barrier.await(5, TimeUnit.SECONDS);
        try { submit(f, f.userId(), 0, bucket); return true; }
        catch (PredictionConflictException duplicate) { return false; }
    }

    private Fixture fixture() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return transactions.execute(status -> {
            Team home = teams.saveAndFlush(new Team("Prediction Home " + suffix, "PH" + suffix));
            Team away = teams.saveAndFlush(new Team("Prediction Away " + suffix, "PA" + suffix));
            CricketMatch match = matches.saveAndFlush(new CricketMatch("prediction-" + suffix, home, away));
            MatchCycle cycle = cycles.saveAndFlush(new MatchCycle(match, 1));
            InningsState inning = innings.saveAndFlush(new InningsState(cycle, (short)1, home, away));
            AppUser first = users.saveAndFlush(new AppUser("fan-a-" + suffix + "@example.com", "test-hash", "Prediction Fan A", UserRole.FAN));
            AppUser second = users.saveAndFlush(new AppUser("fan-b-" + suffix + "@example.com", "test-hash", "Prediction Fan B", UserRole.FAN));
            return new Fixture(match.getId(), cycle.getId(), cycle.getCycleNumber(), inning.getId(), first.getId(), second.getId());
        });
    }

    private UUID user(UserRole role) {
        return users.saveAndFlush(new AppUser("fan-" + UUID.randomUUID() + "@example.com", "test-hash", "Prediction Fan", role)).getId();
    }

    private PredictionResponse submit(Fixture f, UUID userId, int over, PredictionBucket bucket) {
        return submit(f, userId, over, bucket, f.cycleNumber(), 1);
    }

    private PredictionResponse submit(Fixture f, UUID userId, int over, PredictionBucket bucket, int cycle, int inningsNumber) {
        return predictionService.submit(f.matchId(), userId, new PredictionRequest(cycle, inningsNumber, over, bucket));
    }

    private PredictionResponse submitDemo(UUID userId, Target target, PredictionBucket bucket) {
        return predictionService.submit("demo", userId,
                new PredictionRequest(target.cycleNumber(), target.inningsNumber(), target.over(), bucket));
    }

    private PredictionAward award(UUID predictionId) { return awards.findByPredictionId(predictionId).orElseThrow(); }

    private void addAward(UUID predictionId, PredictionBucket actual, short points) {
        transactions.executeWithoutResult(status -> {
            Prediction prediction = predictions.findById(predictionId).orElseThrow();
            awards.saveAndFlush(new PredictionAward(prediction, points, actual));
            prediction.markSettled();
        });
    }

    private void createCompletedOver(Fixture f, int over, int legalCount, int runsPerBall) {
        transactions.executeWithoutResult(status -> {
            CricketMatch match = matches.findByIdForUpdate(f.matchId()).orElseThrow();
            MatchCycle cycle = cycles.findById(f.cycleId()).orElseThrow();
            InningsState inning = innings.findById(f.inningsId()).orElseThrow();
            for (short ball = 1; ball <= legalCount; ball++) appendDelivery(match, cycle, inning, over, ball, true,
                    (short)runsPerBall, (short)0, (short)0, false);
        });
    }

    private void createCompletedOverWithRunSequence(Fixture f, int over, short... batterRuns) {
        if (batterRuns.length != 6) throw new IllegalArgumentException("A completed over requires six legal deliveries");
        transactions.executeWithoutResult(status -> {
            CricketMatch match = matches.findByIdForUpdate(f.matchId()).orElseThrow();
            MatchCycle cycle = cycles.findById(f.cycleId()).orElseThrow();
            InningsState inning = innings.findById(f.inningsId()).orElseThrow();
            for (short ball = 1; ball <= batterRuns.length; ball++) {
                appendDelivery(match, cycle, inning, over, ball, true, batterRuns[ball - 1], (short)0, (short)0, false);
            }
        });
    }

    private void appendDelivery(Fixture f, int over, int ball, boolean legal, short batterRuns,
                                short wideRuns, short noBallRuns, boolean wicket) {
        transactions.executeWithoutResult(status -> {
            CricketMatch match = matches.findByIdForUpdate(f.matchId()).orElseThrow();
            MatchCycle cycle = cycles.findById(f.cycleId()).orElseThrow();
            InningsState inning = innings.findById(f.inningsId()).orElseThrow();
            appendDelivery(match, cycle, inning, over, (short)ball, legal, batterRuns, wideRuns, noBallRuns, wicket);
        });
    }

    private void appendDelivery(CricketMatch match, MatchCycle cycle, InningsState inning, int over, short ball,
                                boolean legal, short batterRuns, short wideRuns, short noBallRuns, boolean wicket) {
        short total = (short)(batterRuns + wideRuns + noBallRuns);
        deliveryPersistence.persist(match.getId(), "ball",
                seq -> new DeliveryRecord(match, cycle, inning, seq, over, ball, batterRuns, wideRuns, noBallRuns,
                        (short)0, (short)0, (short)0, total, legal, false, null, null),
                delivery -> java.util.Map.of("type", "ball", "seq", delivery.sequence()));
    }

    private Target prepareDemoUnstartedOver() {
        for (int attempt = 0; attempt < 200; attempt++) {
            Target target = jdbc.queryForObject("select c.id cycle_id,c.cycle_number,i.id innings_id,i.innings_number,i.legal_balls " +
                            "from match_cycle c join innings_state i on i.cycle_id=c.id where c.match_id='demo' " +
                            "order by c.cycle_number desc,i.innings_number desc limit 1",
                    (rs, row) -> new Target(rs.getObject("cycle_id", UUID.class), rs.getInt("cycle_number"),
                            rs.getObject("innings_id", UUID.class), rs.getInt("innings_number"), rs.getInt("legal_balls"), 0));
            if (target.legalBalls() % 6 == 0 && !deliveries.existsByInningsIdAndOverNumber(target.inningsId(), target.legalBalls() / 6)) {
                return new Target(target.cycleId(), target.cycleNumber(), target.inningsId(), target.inningsNumber(), target.legalBalls(), target.legalBalls() / 6);
            }
            scoring.simulate("demo", false);
        }
        throw new IllegalStateException("Could not find an unstarted demo over for the submit-versus-first-ball race");
    }

    private String bearer(UUID userId) {
        Instant now = Instant.now();
        return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().issuer("krikbuzz-live").audience(List.of("krikbuzz-live-client"))
                        .subject(userId.toString()).issuedAt(now).expiresAt(now.plusSeconds(600)).claim("role", "FAN").build())).getTokenValue();
    }

    private static String path(Fixture f, String suffix) { return "/api/matches/" + f.matchId() + suffix; }
    private static String requestJson(int cycle, int innings, int over, String bucket) {
        return "{\"cycle\":" + cycle + ",\"innings\":" + innings + ",\"over\":" + over + ",\"bucket\":\"" + bucket + "\"}";
    }

    private record Fixture(String matchId, UUID cycleId, int cycleNumber, UUID inningsId, UUID userId, UUID otherUserId) { }
    private record Target(UUID cycleId, int cycleNumber, UUID inningsId, int inningsNumber, int legalBalls, int over) { }
}
