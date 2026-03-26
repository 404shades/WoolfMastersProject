package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import scaler.project.ecommercemasterbackendproject.models.User;
import scaler.project.ecommercemasterbackendproject.repositories.UserRepository;

import java.util.List;

// bridge between our User table and spring security. email is used as the username
@Service
public class AppUserDetailsService implements UserDetailsService {
    UserRepository userRepository;

    public AppUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("No user found with email " + email));

        // spring checks hasRole("ADMIN") against the authority "ROLE_ADMIN"
        List<SimpleGrantedAuthority> authorities = user.getRoles().stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role.getName()))
                .toList();

        // auth0 accounts have no password, spring doesn't allow null so we give an empty one.
        // bcrypt never matches an empty hash, so /auth/login always fails for these accounts
        String password = user.getPassword() == null ? "" : user.getPassword();

        return org.springframework.security.core.userdetails.User
                .withUsername(user.getEmail())
                .password(password)
                .authorities(authorities)
                .disabled(!user.isEnabled())
                .build();
    }
}
