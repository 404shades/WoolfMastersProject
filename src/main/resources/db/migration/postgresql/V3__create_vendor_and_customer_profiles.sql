-- users table only keeps login details. data specific to a role lives in its own profile table.

CREATE TABLE vendor_profile (
    sys_id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE,
    business_name VARCHAR(255) NOT NULL,
    gst_number VARCHAR(15),
    pickup_address TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_vendor_profile_user FOREIGN KEY (user_id) REFERENCES users (sys_id) ON DELETE CASCADE
);

CREATE TABLE customer_profile (
    sys_id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE,
    phone VARCHAR(20),
    default_address TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_customer_profile_user FOREIGN KEY (user_id) REFERENCES users (sys_id) ON DELETE CASCADE
);
