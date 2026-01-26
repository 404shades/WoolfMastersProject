-- JOINED inheritance (BaseModel -> Product/Category), child tables share sys_id with base_model

CREATE TABLE base_model (
    sys_id UUID PRIMARY KEY,
    title VARCHAR(255),
    description TEXT
);

CREATE TABLE category (
    sys_id UUID PRIMARY KEY,
    CONSTRAINT fk_category_base_model FOREIGN KEY (sys_id) REFERENCES base_model (sys_id)
);

-- vendor_id is the user who added the product
CREATE TABLE product (
    sys_id UUID PRIMARY KEY,
    price DOUBLE PRECISION,
    category_id UUID,
    vendor_id UUID,
    CONSTRAINT fk_product_base_model FOREIGN KEY (sys_id) REFERENCES base_model (sys_id),
    CONSTRAINT fk_product_category FOREIGN KEY (category_id) REFERENCES category (sys_id),
    CONSTRAINT fk_product_vendor FOREIGN KEY (vendor_id) REFERENCES users (sys_id) ON DELETE SET NULL
);

CREATE INDEX idx_product_category ON product (category_id);
CREATE INDEX idx_product_vendor ON product (vendor_id);
