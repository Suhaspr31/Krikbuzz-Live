package com.krikbuzz.live.match;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Testcontainers(disabledWithoutDocker=true)
@SpringBootTest(properties={"demo.simulator.enabled=true","demo.simulator.interval-ms=150"})
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class DemoSimulatorScheduledIntegrationTest {
    private static final Logger log = LoggerFactory.getLogger(DemoSimulatorScheduledIntegrationTest.class);
    @Container static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:17").withDatabaseName("krikbuzz_scheduled_test").withUsername("test").withPassword("test");
    @DynamicPropertySource static void database(DynamicPropertyRegistry r){
        r.add("spring.datasource.url",POSTGRES::getJdbcUrl);r.add("spring.datasource.username",POSTGRES::getUsername);r.add("spring.datasource.password",POSTGRES::getPassword);
        r.add("security.jwt.secret-base64",com.krikbuzz.live.support.TestJwtSecret::base64);
    }
    @Autowired ApplicationContext context;
    @Autowired JdbcTemplate jdbc;
    @Autowired DemoSimulator simulator;
    @Autowired DemoMatchBootstrap bootstrap;

    @Test void enabledSchedulerContinuesAllocatingIncreasingSequences(){
        assertThat(context.containsBean("demoSimulator")).isTrue();
        assertThat(bootstrap.isComplete()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from cricket_match where id='demo'",Integer.class)).isEqualTo(1);
        // Model an already-present demo innings whose initial 18-second prediction window has elapsed.
        jdbc.update("update innings_state set created_at=now() - interval '19 seconds' where cycle_id=(select id from match_cycle where match_id='demo' and cycle_number=1) and innings_number=1");
        await().atMost(Duration.ofSeconds(8)).untilAsserted(()->assertThat(simulator.successfulDeliveryCount()).isGreaterThanOrEqualTo(2));
        assertThat(simulator.lastFailure()).isEmpty();
        var deliveries=jdbc.query("select seq, created_at from delivery_record where match_id='demo' order by seq",(rs,row)->new DeliveryObservation(rs.getLong(1),rs.getTimestamp(2).toInstant()));
        var sequences=deliveries.stream().map(DeliveryObservation::sequence).toList();
        assertThat(sequences).hasSizeGreaterThanOrEqualTo(2);
        for(int index=1;index<sequences.size();index++) assertThat(sequences.get(index)).isGreaterThan(sequences.get(index-1));
        var intervals=new ArrayList<Long>();
        for(int index=1;index<deliveries.size();index++) intervals.add(Duration.between(deliveries.get(index-1).createdAt(),deliveries.get(index).createdAt()).toMillis());
        assertThat(intervals).allSatisfy(interval -> assertThat(interval).isPositive().isLessThanOrEqualTo(3_000));
        Collections.sort(intervals);
        log.info("Simulator interval measurement: deliveries={}, intervalMs(min/median/max)={}/{}/{}",deliveries.size(),intervals.getFirst(),intervals.get(intervals.size()/2),intervals.getLast());
        assertThat(jdbc.queryForObject("select last_seq from cricket_match where id='demo'",Long.class)).isEqualTo(sequences.get(sequences.size()-1));
        assertThat(jdbc.queryForObject("select count(*) from delivery_record d left join match_event_outbox o on o.delivery_id=d.id and o.match_id=d.match_id and o.seq=d.seq where d.match_id='demo' and o.id is null",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from match_event_outbox where match_id='demo'",Integer.class)).isEqualTo(sequences.size());
        var inningTotals=jdbc.queryForList("select i.runs,coalesce(sum(d.total_runs),0) ledger_runs,i.legal_balls,coalesce(sum(case when d.legal_delivery then 1 else 0 end),0) ledger_legal,i.wickets,coalesce(sum(case when d.wicket then 1 else 0 end),0) ledger_wickets from innings_state i left join delivery_record d on d.innings_id=i.id where i.cycle_id=(select id from match_cycle where match_id='demo' and cycle_number=1) group by i.id");
        assertThat(inningTotals).isNotEmpty();
        for(var total:inningTotals){
            assertThat(((Number)total.get("runs")).intValue()).isEqualTo(((Number)total.get("ledger_runs")).intValue());
            assertThat(((Number)total.get("legal_balls")).intValue()).isEqualTo(((Number)total.get("ledger_legal")).intValue());
            assertThat(((Number)total.get("wickets")).intValue()).isEqualTo(((Number)total.get("ledger_wickets")).intValue());
        }
    }

    private record DeliveryObservation(long sequence, Instant createdAt) { }
}
