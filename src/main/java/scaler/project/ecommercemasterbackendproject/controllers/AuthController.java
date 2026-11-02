package scaler.project.ecommercemasterbackendproject.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Auth")
public class AuthController {
    AuthService authService;

    AuthController(AuthService authService) {
        this.authService = authService;
    }

    @Operation(summary = "Sign up with email and password (local account)")
    @ApiResponse(responseCode = "201", description = "Account created", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "An account with this email already exists")
    @PostMapping("/signup")
    public ResponseEntity<UserResponseDTO> signUp(@Valid @RequestBody SignUpRequestDTO signUpRequest)
            throws UserAlreadyExistsException {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.signUp(signUpRequest));
    }

    @Operation(summary = "Sign up as a seller", description = "The seller can log in at once, but can only add products after an admin approves them.")
    @ApiResponse(responseCode = "201", description = "Seller account created, waiting for approval", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "An account with this email already exists")
    @PostMapping("/signup/vendor")
    public ResponseEntity<UserResponseDTO> signUpVendor(@Valid @RequestBody VendorSignUpRequestDTO signUpRequest)
            throws UserAlreadyExistsException, VendorProfileAlreadyExistsException {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.signUpVendor(signUpRequest));
    }

    @Operation(summary = "Log in as admin or seller", description = "Returns an access token (short lived) and a refresh token.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "401", description = "Wrong email or password")
    @PostMapping("/login")
    public LoginResponseDTO login(@Valid @RequestBody LoginRequestDTO loginRequest) {
        return authService.login(loginRequest);
    }

    @Operation(summary = "Get a new access token", description = "The refresh token is used up and a new one is returned with the access token.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "401", description = "Refresh token unknown, expired or already used")
    @PostMapping("/refresh")
    public LoginResponseDTO refresh(@Valid @RequestBody RefreshTokenRequestDTO refreshRequest)
            throws InvalidRefreshTokenException {
        return authService.refresh(refreshRequest.getRefreshToken());
    }

    // customer email/password accounts are kept at auth0, auth0 sends the verification email
    @Operation(summary = "Customer sign up with email and password", description = "The account is kept at Auth0. The customer has to confirm the email Auth0 sends before the first login.")
    @ApiResponse(responseCode = "201", description = "Account created, confirmation email sent", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "An account with this email already exists")
    @PostMapping("/customer/signup")
    public ResponseEntity<CustomerSignUpResponseDTO> signUpCustomer(@Valid @RequestBody SignUpRequestDTO signUpRequest)
            throws UserAlreadyExistsException, Auth0LoginException {
        authService.signUpCustomerWithAuth0(signUpRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(CustomerSignUpResponseDTO.verificationSent(signUpRequest.getEmail()));
    }

    @Operation(summary = "Customer login with email and password")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "401", description = "Wrong email or password")
    @ApiResponse(responseCode = "403", description = "Email not confirmed yet")
    @ApiResponse(responseCode = "429", description = "Too many failed tries, blocked for a while")
    @PostMapping("/customer/login")
    public LoginResponseDTO loginCustomer(@Valid @RequestBody LoginRequestDTO loginRequest, HttpServletRequest request)
            throws Auth0LoginException {
        // the real customer ip, auth0 uses it for brute force protection.
        // behind a proxy or load balancer this needs server.forward-headers-strategy=native
        return authService.loginCustomerWithAuth0(loginRequest, request.getRemoteAddr());
    }

    // last step of google login: the frontend sends the one time code from the redirect url.
    // starting the login is GET /auth/customer/oauth2/authorization/google, handled by spring security
    @Operation(summary = "Exchange the Google login code for tokens", description = "After Google login the browser comes back with a one-time `code`. The app's own result page (/auth/login-result.html) makes this call itself, a frontend sends the code here. A code works once and only for a short time.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "401", description = "Code unknown, expired or already used")
    @PostMapping("/customer/token")
    public LoginResponseDTO exchangeLoginCode(@Valid @RequestBody LoginCodeRequestDTO loginCodeRequest)
            throws InvalidLoginCodeException {
        return authService.exchangeLoginCode(loginCodeRequest.getCode());
    }

    @Operation(summary = "Log out", description = "Revokes the refresh token, so it can't be used again.")
    @ApiResponse(responseCode = "204", description = "Logged out")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequestDTO logoutRequest) {
        authService.logout(logoutRequest.getRefreshToken());
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
