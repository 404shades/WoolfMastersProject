package scaler.project.ecommercemasterbackendproject.models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Data
@Entity
@Table(name = "users")
public class User {
    @Id
    @UuidGenerator
    private UUID sysId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    // bcrypt hash, never the plain password. kept out of toString so it doesn't end up in logs.
    // null for AUTH0 accounts, they never log in with a password here
    @ToString.Exclude
    @JsonIgnore
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AuthProvider authProvider = AuthProvider.LOCAL;

    // auth0 user id ("sub" claim), only for AUTH0 accounts. we find these users by sub and not by
    // email, because the email at google can change and must never be used to join two accounts
    @JsonIgnore
    // name is written out, hibernate would make it "auth0sub" because of the digit
    @Column(name = "auth0_sub", unique = true)
    private String auth0Sub;

    private boolean enabled = true;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    // eager because the jwt filter reads roles before any transaction is open
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();
}
