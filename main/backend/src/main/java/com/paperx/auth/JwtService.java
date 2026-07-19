package com.paperx.auth;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paperx.user.UserAccount;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class JwtService {
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();
    private final ObjectMapper objectMapper;
    private final byte[] secret;

    public JwtService(ObjectMapper objectMapper, @Value("${paperx.jwt.secret}") String secret) {
        this.objectMapper = objectMapper;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String createAccessToken(UserAccount user) {
        return createToken(user, "access", UUID.randomUUID().toString(), Duration.ofMinutes(30));
    }

    public String createRefreshToken(UserAccount user, String tokenId) {
        return createToken(user, "refresh", tokenId, Duration.ofDays(7));
    }

    public Optional<JwtClaims> parseAccessToken(String token) {
        return parse(token).filter(claims -> "access".equals(claims.type()));
    }

    public Optional<JwtClaims> parseRefreshToken(String token) {
        return parse(token).filter(claims -> "refresh".equals(claims.type()));
    }

    private Optional<JwtClaims> parse(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) {
                return Optional.empty();
            }
            String signedContent = parts[0] + "." + parts[1];
            if (!constantTimeEquals(parts[2], sign(signedContent))) {
                return Optional.empty();
            }
            Map<String, Object> payload = objectMapper.readValue(
                    URL_DECODER.decode(parts[1]),
                    new TypeReference<>() {
                    }
            );
            Instant expiresAt = Instant.ofEpochSecond(((Number) payload.get("exp")).longValue());
            if (expiresAt.isBefore(Instant.now())) {
                return Optional.empty();
            }
            @SuppressWarnings("unchecked")
            var roles = (java.util.List<String>) payload.get("roles");
            return Optional.of(new JwtClaims(
                    (String) payload.get("jti"),
                    ((Number) payload.get("uid")).longValue(),
                    (String) payload.get("sub"),
                    roles,
                    (String) payload.get("typ"),
                    expiresAt
            ));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    private String createToken(UserAccount user, String type, String tokenId, Duration ttl) {
        try {
            String header = encodeJson(Map.of("alg", "HS256", "typ", "JWT"));
            Instant expiresAt = Instant.now().plus(ttl);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("jti", tokenId);
            payload.put("sub", user.username());
            payload.put("uid", user.id());
            payload.put("roles", user.roles());
            payload.put("typ", type);
            payload.put("exp", expiresAt.getEpochSecond());
            String signedContent = header + "." + encodeJson(payload);
            return signedContent + "." + sign(signedContent);
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to create token.", exception);
        }
    }

    private String encodeJson(Object value) throws Exception {
        return URL_ENCODER.encodeToString(objectMapper.writeValueAsBytes(value));
    }

    private String sign(String signedContent) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret, "HmacSHA256"));
        return URL_ENCODER.encodeToString(mac.doFinal(signedContent.getBytes(StandardCharsets.UTF_8)));
    }

    private boolean constantTimeEquals(String left, String right) {
        return java.security.MessageDigest.isEqual(
                left.getBytes(StandardCharsets.UTF_8),
                right.getBytes(StandardCharsets.UTF_8)
        );
    }
}
