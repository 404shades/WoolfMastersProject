package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.dtos.LoginRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.SignUpRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorSignUpRequestDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidRefreshTokenException;
import scaler.project.ecommercemasterbackendproject.exceptions.UserAlreadyExistsException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorProfileAlreadyExistsException;
import scaler.project.ecommercemasterbackendproject.models.Role;
import scaler.project.ecommercemasterbackendproject.models.RoleName;
import scaler.project.ecommercemasterbackendproject.models.User;
import scaler.project.ecommercemasterbackendproject.repositories.RoleRepository;
import scaler.project.ecommercemasterbackendproject.repositories.UserRepository;

@Service
public class SelfAuthService implements AuthService {
    UserRepository userRepository;
    RoleRepository roleRepository;
    PasswordEncoder passwordEncoder;
    AuthenticationManager authenticationManager;
    UserDetailsService userDetailsService;
    TokenService tokenService;
    RefreshTokenService refreshTokenService;
    CustomerProfileService customerProfileService;
    VendorProfileService vendorProfileService;

    public SelfAuthService(UserRepository userRepository,
                           RoleRepository roleRepository,
                           PasswordEncoder passwordEncoder,
                           AuthenticationManager authenticationManager,
                           UserDetailsService userDetailsService,
                           TokenService tokenService,
                           RefreshTokenService refreshTokenService,
                           CustomerProfileService customerProfileService,
                           VendorProfileService vendorProfileService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.tokenService = tokenService;
        this.refreshTokenService = refreshTokenService;
        this.customerProfileService = customerProfileService;
        this.vendorProfileService = vendorProfileService;
    }

    @Override
    @Transactional
    public UserResponseDTO signUp(SignUpRequestDTO signUpRequest) throws UserAlreadyExistsException {
        return UserResponseDTO.from(createCustomer(signUpRequest));
    }

    // checked exceptions don't roll back by default, without rollbackFor we could
    // be left with a user who has no vendor profile
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserResponseDTO signUpVendor(VendorSignUpRequestDTO signUpRequest) throws UserAlreadyExistsException, VendorProfileAlreadyExistsException {
        User user = createCustomer(signUpRequest);
        vendorProfileService.apply(user.getEmail(), signUpRequest.getVendorProfile());
        return UserResponseDTO.from(user);
    }

    @Override
    @Transactional
    public LoginResponseDTO login(LoginRequestDTO loginRequest) {
        // throws BadCredentialsException if email or password is wrong
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizeEmail(loginRequest.getEmail()), loginRequest.getPassword())
        );
        UserDetails userDetails = (UserDetails) authentication.getPrincipal();
        User user = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new UsernameNotFoundException("No user found with email " + userDetails.getUsername()));
        return buildLoginResponse(user, userDetails);
    }

    // rotation: the old refresh token stops working and the client gets a new pair
    @Override
    @Transactional
    public LoginResponseDTO refresh(String refreshToken) throws InvalidRefreshTokenException {
        User user = refreshTokenService.consumeRefreshToken(refreshToken);
        return buildLoginResponse(user, userDetailsService.loadUserByUsername(user.getEmail()));
    }

    @Override
    public void logout(String refreshToken) {
        refreshTokenService.revokeRefreshToken(refreshToken);
    }

    // every account can shop, so a vendor is also a customer
    private User createCustomer(SignUpRequestDTO signUpRequest) throws UserAlreadyExistsException {
        String email = normalizeEmail(signUpRequest.getEmail());
        if (userRepository.existsByEmail(email)) {
            throw new UserAlreadyExistsException(email);
        }

        Role role = roleRepository.findByName(RoleName.CUSTOMER)
                .orElseThrow(() -> new IllegalStateException("Role CUSTOMER is missing in db"));

        User user = new User();
        user.setName(signUpRequest.getName());
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(signUpRequest.getPassword()));
        user.getRoles().add(role);
        User savedUser = userRepository.save(user);
        customerProfileService.createProfile(savedUser);
        return savedUser;
    }

    private LoginResponseDTO buildLoginResponse(User user, UserDetails userDetails) {
        LoginResponseDTO loginResponse = new LoginResponseDTO();
        loginResponse.setAccessToken(tokenService.generateToken(userDetails));
        loginResponse.setRefreshToken(refreshTokenService.createRefreshToken(user));
        loginResponse.setTokenType("Bearer");
        loginResponse.setExpiresInMs(tokenService.getExpirationMs());
        return loginResponse;
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase();
    }
}
