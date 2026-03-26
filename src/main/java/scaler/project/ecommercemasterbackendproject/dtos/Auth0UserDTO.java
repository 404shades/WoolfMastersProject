package scaler.project.ecommercemasterbackendproject.dtos;

import lombok.Data;
import lombok.ToString;

// what we take from the auth0 id token (google or email login), so services do not depend on spring oauth classes
@Data
public class Auth0UserDTO {
    private String subject;
    private String email;
    private boolean emailVerified;
    private String name;

    // the raw id token, only needed when this account is linked into another one
    @ToString.Exclude
    private String idToken;
}
