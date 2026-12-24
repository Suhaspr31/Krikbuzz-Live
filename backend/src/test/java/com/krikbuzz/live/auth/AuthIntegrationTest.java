package com.krikbuzz.live.auth;

import com.krikbuzz.live.domain.AppUser;
import com.krikbuzz.live.domain.UserRole;
import com.krikbuzz.live.persistence.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
class AuthIntegrationTest {
    private static final String TEST_SECRET = com.krikbuzz.live.support.TestJwtSecret.base64();
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("krikbuzz_auth_test").withUsername("test").withPassword("test");
    @DynamicPropertySource static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("security.jwt.secret-base64", () -> TEST_SECRET);
    }

    @Autowired MockMvc mvc;
    @Autowired AppUserRepository users;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtDecoder jwtDecoder;
    @Autowired JwtEncoder jwtEncoder;
    @Autowired JdbcTemplate jdbc;

    @Test void signupCreatesHashedFanAndReturnsExpectedContract() throws Exception {
        String email = email();
        String body = "{\"email\":\"" + email + "\",\"password\":\"StrongPassword123!\",\"name\":\"Cricket Fan\",\"role\":\"ADMIN\"}";
        String token = mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.user.email").value(email)).andExpect(jsonPath("$.user.name").value("Cricket Fan"))
                .andExpect(jsonPath("$.user.role").value("FAN")).andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String bearer = com.jayway.jsonpath.JsonPath.read(token, "$.token");
        var jwt = jwtDecoder.decode(bearer);
        assertThat(jwt.getSubject()).isNotBlank();
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("krikbuzz-live");
        assertThat(jwt.getAudience()).contains("krikbuzz-live-client");
        assertThat(jwt.getExpiresAt().getEpochSecond() - jwt.getIssuedAt().getEpochSecond()).isEqualTo(900);
        AppUser saved = users.findByEmailNormalized(email.toLowerCase()).orElseThrow();
        assertThat(jwt.getSubject()).isEqualTo(saved.getId().toString());
        assertThat(jwt.getClaimAsString("role")).isEqualTo(UserRole.FAN.name());
        assertThat(saved.getRole()).isEqualTo(UserRole.FAN);
        assertThat(saved.getPasswordHash()).isNotEqualTo("StrongPassword123!");
        assertThat(passwordEncoder.matches("StrongPassword123!", saved.getPasswordHash())).isTrue();
    }

    @Test void duplicateEmailReturnsConflict() throws Exception {
        String email = email(); String body = signupBody(email, "StrongPassword123!");
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
    }
    @Test void invalidEmailAndWeakPasswordAreRejected() throws Exception {
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(signupBody("not-an-email", "StrongPassword123!"))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(signupBody(email(), "short"))).andExpect(status().isBadRequest());
    }
    @Test void loginWorksAndUnknownOrWrongCredentialsShareUnauthorizedResponse() throws Exception {
        String email = email();
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(signupBody(email, "StrongPassword123!"))).andExpect(status().isCreated());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody(email, "StrongPassword123!"))).andExpect(status().isOk()).andExpect(jsonPath("$.token").isString());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody(email, "WrongPassword123!"))).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.detail").value("Invalid email or password"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody(email(), "WrongPassword123!"))).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }
    @Test void expiredAndTamperedTokensAreRejected() throws Exception {
        mvc.perform(post("/api/protected-test").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
        String expired = token(UUID.randomUUID(), Instant.now().minusSeconds(120), Instant.now().minusSeconds(60), "FAN");
        mvc.perform(post("/api/protected-test").header("Authorization", "Bearer " + expired)).andExpect(status().isUnauthorized());
        String[] parts = expired.split("\\.");
        char firstSignature = parts[2].charAt(0);
        parts[2] = (firstSignature == 'A' ? "B" : "A") + parts[2].substring(1);
        String tampered = String.join(".", parts);
        mvc.perform(post("/api/protected-test").header("Authorization", "Bearer " + tampered)).andExpect(status().isUnauthorized());
    }
    @Test void anonymousAndFanAreBlockedWhileAdminSimulationPersistsDeliveryAndOutbox() throws Exception {
        mvc.perform(post("/api/matches/demo/simulate")).andExpect(status().isUnauthorized());
        String fanEmail = email();
        String fanToken = tokenFromSignup(fanEmail);
        mvc.perform(post("/api/matches/demo/simulate").header("Authorization", "Bearer " + fanToken)).andExpect(status().isForbidden());
        AppUser admin = users.saveAndFlush(new AppUser(email(), passwordEncoder.encode("StrongPassword123!"), "Test Admin", UserRole.ADMIN));
        String adminToken = token(admin);
        var response = mvc.perform(post("/api/matches/demo/simulate").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.matchId").value("demo"))
                .andExpect(jsonPath("$.seq").isNumber()).andReturn().getResponse().getContentAsString();
        Number sequence = com.jayway.jsonpath.JsonPath.read(response, "$.seq");
        long seq = sequence.longValue();
        assertThat(seq).isPositive();
        assertThat(jdbc.queryForObject("select count(*) from delivery_record where match_id='demo' and seq=?", Integer.class, seq)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from match_event_outbox where match_id='demo' and seq=?", Integer.class, seq)).isEqualTo(1);
    }
    @Test void healthRemainsPublicAndOtherProtectedCallsRequireBearerToken() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk()).andExpect(content().string("{\"status\":\"ok\"}"));
        mvc.perform(post("/api/protected-test")).andExpect(status().isUnauthorized());
    }

    private String tokenFromSignup(String email) throws Exception {
        String json = mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(signupBody(email, "StrongPassword123!"))).andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(json, "$.token");
    }
    private String token(AppUser user) {
        Instant now = Instant.now();
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().issuer("krikbuzz-live").audience(List.of("krikbuzz-live-client")).subject(user.getId().toString())
                        .issuedAt(now).expiresAt(now.plusSeconds(600)).claim("role", user.getRole().name()).build())).getTokenValue();
    }
    private String token(UUID subject, Instant issued, Instant expires, String role) {
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), JwtClaimsSet.builder()
                .issuer("krikbuzz-live").audience(List.of("krikbuzz-live-client")).subject(subject.toString())
                .issuedAt(issued).expiresAt(expires).claim("role", role).build())).getTokenValue();
    }
    private String email() { return "fan-" + UUID.randomUUID() + "@example.com"; }
    private String signupBody(String email, String password) { return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"name\":\"Fan\"}"; }
    private String loginBody(String email, String password) { return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"; }
}
