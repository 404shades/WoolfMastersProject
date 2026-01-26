package scaler.project.ecommercemasterbackendproject.exceptions;

import java.util.UUID;

public class CategoryNotFoundException extends Exception {
    private final UUID categoryId;

    public CategoryNotFoundException(UUID categoryId) {
        super("Category not found");
        this.categoryId = categoryId;
    }

    public UUID getCategoryId() {
        return categoryId;
    }
}
