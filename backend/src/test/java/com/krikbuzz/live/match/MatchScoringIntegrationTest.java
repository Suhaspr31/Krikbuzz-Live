package com.krikbuzz.live.match;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers(disabledWithoutDocker=true)
@SpringBootTest
@AutoConfigureMockMvc
class MatchScoringIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:17").withDatabaseName("krikbuzz_match_test").withUsername("test").withPassword("test");
    @DynamicPropertySource static void database(DynamicPropertyRegistry r){
        r.add("spring.datasource.url",POSTGRES::getJdbcUrl);r.add("spring.datasource.username",POSTGRES::getUsername);r.add("spring.datasource.password",POSTGRES::getPassword);
        r.add("security.jwt.secret-base64",com.krikbuzz.live.support.TestJwtSecret::base64);r.add("demo.simulator.enabled",()->"false");
    }
    @Autowired MatchScoringService scoring;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    @Test void scoringPersistsDeliveryAggregateAndOutboxTogetherAndPublicReadReturnsIt() throws Exception {
        var result=scoring.simulate("demo",false).orElseThrow();
        assertThat(jdbc.queryForObject("select count(*) from delivery_record where match_id='demo'",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from match_event_outbox where match_id='demo'",Integer.class)).isEqualTo(1);
        mvc.perform(get("/api/matches/demo")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value("demo"))
                .andExpect(jsonPath("$.latestSeq").value(1))
                .andExpect(jsonPath("$.balls").value(result.legal()?1:0));
        mvc.perform(get("/api/matches/demo/balls")).andExpect(status().isOk()).andExpect(jsonPath("$.balls.length()").value(1))
                .andExpect(jsonPath("$.balls[0].seq").value(1));
    }

    @Test void adminSimulationRequiresAuthenticationAndUnknownMatchIs404() throws Exception {
        mvc.perform(post("/api/matches/demo/simulate")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/matches/missing")).andExpect(status().isNotFound());
    }
}
