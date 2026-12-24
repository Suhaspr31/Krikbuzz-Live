package com.krikbuzz.live.match;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker=true)
@SpringBootTest
class SimulatorLeaseIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:17").withDatabaseName("krikbuzz_lease_test").withUsername("test").withPassword("test");
    @DynamicPropertySource static void database(DynamicPropertyRegistry r){
        r.add("spring.datasource.url",POSTGRES::getJdbcUrl);r.add("spring.datasource.username",POSTGRES::getUsername);r.add("spring.datasource.password",POSTGRES::getPassword);
        r.add("security.jwt.secret-base64",com.krikbuzz.live.support.TestJwtSecret::base64);
    }
    @Autowired SimulatorLeaseService leases;
    @Autowired MatchScoringService scoring;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void resetDemo(){
        jdbc.update("delete from match_event_outbox where match_id='demo'");
        jdbc.update("delete from delivery_record where match_id='demo'");
        jdbc.update("delete from simulator_lease where match_id='demo'");
        jdbc.update("update cricket_match set last_seq=0,status='SCHEDULED' where id='demo'");
        jdbc.update("update match_cycle set status='READY',started_at=null,completed_at=null where match_id='demo'");
        jdbc.update("update innings_state set status='READY',runs=0,wickets=0,legal_balls=0,striker_slot=0,non_striker_slot=1,next_batter_slot=2 where cycle_id=(select id from match_cycle where match_id='demo' and cycle_number=1)");
    }

    @Test void uuidLeaseAcquiresRenewsAndRejectsCompetingOwner(){
        UUID owner=UUID.randomUUID(), competitor=UUID.randomUUID();
        assertThat(leases.acquire("demo",owner,Duration.ofSeconds(10))).isTrue();
        var first=jdbc.queryForMap("select owner_id,generation,lease_until from simulator_lease where match_id='demo'");
        assertThat(first.get("owner_id")).isEqualTo(owner);
        assertThat(leases.acquire("demo",owner,Duration.ofSeconds(60))).isTrue();
        var renewed=jdbc.queryForMap("select owner_id,generation,lease_until from simulator_lease where match_id='demo'");
        assertThat(renewed.get("owner_id")).isEqualTo(owner);
        assertThat(((Number)renewed.get("generation")).longValue()).isEqualTo(1);
        assertThat(((java.sql.Timestamp)renewed.get("lease_until")).toInstant()).isAfter(((java.sql.Timestamp)first.get("lease_until")).toInstant());
        assertThat(leases.acquire("demo",competitor,Duration.ofSeconds(30))).isFalse();
    }

    @Test void competingOwnersProduceOnlyOneDeliveryAndOutboxRow() throws Exception {
        UUID owner1=UUID.randomUUID(),owner2=UUID.randomUUID();
        try(var pool=Executors.newFixedThreadPool(2)){
            var a=pool.submit(()->scoring.simulate("demo",true,owner1).isPresent());
            var b=pool.submit(()->scoring.simulate("demo",true,owner2).isPresent());
            assertThat((int)(a.get(10,TimeUnit.SECONDS)?1:0)+(b.get(10,TimeUnit.SECONDS)?1:0)).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject("select count(*) from delivery_record where match_id='demo'",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from match_event_outbox where match_id='demo'",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select last_seq from cricket_match where id='demo'",Long.class)).isEqualTo(1L);
    }

    @Test void expiredLeaseTransfersGenerationAndStaleOwnerCannotWrite(){
        UUID stale=UUID.randomUUID(),current=UUID.randomUUID();
        assertThat(leases.acquire("demo",stale,Duration.ofSeconds(30))).isTrue();
        jdbc.update("update simulator_lease set lease_until=now()-interval '1 second' where match_id='demo'");
        assertThat(scoring.simulate("demo",true,current)).isPresent();
        assertThat(leases.ownsUnexpiredLease("demo",current)).isTrue();
        assertThat(scoring.simulate("demo",true,stale)).isEmpty();
        assertThat(jdbc.queryForObject("select generation from simulator_lease where match_id='demo'",Long.class)).isEqualTo(2L);
        assertThat(jdbc.queryForObject("select count(*) from delivery_record where match_id='demo'",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from match_event_outbox where match_id='demo'",Integer.class)).isEqualTo(1);
    }

    @Test void automaticSimulationContinuesOnNextCycleAfterCompletedCycle(){
        UUID owner=UUID.randomUUID();
        var first=scoring.simulate("demo",false).orElseThrow();
        assertThat(first.seq()).isEqualTo(1L);
        assertThat(first.cycle()).isEqualTo(1);

        jdbc.update("update innings_state set status='COMPLETE' where cycle_id=(select id from match_cycle where match_id='demo' and cycle_number=1)");
        jdbc.update("update match_cycle set status='COMPLETE',completed_at=now() where match_id='demo' and cycle_number=1");
        jdbc.update("update cricket_match set status='COMPLETE' where id='demo'");

        var afterRollover=scoring.simulate("demo",true,owner).orElseThrow();
        assertThat(afterRollover.seq()).isEqualTo(2L);
        assertThat(afterRollover.cycle()).isEqualTo(2);
        assertThat(afterRollover.innings()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from match_cycle where match_id='demo' and cycle_number=2",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from delivery_record where match_id='demo'",Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(distinct seq) from delivery_record where match_id='demo'",Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from match_event_outbox where match_id='demo'",Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from delivery_record d left join match_event_outbox o on o.delivery_id=d.id and o.match_id=d.match_id and o.seq=d.seq where d.match_id='demo' and o.id is null",Integer.class)).isZero();
    }
}
