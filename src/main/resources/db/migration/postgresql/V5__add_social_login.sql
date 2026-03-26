-- customers can log in with google through auth0. these accounts have no password here,
-- auth0 checks who they are and we keep the auth0 user id (sub) to find them next time.
ALTER TABLE users ALTER COLUMN password DROP NOT NULL;
ALTER TABLE users ADD COLUMN auth_provider VARCHAR(20) NOT NULL DEFAULT 'LOCAL';
ALTER TABLE users ADD COLUMN auth0_sub VARCHAR(255) UNIQUE;

-- a local account always has a password and an auth0 account always has a sub
ALTER TABLE users ADD CONSTRAINT chk_users_auth_provider CHECK (
    (auth_provider = 'LOCAL' AND password IS NOT NULL)
    OR (auth_provider = 'AUTH0' AND auth0_sub IS NOT NULL)
);

-- after google login the browser gets a short lived one time code instead of the tokens,
-- because anything in a redirect url can end up in browser history and server logs.
-- like refresh tokens only the hash is stored
CREATE TABLE login_codes (
    sys_id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    code_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_login_codes_user FOREIGN KEY (user_id) REFERENCES users (sys_id) ON DELETE CASCADE
);
