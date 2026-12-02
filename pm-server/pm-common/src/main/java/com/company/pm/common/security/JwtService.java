package com.company.pm.common.security;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.company.pm.common.config.AppProperties;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Set;
import java.util.UUID;

@Component
public class JwtService {

    private final Algorithm algorithm;
    private final AppProperties props;

    public JwtService(AppProperties props) {
        this.props = props;
        this.algorithm = Algorithm.HMAC256(props.getJwt().getSecret());
    }

    public String create(LoginUser user) {
        Instant now = Instant.now();
        Instant exp = now.plus(props.getJwt().getExpireMinutes(), ChronoUnit.MINUTES);
        return JWT.create()
                .withJWTId(UUID.randomUUID().toString())
                .withSubject(String.valueOf(user.getId()))
                .withClaim("username", user.getUsername())
                .withClaim("realName", user.getRealName())
                .withClaim("roles", String.join(",", user.getRoles()))
                .withClaim("perms", String.join(",", user.getPerms()))
                .withIssuedAt(Date.from(now))
                .withExpiresAt(Date.from(exp))
                .sign(algorithm);
    }

    public LoginUser parse(String token) {
        DecodedJWT jwt = JWT.require(algorithm).build().verify(token);
        LoginUser u = new LoginUser();
        u.setId(Long.valueOf(jwt.getSubject()));
        u.setUsername(jwt.getClaim("username").asString());
        u.setRealName(jwt.getClaim("realName").asString());
        u.setRoles(split(jwt.getClaim("roles").asString()));
        u.setPerms(split(jwt.getClaim("perms").asString()));
        return u;
    }

    private Set<String> split(String s) {
        if (s == null || s.isBlank()) {
            return Set.of();
        }
        return Set.of(s.split(","));
    }
}
