package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.dtos.Auth0UserDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.exceptions.UserAlreadyExistsException;

import java.util.List;

// calls to auth0 for customer email/password accounts. kept behind an interface
// so the rest of the app (and the tests) don't depend on auth0's api
public interface Auth0Service {

    public void signUp(String name, String email, String password) throws UserAlreadyExistsException, Auth0LoginException;
    public Auth0UserDTO loginWithPassword(String email, String password, String clientIp) throws Auth0LoginException;
    public List<String> linkAccount(String primarySub, String secondaryIdToken) throws Auth0LoginException;

}
