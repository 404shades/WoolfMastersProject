package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.exceptions.InvalidRefreshTokenException;
import scaler.project.ecommercemasterbackendproject.models.User;

public interface RefreshTokenService {

    public String createRefreshToken(User user);
    public User consumeRefreshToken(String refreshToken) throws InvalidRefreshTokenException;
    public void revokeRefreshToken(String refreshToken);

}
