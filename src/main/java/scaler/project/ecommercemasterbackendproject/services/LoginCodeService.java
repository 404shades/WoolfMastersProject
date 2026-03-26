package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.exceptions.InvalidLoginCodeException;
import scaler.project.ecommercemasterbackendproject.models.LoginCodePurpose;
import scaler.project.ecommercemasterbackendproject.models.User;

public interface LoginCodeService {

    public String createCode(User user, LoginCodePurpose purpose);
    public User consumeCode(String code, LoginCodePurpose purpose) throws InvalidLoginCodeException;

}
