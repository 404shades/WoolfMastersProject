package scaler.project.ecommercemasterbackendproject.models;


import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import lombok.Data;

import java.math.BigDecimal;
import java.util.UUID;

@Data
@Entity
public class Product extends BaseModel{
    @DecimalMin(value = "0.00", message = "price can't be negative")
    @Digits(integer = 10, fraction = 2, message = "price can have at most 2 decimal places")
    @Column(precision = 12, scale = 2)
    private BigDecimal price;

    @Min(value = 0, message = "stock can't be negative")
    @Column(nullable = false)
    private Integer stock = 0;
    @ManyToOne
    @JoinColumn(name = "category_id")
    private Category category;

    // owner of the product, always set from the logged in user.
    // ignored in json so a client can't send someone else as the vendor,
    // and so the whole User (with password hash) is never sent back
    @JsonIgnore
    @ManyToOne
    @JoinColumn(name = "vendor_id")
    private User vendor;

    // only these two vendor fields are shown in the response
    public UUID getVendorId() {
        return vendor == null ? null : vendor.getSysId();
    }

    public String getVendorName() {
        return vendor == null ? null : vendor.getName();
    }
}
