package com.krikbuzz.live.auth;
import com.krikbuzz.live.domain.AppUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.List;
@Service
public class JwtTokenService {
    private final JwtEncoder encoder;
    private final String issuer;
    private final String audience;
    private final long ttlSeconds;
    public JwtTokenService(JwtEncoder encoder, @Value("${security.jwt.issuer}") String issuer, @Value("${security.jwt.audience}") String audience, @Value("${security.jwt.ttl-seconds:900}") long ttlSeconds) {
        this.encoder = encoder; this.issuer = issuer; this.audience = audience; this.ttlSeconds = ttlSeconds;
    }
    public String issue(AppUser user) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject(user.getId().toString())
                .issuedAt(now).expiresAt(now.plusSeconds(ttlSeconds)).claim("role", user.getRole().name()).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
