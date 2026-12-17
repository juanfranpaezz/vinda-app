package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.security.CompanyRoleEntry;
import com.vinda.vinda.model.enums.AccountRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

@Slf4j
@Service
public class JwtService {

    private static final int MIN_SECRET_KEY_LENGTH = 32; // 256 bits minimum
    private static final String TOKEN_ISSUER = "vinda.app";
    private static final String TOKEN_AUDIENCE = "vinda-api";

    /** Known dev/test JWT secrets that must never be used in production. */
    private static final Set<String> KNOWN_DEV_SECRETS = Set.of(
        "dev-secret-key-min-32-chars-required-change-this-in-prod",
        "dev-jwt-secret",
        "secret",
        "changeme",
        "default"
    );

    @Value("${jwt.secret:}")
    private String secretKey;

    @Autowired
    private Environment environment;

    @Value("${jwt.expiration:3600000}") // 1 hora por defecto
    private Long expiration;

    @Value("${jwt.refresh-expiration:604800000}") // 7 días por defecto
    private Long refreshExpiration;

    /**
     * Validates that the JWT secret key meets security requirements.
     * Throws exception if secret is weak or missing.
     */
    @PostConstruct
    public void validateSecretKey() {
        if (secretKey == null || secretKey.trim().isEmpty()) {
            throw new com.vinda.vinda.exception.ConfigurationException(
                "JWT", "JWT_SECRET",
                "JWT secret key is required. Set JWT_SECRET environment variable. " +
                "Generate a strong secret using: openssl rand -base64 32"
            );
        }
        
        if (secretKey.length() < MIN_SECRET_KEY_LENGTH) {
            throw new com.vinda.vinda.exception.ConfigurationException(
                "JWT", "JWT_SECRET",
                String.format(
                    "JWT secret key must be at least %d characters (256 bits) for security. " +
                    "Current length: %d. Generate a strong secret using: openssl rand -base64 32",
                    MIN_SECRET_KEY_LENGTH,
                    secretKey.length()
                )
            );
        }

        // HC-02: Reject known dev defaults in production to prevent accidental insecure deployments
        boolean isProduction = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (isProduction && KNOWN_DEV_SECRETS.contains(secretKey.trim())) {
            throw new com.vinda.vinda.exception.ConfigurationException(
                "JWT", "JWT_SECRET",
                "JWT secret is a known dev default and cannot be used in production. " +
                "Generate a strong secret using: openssl rand -base64 32"
            );
        }
        if (isProduction && KNOWN_DEV_SECRETS.stream().anyMatch(secretKey::contains)) {
            throw new com.vinda.vinda.exception.ConfigurationException(
                "JWT", "JWT_SECRET",
                "JWT secret contains a known dev substring and cannot be used in production. " +
                "Generate a strong secret using: openssl rand -base64 32"
            );
        }

        log.info("JWT secret key validated successfully (length: {})", secretKey.length());
    }

    private SecretKey getSigningKey() {
        byte[] keyBytes = secretKey.getBytes(StandardCharsets.UTF_8);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String extractEmail(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public Long extractUserId(String token) {
        Claims claims = extractAllClaims(token);
        return claims.get("userId", Long.class);
    }

    /**
     * Refactor 2026-04-27 Fase 4: el JWT ya no lleva el claim {@code role} (5 valores).
     * Reemplazado por {@code accountRole} (USER/ADMIN). Este método queda como compat
     * temporal — devuelve null si el JWT es nuevo (sin claim {@code role}).
     */
    @Deprecated
    public String extractRole(String token) {
        Claims claims = extractAllClaims(token);
        return claims.get("role", String.class);
    }

    /**
     * Extrae el rol global de la cuenta (AccountRole.USER o AccountRole.ADMIN).
     * Refactor 2026-04-27 Fase 4: nuevo claim {@code accountRole}.
     */
    public String extractAccountRole(String token) {
        Claims claims = extractAllClaims(token);
        return claims.get("accountRole", String.class);
    }

    /**
     * Extrae los roles intra-empresa del usuario embebidos en el JWT.
     * Refactor 2026-04-27 Fase 4: nuevo claim {@code companies[]}.
     *
     * Si el claim no está presente (JWT viejo), devuelve lista vacía. Esto evita NPE
     * pero aísla al usuario de cualquier endpoint que requiera role intra-empresa →
     * efectivamente forzando re-login (Decisión 2 del refactor: forced re-login global).
     */
    @SuppressWarnings("unchecked")
    public List<CompanyRoleEntry> extractCompanies(String token) {
        Claims claims = extractAllClaims(token);
        Object raw = claims.get("companies");
        if (!(raw instanceof List<?> rawList)) {
            return List.of();
        }
        List<CompanyRoleEntry> result = new ArrayList<>(rawList.size());
        for (Object item : rawList) {
            if (item instanceof Map<?, ?> map) {
                Object companyIdObj = map.get("companyId");
                Object roleObj = map.get("role");
                if (companyIdObj == null || roleObj == null) {
                    continue;
                }
                Long companyId = (companyIdObj instanceof Number n) ? n.longValue() : Long.parseLong(companyIdObj.toString());
                result.add(new CompanyRoleEntry(companyId, roleObj.toString()));
            }
        }
        return result;
    }

    public Long extractProfileId(String token) {
        Claims claims = extractAllClaims(token);
        return claims.get("profileId", Long.class);
    }

    public Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    /**
     * Get expiration time in milliseconds from token.
     * Used for blacklisting tokens.
     */
    public long getExpirationTimeMillis(String token) {
        Date expiration = extractExpiration(token);
        return expiration != null ? expiration.getTime() : System.currentTimeMillis();
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    public Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .requireIssuer(TOKEN_ISSUER)
                .requireAudience(TOKEN_AUDIENCE)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private Boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    /**
     * Genera un JWT con el shape post-refactor (REFACTOR_ROLES_PLAN_2026-04-27 Fase 4):
     * claims {@code userId}, {@code accountRole} (USER/ADMIN), {@code companies[]}
     * (lista de {companyId, role}) y {@code profileId}.
     *
     * El claim viejo {@code role} (single string con 5 valores) DESAPARECE — es
     * incompatible con el modelo nuevo. Sesiones activas durante el deploy usan
     * forced re-login (revoca refresh tokens + frontend redirect on 401).
     */
    public String generateToken(Long userId, String email, AccountRole accountRole,
                                List<CompanyRoleEntry> companies, Long profileId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", userId);
        claims.put("accountRole", accountRole.name());
        claims.put("companies", companies != null ? companies : List.of());
        claims.put("profileId", profileId);
        return createToken(claims, email);
    }

    private String createToken(Map<String, Object> claims, String subject) {
        return Jwts.builder()
                .claims(claims)
                .subject(subject)
                .issuer(TOKEN_ISSUER)
                .audience().add(TOKEN_AUDIENCE).and()
                .issuedAt(new Date(System.currentTimeMillis()))
                .expiration(new Date(System.currentTimeMillis() + expiration))
                .signWith(getSigningKey())
                .compact();
    }

    public Boolean validateToken(String token, String email) {
        final String tokenEmail = extractEmail(token);
        return (tokenEmail.equals(email) && !isTokenExpired(token));
    }

    public String generateRefreshToken(Long userId, String email) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", userId);
        claims.put("type", "refresh");
        return createRefreshToken(claims, email);
    }

    private String createRefreshToken(Map<String, Object> claims, String subject) {
        return Jwts.builder()
                .claims(claims)
                .subject(subject)
                .issuer(TOKEN_ISSUER)
                .audience().add(TOKEN_AUDIENCE).and()
                .issuedAt(new Date(System.currentTimeMillis()))
                .expiration(new Date(System.currentTimeMillis() + refreshExpiration))
                .signWith(getSigningKey())
                .compact();
    }

    public Boolean validateRefreshToken(String token) {
        try {
            Claims claims = extractAllClaims(token);
            String type = claims.get("type", String.class);
            return "refresh".equals(type) && !isTokenExpired(token);
        } catch (Exception e) {
            return false;
        }
    }
}

