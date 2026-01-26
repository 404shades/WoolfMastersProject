package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.dtos.CustomerProfileRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.CustomerProfileResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.ProfileNotFoundException;
import scaler.project.ecommercemasterbackendproject.models.CustomerProfile;
import scaler.project.ecommercemasterbackendproject.models.User;
import scaler.project.ecommercemasterbackendproject.repositories.CustomerProfileRepository;

@Service
public class SelfCustomerProfileService implements CustomerProfileService {
    CustomerProfileRepository customerProfileRepository;

    public SelfCustomerProfileService(CustomerProfileRepository customerProfileRepository) {
        this.customerProfileRepository = customerProfileRepository;
    }

    // empty at signup, phone and address are added later
    @Override
    public void createProfile(User user) {
        CustomerProfile profile = new CustomerProfile();
        profile.setUser(user);
        customerProfileRepository.save(profile);
    }

    @Override
    public CustomerProfileResponseDTO getProfile(String email) throws ProfileNotFoundException {
        return CustomerProfileResponseDTO.from(findByEmail(email));
    }

    @Override
    @Transactional
    public CustomerProfileResponseDTO updateProfile(String email, CustomerProfileRequestDTO request) throws ProfileNotFoundException {
        CustomerProfile profile = findByEmail(email);
        profile.setPhone(request.getPhone());
        profile.setDefaultAddress(request.getDefaultAddress());
        return CustomerProfileResponseDTO.from(customerProfileRepository.save(profile));
    }

    private CustomerProfile findByEmail(String email) throws ProfileNotFoundException {
        return customerProfileRepository.findByUser_Email(email)
                .orElseThrow(() -> new ProfileNotFoundException("No customer profile found for " + email));
    }
}
