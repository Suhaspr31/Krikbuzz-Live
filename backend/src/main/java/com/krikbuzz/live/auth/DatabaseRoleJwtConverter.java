package com.krikbuzz.live.auth;
import com.krikbuzz.live.domain.AppUser;
import com.krikbuzz.live.persistence.AppUserRepository;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import java.util.List;
import java.util.UUID;
public class DatabaseRoleJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    private final AppUserRepository users;
    public DatabaseRoleJwtConverter(AppUserRepository users) { this.users = users; }
    @Override public AbstractAuthenticationToken convert(Jwt jwt) {
        try {
            AppUser user = users.findById(UUID.fromString(jwt.getSubject())).orElseThrow(() -> new BadCredentialsException("Unknown token subject"));
            return new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())), user.getId().toString());
        } catch (IllegalArgumentException invalidSubject) { throw new BadCredentialsException("Invalid token subject", invalidSubject); }
    }
}
