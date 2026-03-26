package scaler.project.ecommercemasterbackendproject.models;

import jakarta.persistence.*;
import lombok.Data;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;

import java.time.LocalDateTime;
import java.util.UUID;

// one time code, for google login or to start account linking (see LoginCodePurpose)
@Data
@Entity
@Table(name = "login_codes")
public class LoginCode {
    @Id
    @UuidGenerator
    private UUID sysId;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ToString.Exclude
    @Column(nullable = false, unique = true)
    private String codeHash;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LoginCodePurpose purpose = LoginCodePurpose.LOGIN;

    private boolean used = false;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;
}
