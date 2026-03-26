package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidRefreshTokenException;
import scaler.project.ecommercemasterbackendproject.models.RefreshToken;
import scaler.project.ecommercemasterbackendproject.models.User;
import scaler.project.ecommercemasterbackendproject.repositories.RefreshTokenRepository;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

@Service
public class SelfRefreshTokenService implements RefreshTokenService {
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
        String plainToken = SecureTokens.generate();

        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setUser(user);
        refreshToken.setTokenHash(SecureTokens.hash(plainToken));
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
        RefreshToken stored = refreshTokenRepository.findByTokenHash(SecureTokens.hash(refreshToken))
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
        refreshTokenRepository.findByTokenHash(SecureTokens.hash(refreshToken))
                .ifPresent(stored -> stored.setRevoked(true));
    }
}
