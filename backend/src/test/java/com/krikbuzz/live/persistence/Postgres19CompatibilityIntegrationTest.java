package com.krikbuzz.live.persistence;

import com.krikbuzz.live.support.TestJwtSecret;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "demo.simulator.enabled=false",
        "app.realtime.dispatcher.enabled=false"
})
class Postgres19CompatibilityIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:19")
            .withDatabaseName("krikbuzz_pg19_test")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("security.jwt.secret-base64", TestJwtSecret::base64);
    }

    @Autowired Flyway flyway;
    @Autowired JdbcTemplate jdbc;

    @Test
    void migrationsAndSpringSchemaValidationWorkOnPostgres19() {
        assertThat(jdbc.queryForObject("select current_setting('server_version_num')::integer", Integer.class))
                .isGreaterThanOrEqualTo(190000);
        assertThat(flyway.info().applied()).hasSize(4);
        assertThat(jdbc.queryForObject(
                "select count(*) from information_schema.tables where table_schema = 'public' and table_name in ('delivery_record', 'prediction', 'chat_match_cursor')",
                Integer.class)).isEqualTo(3);
    }
}
