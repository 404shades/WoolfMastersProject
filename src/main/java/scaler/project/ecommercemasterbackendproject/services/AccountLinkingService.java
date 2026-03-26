package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.dtos.Auth0UserDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LoginRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LinkedAccountsResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidLoginCodeException;

public interface AccountLinkingService {

    public String startGoogleLink(String currentEmail) throws Auth0LoginException;
    public LinkedAccountsResponseDTO linkGoogle(String linkTicket, Auth0UserDTO googleUser) throws Auth0LoginException, InvalidLoginCodeException;
    public LinkedAccountsResponseDTO linkEmailAccount(String currentEmail, LoginRequestDTO emailLogin, String clientIp) throws Auth0LoginException;

}
