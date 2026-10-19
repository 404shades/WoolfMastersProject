package scaler.project.ecommercemasterbackendproject.dtos;

import lombok.Data;

import java.util.List;

// auth0 providers now linked to the account, exmpl: ["auth0", "google-oauth2"]
@Data
public class LinkedAccountsResponseDTO {
    private List<String> providers;

    public static LinkedAccountsResponseDTO of(List<String> providers) {
        LinkedAccountsResponseDTO dto = new LinkedAccountsResponseDTO();
        dto.setProviders(providers);
        return dto;
    }
}
