package com.company.pm.common.security;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.company.pm.common.base.DataScope;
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
        String deptScope = user.getDeptScope().stream()
                .map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
        return JWT.create()
                .withJWTId(UUID.randomUUID().toString())
                .withSubject(String.valueOf(user.getId()))
                .withClaim("username", user.getUsername())
                .withClaim("realName", user.getRealName())
                .withClaim("roles", String.join(",", user.getRoles()))
                .withClaim("perms", String.join(",", user.getPerms()))
                .withClaim("deptId", user.getDeptId())
                .withClaim("deptScope", deptScope)
                .withClaim("dataScope", user.getDataScope().name())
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
        u.setDeptId(jwt.getClaim("deptId").asLong());
        u.setDeptScope(splitIds(jwt.getClaim("deptScope").asString()));
        u.setDataScope(DataScope.of(jwt.getClaim("dataScope").asString()));
        return u;
    }

    private Set<Long> splitIds(String s) {
        if (s == null || s.isBlank()) {
            return Set.of();
        }
        Set<Long> ids = new java.util.LinkedHashSet<>();
        for (String part : s.split(",")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            try {
                ids.add(Long.valueOf(t));
            } catch (NumberFormatException ignore) {
                // 令牌里的脏数据直接跳过，不让它把整次请求打死
            }
        }
        return ids;
    }

    private Set<String> split(String s) {
        if (s == null || s.isBlank()) {
            return Set.of();
        }
        return Set.of(s.split(","));
    }
}
