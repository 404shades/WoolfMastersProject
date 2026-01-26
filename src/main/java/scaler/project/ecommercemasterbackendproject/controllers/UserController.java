package scaler.project.ecommercemasterbackendproject.controllers;

import jakarta.validation.Valid;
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
import scaler.project.ecommercemasterbackendproject.dtos.CustomerProfileRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.CustomerProfileResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorProfileRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorProfileResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.ProfileNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorProfileAlreadyExistsException;
import scaler.project.ecommercemasterbackendproject.services.CustomerProfileService;
import scaler.project.ecommercemasterbackendproject.services.UserService;
import scaler.project.ecommercemasterbackendproject.services.VendorProfileService;

@RestController()
@RequestMapping("/users")
public class UserController {
    UserService userService;
    CustomerProfileService customerProfileService;
    VendorProfileService vendorProfileService;

    UserController(UserService userService,
                   CustomerProfileService customerProfileService,
                   VendorProfileService vendorProfileService) {
        this.userService = userService;
        this.customerProfileService = customerProfileService;
        this.vendorProfileService = vendorProfileService;
    }

    // logged in user, whatever role they have
    @GetMapping("/me")
    public UserResponseDTO getCurrentUser(@AuthenticationPrincipal UserDetails userDetails) {
        return userService.getUserByEmail(userDetails.getUsername());
    }

    @GetMapping("/me/customer-profile")
    public CustomerProfileResponseDTO getCustomerProfile(@AuthenticationPrincipal UserDetails userDetails)
            throws ProfileNotFoundException {
        return customerProfileService.getProfile(userDetails.getUsername());
    }

    @PutMapping("/me/customer-profile")
    public CustomerProfileResponseDTO updateCustomerProfile(@Valid @RequestBody CustomerProfileRequestDTO request,
                                                            @AuthenticationPrincipal UserDetails userDetails)
            throws ProfileNotFoundException {
        return customerProfileService.updateProfile(userDetails.getUsername(), request);
    }

    // a customer applies to become a vendor, same account and same login
    @PostMapping("/me/vendor-profile")
    public ResponseEntity<VendorProfileResponseDTO> applyAsVendor(@Valid @RequestBody VendorProfileRequestDTO request,
                                                                  @AuthenticationPrincipal UserDetails userDetails)
            throws VendorProfileAlreadyExistsException {
        return ResponseEntity.status(HttpStatus.CREATED).body(vendorProfileService.apply(userDetails.getUsername(), request));
    }

    @GetMapping("/me/vendor-profile")
    public VendorProfileResponseDTO getVendorProfile(@AuthenticationPrincipal UserDetails userDetails)
            throws ProfileNotFoundException {
        return vendorProfileService.getProfile(userDetails.getUsername());
    }

    @PutMapping("/me/vendor-profile")
    public VendorProfileResponseDTO updateVendorProfile(@Valid @RequestBody VendorProfileRequestDTO request,
                                                        @AuthenticationPrincipal UserDetails userDetails)
            throws ProfileNotFoundException {
        return vendorProfileService.updateProfile(userDetails.getUsername(), request);
    }
}
