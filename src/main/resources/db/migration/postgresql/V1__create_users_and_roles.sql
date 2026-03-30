CREATE TABLE roles (
    sys_id UUID PRIMARY KEY,
    name VARCHAR(50) NOT NULL UNIQUE
);
CREATE TABLE users (
    sys_id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE user_roles (
    user_id UUID NOT NULL,
    role_id UUID NOT NULL,
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (sys_id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (sys_id)
);

INSERT INTO roles (sys_id, name)
VALUES ('1f2b9286-ed2a-47c3-a75e-8199ce07da94', 'ADMIN'),
       ('5cae949c-7a76-4f3c-846d-c152149194d2', 'VENDOR'),
       ('85677700-d2bf-4b30-933e-8662966a20fd', 'CUSTOMER');
