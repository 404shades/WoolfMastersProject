package scaler.project.ecommercemasterbackendproject.controllers;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorProfileResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.ProfileNotFoundException;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.models.RoleName;
import scaler.project.ecommercemasterbackendproject.models.VendorStatus;
import scaler.project.ecommercemasterbackendproject.services.OrderService;
import scaler.project.ecommercemasterbackendproject.services.UserService;
import scaler.project.ecommercemasterbackendproject.services.VendorProfileService;

import java.util.List;
import java.util.UUID;

// everything under /admin is ADMIN only, see SecurityConfig
@RestController()
@RequestMapping("/admin")
public class AdminController {
    UserService userService;
    VendorProfileService vendorProfileService;
    OrderService orderService;

    AdminController(UserService userService, VendorProfileService vendorProfileService, OrderService orderService) {
        this.userService = userService;
        this.vendorProfileService = vendorProfileService;
        this.orderService = orderService;
    }

    @GetMapping("/users")
    public List<UserResponseDTO> getAllUsers(@RequestParam(required = false) RoleName role) {
        return userService.getAllUsers(role);
    }

    @GetMapping("/vendors")
    public List<VendorProfileResponseDTO> getVendors(@RequestParam(required = false) VendorStatus status) {
        return vendorProfileService.getProfiles(status);
    }

    @PatchMapping("/vendors/{userId}/approve")
    public VendorProfileResponseDTO approveVendor(@PathVariable UUID userId) throws ProfileNotFoundException {
        return vendorProfileService.updateStatus(userId, VendorStatus.APPROVED);
    }

    @PatchMapping("/vendors/{userId}/reject")
    public VendorProfileResponseDTO rejectVendor(@PathVariable UUID userId) throws ProfileNotFoundException {
        return vendorProfileService.updateStatus(userId, VendorStatus.REJECTED);
    }

    @GetMapping("/orders")
    public List<OrderResponseDTO> getAllOrders(@RequestParam(required = false) OrderStatus status) {
        return orderService.getAllOrders(status);
    }
}
