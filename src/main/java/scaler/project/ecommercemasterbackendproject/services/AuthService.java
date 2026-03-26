package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.dtos.LoginRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.SignUpRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.Auth0UserDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorSignUpRequestDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidLoginCodeException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidRefreshTokenException;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.exceptions.UserAlreadyExistsException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorProfileAlreadyExistsException;

public interface AuthService {

    public UserResponseDTO signUp(SignUpRequestDTO signUpRequest) throws UserAlreadyExistsException;
    public UserResponseDTO signUpVendor(VendorSignUpRequestDTO signUpRequest) throws UserAlreadyExistsException, VendorProfileAlreadyExistsException;
    public LoginResponseDTO login(LoginRequestDTO loginRequest);
    public LoginResponseDTO refresh(String refreshToken) throws InvalidRefreshTokenException;
    public void logout(String refreshToken);
    public String loginWithSocial(Auth0UserDTO socialUser) throws Auth0LoginException;
    public void signUpCustomerWithAuth0(SignUpRequestDTO signUpRequest) throws UserAlreadyExistsException, Auth0LoginException;
    public LoginResponseDTO loginCustomerWithAuth0(LoginRequestDTO loginRequest, String clientIp) throws Auth0LoginException;
    public LoginResponseDTO exchangeLoginCode(String code) throws InvalidLoginCodeException;

}
