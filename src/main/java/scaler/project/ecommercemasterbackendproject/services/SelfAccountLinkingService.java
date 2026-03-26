package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.dtos.Auth0UserDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LinkedAccountsResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LoginRequestDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidLoginCodeException;
import scaler.project.ecommercemasterbackendproject.models.AuthProvider;
import scaler.project.ecommercemasterbackendproject.models.LoginCodePurpose;
import scaler.project.ecommercemasterbackendproject.models.User;
import scaler.project.ecommercemasterbackendproject.repositories.UserRepository;

// a customer who is logged in (primary account) proves they also own a second auth0 account
// by logging in with it. only then auth0 joins them, so any of the two logins opens the same
// account. it is never done automatically by email, that would let anyone who controls an
// account with the same email take over this one
@Service
public class SelfAccountLinkingService implements AccountLinkingService {
    UserRepository userRepository;
    Auth0Service auth0Service;
    LoginCodeService loginCodeService;

    public SelfAccountLinkingService(UserRepository userRepository,
                                     Auth0Service auth0Service,
                                     LoginCodeService loginCodeService) {
        this.userRepository = userRepository;
        this.auth0Service = auth0Service;
        this.loginCodeService = loginCodeService;
    }

    // google login is a browser redirect without our jwt, so the logged in customer gets a
    // short lived ticket that goes along with the redirect and tells us whose account it is
    @Override
    @Transactional
    public String startGoogleLink(String currentEmail) throws Auth0LoginException {
        User primary = findAuth0User(currentEmail);
        return loginCodeService.createCode(primary, LoginCodePurpose.LINK_ACCOUNT);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LinkedAccountsResponseDTO linkGoogle(String linkTicket, Auth0UserDTO googleUser)
            throws Auth0LoginException, InvalidLoginCodeException {
        User primary = loginCodeService.consumeCode(linkTicket, LoginCodePurpose.LINK_ACCOUNT);
        return link(primary, googleUser);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LinkedAccountsResponseDTO linkEmailAccount(String currentEmail, LoginRequestDTO emailLogin, String clientIp)
            throws Auth0LoginException {
        User primary = findAuth0User(currentEmail);
        Auth0UserDTO secondary = auth0Service.loginWithPassword(
                emailLogin.getEmail().trim().toLowerCase(), emailLogin.getPassword(), clientIp);
        return link(primary, secondary);
    }

    private LinkedAccountsResponseDTO link(User primary, Auth0UserDTO secondary) throws Auth0LoginException {
        if (primary.getAuthProvider() != AuthProvider.AUTH0) {
            throw new Auth0LoginException("local_account", HttpStatus.FORBIDDEN,
                    "Only customer accounts that log in through auth0 can be linked");
        }
        if (!secondary.isEmailVerified()) {
            throw new Auth0LoginException("email_not_verified", HttpStatus.FORBIDDEN,
                    "Verify the email of the other account first");
        }
        // after linking auth0 gives the primary's sub for both logins, so this means "already done"
        if (primary.getAuth0Sub().equals(secondary.getSubject())) {
            throw new Auth0LoginException("already_linked", HttpStatus.CONFLICT, "These accounts are already linked");
        }
        // the other login already has its own account here, with its own profile (and later orders).
        // linking would leave that account unreachable, so for now we don't allow it
        if (userRepository.findByAuth0Sub(secondary.getSubject()).isPresent()) {
            throw new Auth0LoginException("account_in_use", HttpStatus.CONFLICT,
                    "That login already has its own account here and can't be linked");
        }
        return LinkedAccountsResponseDTO.of(auth0Service.linkAccount(primary.getAuth0Sub(), secondary.getIdToken()));
    }

    private User findAuth0User(String email) throws Auth0LoginException {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("No user found with email " + email));
        if (user.getAuthProvider() != AuthProvider.AUTH0) {
            throw new Auth0LoginException("local_account", HttpStatus.FORBIDDEN,
                    "Only customer accounts that log in through auth0 can be linked");
        }
        return user;
    }
}
