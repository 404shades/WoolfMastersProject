package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidRefreshTokenException;
import scaler.project.ecommercemasterbackendproject.models.RefreshToken;
import scaler.project.ecommercemasterbackendproject.models.User;
import scaler.project.ecommercemasterbackendproject.repositories.RefreshTokenRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class SelfRefreshTokenService implements RefreshTokenService {
    private static final int TOKEN_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();

    RefreshTokenRepository refreshTokenRepository;
    long refreshExpirationMs;

    public SelfRefreshTokenService(RefreshTokenRepository refreshTokenRepository,
                                   @Value("${jwt.refresh-expiration-ms}") long refreshExpirationMs) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    // the plain token goes to the client once, only its hash is saved
    @Override
    public String createRefreshToken(User user) {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String plainToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setUser(user);
        refreshToken.setTokenHash(hash(plainToken));
        refreshToken.setExpiresAt(LocalDateTime.now().plus(refreshExpirationMs, ChronoUnit.MILLIS));
        refreshTokenRepository.save(refreshToken);
        return plainToken;
    }

    // Each refresh token works only once. If a used token comes again, either it was stolen
    // or the thief used it first, so we can't trust any token of this user and revoke them all.
    // InvalidRefreshTokenException is a checked exception, so @Transactional still commits this revoke.
    @Override
    @Transactional
    public User consumeRefreshToken(String refreshToken) throws InvalidRefreshTokenException {
        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash(refreshToken))
                .orElseThrow(InvalidRefreshTokenException::new);

        if (stored.isRevoked()) {
            refreshTokenRepository.revokeAllByUserId(stored.getUser().getSysId());
            throw new InvalidRefreshTokenException();
        }
        if (stored.getExpiresAt().isBefore(LocalDateTime.now()) || !stored.getUser().isEnabled()) {
            throw new InvalidRefreshTokenException();
        }

        stored.setRevoked(true);
        return stored.getUser();
    }

    // an unknown token is ignored, logout should not tell the caller if a token existed
    @Override
    @Transactional
    public void revokeRefreshToken(String refreshToken) {
        refreshTokenRepository.findByTokenHash(hash(refreshToken))
                .ifPresent(stored -> stored.setRevoked(true));
    }

    // sha-256 and not bcrypt: the token is already long and random, and we have to search by this value
    private String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
