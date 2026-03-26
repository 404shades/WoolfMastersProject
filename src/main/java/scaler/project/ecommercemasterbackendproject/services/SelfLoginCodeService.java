package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidLoginCodeException;
import scaler.project.ecommercemasterbackendproject.models.LoginCode;
import scaler.project.ecommercemasterbackendproject.models.LoginCodePurpose;
import scaler.project.ecommercemasterbackendproject.models.User;
import scaler.project.ecommercemasterbackendproject.repositories.LoginCodeRepository;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

@Service
public class SelfLoginCodeService implements LoginCodeService {
    LoginCodeRepository loginCodeRepository;
    long codeExpirationMs;

    public SelfLoginCodeService(LoginCodeRepository loginCodeRepository,
                                @Value("${social-login.code-expiration-ms}") long codeExpirationMs) {
        this.loginCodeRepository = loginCodeRepository;
        this.codeExpirationMs = codeExpirationMs;
    }

    @Override
    public String createCode(User user, LoginCodePurpose purpose) {
        String plainCode = SecureTokens.generate();

        LoginCode loginCode = new LoginCode();
        loginCode.setUser(user);
        loginCode.setPurpose(purpose);
        loginCode.setCodeHash(SecureTokens.hash(plainCode));
        loginCode.setExpiresAt(LocalDateTime.now().plus(codeExpirationMs, ChronoUnit.MILLIS));
        loginCodeRepository.save(loginCode);
        return plainCode;
    }

    @Override
    @Transactional
    public User consumeCode(String code, LoginCodePurpose purpose) throws InvalidLoginCodeException {
        LoginCode stored = loginCodeRepository.findByCodeHash(SecureTokens.hash(code))
                .orElseThrow(InvalidLoginCodeException::new);

        if (stored.isUsed()
                || stored.getPurpose() != purpose
                || stored.getExpiresAt().isBefore(LocalDateTime.now())
                || !stored.getUser().isEnabled()) {
            throw new InvalidLoginCodeException();
        }

        stored.setUsed(true);
        return stored.getUser();
    }
}
