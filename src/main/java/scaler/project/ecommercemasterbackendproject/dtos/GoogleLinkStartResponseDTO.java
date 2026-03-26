package scaler.project.ecommercemasterbackendproject.dtos;

import lombok.Data;

// the frontend sends the browser to linkUrl, the customer then logs in with google
@Data
public class GoogleLinkStartResponseDTO {
    private String linkUrl;
    private long expiresInMs;
}
