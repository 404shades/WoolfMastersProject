package scaler.project.ecommercemasterbackendproject.models;

// LOCAL: email + password stored here (admin, vendor, customer who signed up with /auth/signup)
// AUTH0: customer who logged in with google through auth0, no password stored here
public enum AuthProvider {
    LOCAL,
    AUTH0
}
