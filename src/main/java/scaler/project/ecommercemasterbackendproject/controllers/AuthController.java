package scaler.project.ecommercemasterbackendproject.controllers;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import scaler.project.ecommercemasterbackendproject.dtos.CustomerSignUpResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LoginCodeRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LoginRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.RefreshTokenRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.SignUpRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorSignUpRequestDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidLoginCodeException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidRefreshTokenException;
import scaler.project.ecommercemasterbackendproject.exceptions.UserAlreadyExistsException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorProfileAlreadyExistsException;
import scaler.project.ecommercemasterbackendproject.services.AuthService;

@RestController()
@RequestMapping("/auth")
public class AuthController {
    AuthService authService;

    AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/signup")
    public ResponseEntity<UserResponseDTO> signUp(@Valid @RequestBody SignUpRequestDTO signUpRequest)
            throws UserAlreadyExistsException {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.signUp(signUpRequest));
    }

    @PostMapping("/signup/vendor")
    public ResponseEntity<UserResponseDTO> signUpVendor(@Valid @RequestBody VendorSignUpRequestDTO signUpRequest)
            throws UserAlreadyExistsException, VendorProfileAlreadyExistsException {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.signUpVendor(signUpRequest));
    }

    @PostMapping("/login")
    public LoginResponseDTO login(@Valid @RequestBody LoginRequestDTO loginRequest) {
        return authService.login(loginRequest);
    }

    @PostMapping("/refresh")
    public LoginResponseDTO refresh(@Valid @RequestBody RefreshTokenRequestDTO refreshRequest)
            throws InvalidRefreshTokenException {
        return authService.refresh(refreshRequest.getRefreshToken());
    }

    // customer email/password accounts are kept at auth0, auth0 sends the verification email
    @PostMapping("/customer/signup")
    public ResponseEntity<CustomerSignUpResponseDTO> signUpCustomer(@Valid @RequestBody SignUpRequestDTO signUpRequest)
            throws UserAlreadyExistsException, Auth0LoginException {
        authService.signUpCustomerWithAuth0(signUpRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(CustomerSignUpResponseDTO.verificationSent(signUpRequest.getEmail()));
    }

    @PostMapping("/customer/login")
    public LoginResponseDTO loginCustomer(@Valid @RequestBody LoginRequestDTO loginRequest, HttpServletRequest request)
            throws Auth0LoginException {
        // the real customer ip, auth0 uses it for brute force protection.
        // behind a proxy or load balancer this needs server.forward-headers-strategy=native
        return authService.loginCustomerWithAuth0(loginRequest, request.getRemoteAddr());
    }

    // last step of google login: the frontend sends the one time code from the redirect url.
    // starting the login is GET /auth/customer/oauth2/authorization/google, handled by spring security
    @PostMapping("/customer/token")
    public LoginResponseDTO exchangeLoginCode(@Valid @RequestBody LoginCodeRequestDTO loginCodeRequest)
            throws InvalidLoginCodeException {
        return authService.exchangeLoginCode(loginCodeRequest.getCode());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequestDTO logoutRequest) {
        authService.logout(logoutRequest.getRefreshToken());
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
