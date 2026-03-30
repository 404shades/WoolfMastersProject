ALTER TABLE users ALTER COLUMN password DROP NOT NULL;
ALTER TABLE users ADD COLUMN auth_provider VARCHAR(20) NOT NULL DEFAULT 'LOCAL';
ALTER TABLE users ADD COLUMN auth0_sub VARCHAR(255) UNIQUE;

ALTER TABLE users ADD CONSTRAINT chk_users_auth_provider CHECK (
    (auth_provider = 'LOCAL' AND password IS NOT NULL)
    OR (auth_provider = 'AUTH0' AND auth0_sub IS NOT NULL)
);

CREATE TABLE login_codes (
    sys_id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    code_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_login_codes_user FOREIGN KEY (user_id) REFERENCES users (sys_id) ON DELETE CASCADE
);
