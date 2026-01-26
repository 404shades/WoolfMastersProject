package scaler.project.ecommercemasterbackendproject.models;

import jakarta.persistence.*;
import lombok.Data;
import jakarta.validation.constraints.NotBlank;
import org.hibernate.annotations.UuidGenerator;

import java.util.UUID;

@Data
@Inheritance(strategy = InheritanceType.JOINED)
@Entity()
public class BaseModel {
    @Id
    @UuidGenerator
    private UUID sysId;
    @NotBlank(message = "title is required")
    private String title;

    @NotBlank(message = "description is required")
    private String description;

}
