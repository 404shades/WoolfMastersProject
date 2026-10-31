package scaler.project.ecommercemasterbackendproject.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import scaler.project.ecommercemasterbackendproject.configs.OpenApiConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;
import scaler.project.ecommercemasterbackendproject.dtos.CustomerProfileRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.CustomerProfileResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.GoogleLinkStartResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LinkedAccountsResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LoginRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorProfileRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorProfileResponseDTO;
import scaler.project.ecommercemasterbackendproject.configs.Auth0ClientConfig;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.exceptions.ProfileNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorProfileAlreadyExistsException;
import scaler.project.ecommercemasterbackendproject.services.AccountLinkingService;
import scaler.project.ecommercemasterbackendproject.services.CustomerProfileService;
import scaler.project.ecommercemasterbackendproject.services.UserService;
import scaler.project.ecommercemasterbackendproject.services.VendorProfileService;

@RestController()
@RequestMapping("/users")
@Tag(name = "Users")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
public class UserController {
    UserService userService;
    CustomerProfileService customerProfileService;
    VendorProfileService vendorProfileService;
    AccountLinkingService accountLinkingService;
    long linkTicketExpirationMs;

    UserController(UserService userService,
                   CustomerProfileService customerProfileService,
                   VendorProfileService vendorProfileService,
                   AccountLinkingService accountLinkingService,
                   @Value("${social-login.code-expiration-ms}") long linkTicketExpirationMs) {
        this.userService = userService;
        this.customerProfileService = customerProfileService;
        this.vendorProfileService = vendorProfileService;
        this.accountLinkingService = accountLinkingService;
        this.linkTicketExpirationMs = linkTicketExpirationMs;
    }

    // logged in user, whatever role they have
    @Operation(summary = "Who am I")
    @GetMapping("/me")
    public UserResponseDTO getCurrentUser(@AuthenticationPrincipal UserDetails userDetails) {
        return userService.getUserByEmail(userDetails.getUsername());
    }

    @Operation(summary = "See my customer profile (phone, default address)")
    @GetMapping("/me/customer-profile")
    public CustomerProfileResponseDTO getCustomerProfile(@AuthenticationPrincipal UserDetails userDetails)
            throws ProfileNotFoundException {
        return customerProfileService.getProfile(userDetails.getUsername());
    }

    @Operation(summary = "Change my customer profile")
    @PutMapping("/me/customer-profile")
    public CustomerProfileResponseDTO updateCustomerProfile(@Valid @RequestBody CustomerProfileRequestDTO request,
                                                            @AuthenticationPrincipal UserDetails userDetails)
            throws ProfileNotFoundException {
        return customerProfileService.updateProfile(userDetails.getUsername(), request);
    }

    // a customer applies to become a vendor, same account and same login
    @Operation(summary = "Apply to become a seller", description = "An admin has to approve the application.")
    @ApiResponse(responseCode = "201", description = "Application sent", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "Already applied")
    @PostMapping("/me/vendor-profile")
    public ResponseEntity<VendorProfileResponseDTO> applyAsVendor(@Valid @RequestBody VendorProfileRequestDTO request,
                                                                  @AuthenticationPrincipal UserDetails userDetails)
            throws VendorProfileAlreadyExistsException {
        return ResponseEntity.status(HttpStatus.CREATED).body(vendorProfileService.apply(userDetails.getUsername(), request));
    }

    @Operation(summary = "See my seller profile")
    @GetMapping("/me/vendor-profile")
    public VendorProfileResponseDTO getVendorProfile(@AuthenticationPrincipal UserDetails userDetails)
            throws ProfileNotFoundException {
        return vendorProfileService.getProfile(userDetails.getUsername());
    }

    @Operation(summary = "Change my seller profile")
    @PutMapping("/me/vendor-profile")
    public VendorProfileResponseDTO updateVendorProfile(@Valid @RequestBody VendorProfileRequestDTO request,
                                                        @AuthenticationPrincipal UserDetails userDetails)
            throws ProfileNotFoundException {
        return vendorProfileService.updateProfile(userDetails.getUsername(), request);
    }

    // step 1 of linking google: the frontend opens linkUrl in the browser right away,
    // the customer logs in with google and comes back to the frontend with ?linked=google
    @Operation(summary = "Start linking my Google login", description = "Returns a URL to open in the browser, the Google login there is then linked to this account.")
    @PostMapping("/me/linked-accounts/google")
    public GoogleLinkStartResponseDTO startGoogleLink(@AuthenticationPrincipal UserDetails userDetails)
            throws Auth0LoginException {
        String ticket = accountLinkingService.startGoogleLink(userDetails.getUsername());
        GoogleLinkStartResponseDTO response = new GoogleLinkStartResponseDTO();
        response.setLinkUrl(UriComponentsBuilder.fromPath(Auth0ClientConfig.AUTHORIZATION_BASE_URI + "/google")
                .queryParam(Auth0ClientConfig.LINK_TICKET_PARAM, ticket).build().toUriString());
        response.setExpiresInMs(linkTicketExpirationMs);
        return response;
    }

    // links an auth0 email/password account into the logged in one, the password proves it is theirs
    @Operation(summary = "Link my email and password login", description = "Proves the password of the other login, then both logins open the same account.")
    @PostMapping("/me/linked-accounts/email")
    public LinkedAccountsResponseDTO linkEmailAccount(@Valid @RequestBody LoginRequestDTO emailLogin,
                                                      @AuthenticationPrincipal UserDetails userDetails,
                                                      HttpServletRequest request) throws Auth0LoginException {
        return accountLinkingService.linkEmailAccount(userDetails.getUsername(), emailLogin, request.getRemoteAddr());
    }
}
