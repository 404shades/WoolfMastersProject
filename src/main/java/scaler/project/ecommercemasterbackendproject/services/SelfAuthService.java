package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.http.HttpStatus;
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
import scaler.project.ecommercemasterbackendproject.dtos.Auth0UserDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorSignUpRequestDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidLoginCodeException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidRefreshTokenException;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.exceptions.UserAlreadyExistsException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorProfileAlreadyExistsException;
import scaler.project.ecommercemasterbackendproject.models.AuthProvider;
import scaler.project.ecommercemasterbackendproject.models.LoginCodePurpose;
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
    LoginCodeService loginCodeService;
    Auth0Service auth0Service;

    public SelfAuthService(UserRepository userRepository,
                           RoleRepository roleRepository,
                           PasswordEncoder passwordEncoder,
                           AuthenticationManager authenticationManager,
                           UserDetailsService userDetailsService,
                           TokenService tokenService,
                           RefreshTokenService refreshTokenService,
                           CustomerProfileService customerProfileService,
                           VendorProfileService vendorProfileService,
                           LoginCodeService loginCodeService,
                           Auth0Service auth0Service) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.tokenService = tokenService;
        this.refreshTokenService = refreshTokenService;
        this.customerProfileService = customerProfileService;
        this.vendorProfileService = vendorProfileService;
        this.loginCodeService = loginCodeService;
        this.auth0Service = auth0Service;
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

    // called after auth0 has confirmed the google login. we return a one time code and
    // not the tokens, the browser is redirected with it (see SocialLoginSuccessHandler)
    @Override
    @Transactional(rollbackFor = Exception.class)
    public String loginWithSocial(Auth0UserDTO socialUser) throws Auth0LoginException {
        return loginCodeService.createCode(findOrCreateAuth0Customer(socialUser), LoginCodePurpose.LOGIN);
    }

    // the account is only created at auth0 here. our user is made on the first login,
    // because auth0 has to say the email is verified first
    @Override
    public void signUpCustomerWithAuth0(SignUpRequestDTO signUpRequest) throws UserAlreadyExistsException, Auth0LoginException {
        String email = normalizeEmail(signUpRequest.getEmail());
        // vendors, admins and google customers live here and not in auth0's email database,
        // so auth0 can't tell us about them
        if (userRepository.existsByEmail(email)) {
            throw new UserAlreadyExistsException(email);
        }
        auth0Service.signUp(signUpRequest.getName(), email, signUpRequest.getPassword());
    }

    // auth0 checks the password, after that it is the same as google login. here the client
    // called us directly, so the tokens go back in the response and no one time code is needed.
    // the auth0 call happens inside the transaction, ok for now but it keeps a db connection
    // busy for that time. if logins get slow under load, move the call out of it
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginResponseDTO loginCustomerWithAuth0(LoginRequestDTO loginRequest, String clientIp) throws Auth0LoginException {
        Auth0UserDTO auth0User = auth0Service.loginWithPassword(
                normalizeEmail(loginRequest.getEmail()), loginRequest.getPassword(), clientIp);
        User user = findOrCreateAuth0Customer(auth0User);
        return buildLoginResponse(user, userDetailsService.loadUserByUsername(user.getEmail()));
    }

    @Override
    @Transactional
    public LoginResponseDTO exchangeLoginCode(String code) throws InvalidLoginCodeException {
        User user = loginCodeService.consumeCode(code, LoginCodePurpose.LOGIN);
        return buildLoginResponse(user, userDetailsService.loadUserByUsername(user.getEmail()));
    }

    // first time we create a customer, after that the same account is found by its auth0 sub
    private User findOrCreateAuth0Customer(Auth0UserDTO auth0User) throws Auth0LoginException {
        User user = userRepository.findByAuth0Sub(auth0User.getSubject()).orElse(null);

        if (user == null) {
            // without a verified email anyone could sign up with someone else's email
            if (auth0User.getEmail() == null || !auth0User.isEmailVerified()) {
                throw new Auth0LoginException("email_not_verified", HttpStatus.FORBIDDEN,
                        "Email is not verified, open the link we sent to your email and login again");
            }
            String email = normalizeEmail(auth0User.getEmail());
            // we don't join it with the existing account, else whoever controls the auth0 account
            // could log in as a vendor or admin who has the same email
            if (userRepository.existsByEmail(email)) {
                throw new Auth0LoginException("account_exists", HttpStatus.CONFLICT,
                        "An account with this email already exists, login with that account");
            }
            String name = auth0User.getName() == null || auth0User.getName().isBlank() ? email : auth0User.getName();
            user = createAuth0Customer(name, email, auth0User.getSubject());
        }

        if (!user.isEnabled()) {
            throw new Auth0LoginException("account_disabled", HttpStatus.FORBIDDEN, "This account is disabled");
        }
        return user;
    }

    // every account can shop, so a vendor is also a customer
    private User createCustomer(SignUpRequestDTO signUpRequest) throws UserAlreadyExistsException {
        String email = normalizeEmail(signUpRequest.getEmail());
        if (userRepository.existsByEmail(email)) {
            throw new UserAlreadyExistsException(email);
        }

        User user = new User();
        user.setName(signUpRequest.getName());
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(signUpRequest.getPassword()));
        return saveAsCustomer(user);
    }

    // auth0 login only ever gives CUSTOMER, an auth0 account can't become admin from here
    private User createAuth0Customer(String name, String email, String auth0Sub) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setAuthProvider(AuthProvider.AUTH0);
        user.setAuth0Sub(auth0Sub);
        return saveAsCustomer(user);
    }

    private User saveAsCustomer(User user) {
        Role role = roleRepository.findByName(RoleName.CUSTOMER)
                .orElseThrow(() -> new IllegalStateException("Role CUSTOMER is missing in db"));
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
