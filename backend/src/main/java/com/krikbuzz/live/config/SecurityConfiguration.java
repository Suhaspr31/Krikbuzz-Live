package com.krikbuzz.live.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfiguration {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationConverter jwtAuthenticationConverter) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                // Stateless Bearer tokens are not ambient browser credentials, so CSRF tokens do not apply.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/ws", "/ws/chat").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/signup", "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/matches", "/api/matches/*", "/api/matches/*/balls").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/matches/*/chat", "/api/matches/*/prediction-window").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/matches/*/chat").hasAnyRole("FAN", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/matches/*/commentary").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/matches/*/ask").hasAnyRole("FAN", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/matches/*/predictions").hasRole("FAN")
                        .requestMatchers(HttpMethod.GET, "/api/matches/*/predictions/me").hasRole("FAN")
                        .requestMatchers(HttpMethod.GET, "/api/matches/*/leaderboard", "/api/matches/*/leaderboard/me").hasAnyRole("FAN", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/matches/*/simulate").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .oauth2ResourceServer(resource -> resource.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
                .build();
    }
}
