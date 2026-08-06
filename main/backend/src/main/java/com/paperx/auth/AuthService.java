package com.paperx.auth;

import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
public class AuthService {
    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JdbcTemplate jdbcTemplate;

    public AuthService(
            UserAccountRepository userAccountRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            JdbcTemplate jdbcTemplate
    ) {
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public LoginResponse login(LoginRequest request) {
        UserAccount user = userAccountRepository.findByUsername(request.username())
                .filter(UserAccount::enabled)
                .filter(found -> passwordEncoder.matches(request.password(), found.passwordHash()))
                .orElseThrow(InvalidCredentialsException::new);

        String refreshTokenId = UUID.randomUUID().toString();
        jdbcTemplate.update(
                "insert into login_sessions (user_id, token_id, expires_at, revoked) values (?, ?, ?, false)",
                user.id(),
                refreshTokenId,
                Timestamp.from(Instant.now().plus(7, ChronoUnit.DAYS))
        );

        return new LoginResponse(
                jwtService.createAccessToken(user),
                jwtService.createRefreshToken(user, refreshTokenId),
                new UserProfileResponse(user.id(), user.username(), user.roles(), user.paidEnabled(), user.whitelistEnabled())
        );
    }

    public LoginResponse refresh(RefreshTokenRequest request) {
        JwtClaims claims = jwtService.parseRefreshToken(request.refreshToken())
                .orElseThrow(AuthTokenInvalidException::new);
        UserAccount user = userAccountRepository.findByUsername(claims.username())
                .filter(UserAccount::enabled)
                .orElseThrow(AuthTokenInvalidException::new);
        Integer sessionCount = jdbcTemplate.queryForObject(
                """
                        select count(*)
                        from login_sessions
                        where user_id = ?
                          and token_id = ?
                          and revoked = false
                          and expires_at > current_timestamp
                        """,
                Integer.class,
                user.id(),
                claims.tokenId()
        );
        if (sessionCount == null || sessionCount == 0) {
            throw new AuthTokenInvalidException();
        }

        return new LoginResponse(
                jwtService.createAccessToken(user),
                request.refreshToken(),
                new UserProfileResponse(user.id(), user.username(), user.roles(), user.paidEnabled(), user.whitelistEnabled())
        );
    }
}
