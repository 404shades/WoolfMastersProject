package scaler.project.ecommercemasterbackendproject.dtos;

import lombok.Data;

// no user and no tokens yet, the customer has to verify the email first
@Data
public class CustomerSignUpResponseDTO {
    private String email;
    private String message;

    public static CustomerSignUpResponseDTO verificationSent(String email) {
        CustomerSignUpResponseDTO dto = new CustomerSignUpResponseDTO();
        dto.setEmail(email.trim().toLowerCase());
        dto.setMessage("Account created. Open the link sent to your email to verify it, then login");
        return dto;
    }
}
