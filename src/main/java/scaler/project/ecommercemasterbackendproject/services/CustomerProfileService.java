package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.dtos.CustomerProfileRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.CustomerProfileResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.ProfileNotFoundException;
import scaler.project.ecommercemasterbackendproject.models.User;

public interface CustomerProfileService {

    public void createProfile(User user);
    public CustomerProfileResponseDTO getProfile(String email) throws ProfileNotFoundException;
    public CustomerProfileResponseDTO updateProfile(String email, CustomerProfileRequestDTO request) throws ProfileNotFoundException;

}
